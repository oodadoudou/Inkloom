package app.inkloom.color

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.engine.v5.composite.ActiveDeltaComposite
import app.inkloom.engine.v5.composite.PixelActiveDeltaBlend
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.DryInkDefinition
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PaintPresentationKind
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileTransactionRecord
import app.inkloom.engine.v5.surface.StrokeComposite
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.engine.v5.tools.RasterTileBlendSession
import app.inkloom.engine.v5.tools.RasterBlendMode
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Independent pigment surface. PAINT lays the picked colour with a [BoardBrush], which mixes with the
 * paint under it and carries it along as that brush does on the canvas. BLEND moves the colours
 * already there and carries none of the picked colour; ERASE takes paint off.
 */
class MixingBoard(val width: Int = 384, val height: Int = 256) : AutoCloseable {
    /** ERASE takes paint off with the same round tip PAINT lays it on with. New tools go last: the order is saved. */
    enum class Tool { PAINT, BLEND, PICK, ERASE }
    private val surface = PixelTileSurface(width, height, tileSize = 64)
    private val bounds = PixelRect(0, 0, width, height)
    private val undo = ArrayDeque<PixelTileTransactionRecord>()
    private val redo = ArrayDeque<PixelTileTransactionRecord>()
    private var paint: PublishablePaintOpSession? = null
    private var paintComposite = StrokeComposite.NORMAL
    private val resolver = ActiveDeltaComposite()
    private var blend: RasterTileBlendSession? = null
    private val contribution = IntArray(width * height)
    private var transactionId = 0L
    private var ordinal = 0L
    private var sequence = 0L
    private var lastTimeNanos = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var lastPressure = 1f
    private var dabX = 0f
    private var dabY = 0f
    private var distanceToNext = 0f
    private var radius = 10f
    private val spacing get() = (radius * .12f).coerceIn(.5f, 4f)
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun snapshot() = IntArray(width * height).also(::copyPixelsTo)
    fun copyPixelsTo(target: IntArray) {
        require(target.size == width * height)
        val active = paint
        val replaces = active?.presentationKind == PaintPresentationKind.COMPOSITE_REPLACEMENT
        (blend?.previewSnapshot() ?: active?.takeIf { replaces }?.previewSnapshot() ?: surface.snapshot()).copyPremultipliedPixels(bounds, target)
        if (active != null && !replaces) {
            val preview = active.previewSnapshot()
            paintComposite.liveEdge?.let { resolver.edgedRegion(preview, it, bounds).copyInto(contribution, endIndex = contribution.size) }
                ?: preview.copyPremultipliedPixels(bounds, contribution)
            val stroke = if (active.presentationKind == PaintPresentationKind.ERASE_COVERAGE) PixelActiveDeltaBlend.DESTINATION_OUT else PixelActiveDeltaBlend.SOURCE_OVER
            val plain = stroke == PixelActiveDeltaBlend.SOURCE_OVER && paintComposite.mode == BrushBlendMode.NORMAL
            if (!plain || !NativeRasterOps.compositePremultipliedTile(target, contribution, width, 0, 0, width, height, 0)) {
                for (i in target.indices) target[i] = resolver.resolve(target[i], contribution[i], stroke, paintComposite)
            }
        }
        if (!NativeRasterOps.unpremultiplyInPlace(target)) for (i in target.indices) target[i] = straight(target[i])
    }
    fun restore(values: IntArray) {
        require(values.size == width * height)
        cancel(); clearHistory(undo); clearHistory(redo)
        val pixels = values.copyOf()
        if (!NativeRasterOps.premultiplyInPlace(pixels)) for (i in pixels.indices) pixels[i] = premultiplied(pixels[i])
        surface.beginWrite("Restore mixing pigment").apply { replacePremultipliedPixels(bounds, pixels) }.commit().close()
    }
    fun sample(x: Float, y: Float): Int {
        val px = x.toInt().coerceIn(0, width - 1)
        val py = y.toInt().coerceIn(0, height - 1)
        // A stroke still being painted is read from its preview, exactly as the board shows it.
        if (paint != null) return snapshot()[py * width + px]
        return straight((blend?.previewSnapshot() ?: surface.snapshot()).pixelAt(px, py))
    }
    /** [brush] lays PAINT, and takes paint off when it is an eraser; without one ERASE uses a plain round tip. */
    fun begin(x: Float, y: Float, tool: Tool, color: Int, radius: Float, pressure: Float = 1f, brush: BoardBrush? = null,
              tilt: Float = 0f, orientation: Float = 0f, timeNanos: Long? = null) {
        cancel()
        this.radius = radius.coerceIn(MIN_RADIUS, MAX_RADIUS)
        lastX = x; lastY = y; lastPressure = pressure.coerceIn(0f, 1f)
        dabX = x; dabY = y; distanceToNext = spacing
        transactionId++; ordinal = 0; sequence = 0
        when (tool) {
            Tool.PAINT, Tool.ERASE -> {
                val erase = tool == Tool.ERASE
                val chosen = brush?.takeIf { it.erases == erase } ?: BoardBrush.mixing.takeUnless { erase }
                val op = chosen?.paintOp(surface, this.radius, color)
                paintComposite = chosen?.composite?.takeIf { op != null } ?: StrokeComposite.NORMAL
                paint = (op ?: DryInkPaintOp(surface, DryInkDefinition(
                    diameterPixels = this.radius * 2f, colorArgb = 0xff000000.toInt() or color,
                    hardness = .65f, minimumPressureScale = .2f,
                    blend = if (erase) DryBlend.DESTINATION_OUT else DryBlend.SOURCE_OVER,
                ))).begin(PaintOpContext(transactionId, surface.revision, "mixing-paint", paintComposite)) as PublishablePaintOpSession
                applyPaint(x, y, lastPressure, tilt, orientation, timeNanos)
            }
            Tool.BLEND -> {
                blend = RasterTileBlendSession(surface, mode = RasterBlendMode.MIX).also {
                    depositBlend(it, x, y, lastPressure)
                }
            }
            Tool.PICK -> Unit
        }
    }
    fun move(x: Float, y: Float, pressure: Float = lastPressure, tilt: Float = 0f, orientation: Float = 0f, timeNanos: Long? = null) {
        val p = pressure.coerceIn(0f, 1f)
        if (paint != null) applyPaint(x, y, p, tilt, orientation, timeNanos)
        blend?.let { active ->
            val distance = hypot(x - lastX, y - lastY)
            // Carry spacing across packets: repeated/stationary events cannot add pigment,
            // and a fast sparse packet receives exactly the same deposits as dense input.
            var traveled = distanceToNext
            while (distance > 0f && traveled <= distance + .00001f) {
                val t = (traveled / distance).coerceIn(0f, 1f)
                val nextX = lastX + (x - lastX) * t
                val nextY = lastY + (y - lastY) * t
                val dabPressure = lastPressure + (p - lastPressure) * t
                depositBlend(active, nextX, nextY, dabPressure)
                traveled += spacing
            }
            distanceToNext = traveled - distance
        }
        lastX = x; lastY = y; lastPressure = p
    }
    private fun applyPaint(x: Float, y: Float, pressure: Float, tilt: Float, orientation: Float, timeNanos: Long?) {
        // Pen times only ever go forward within a stroke; without them samples are a millisecond apart.
        lastTimeNanos = if (sequence == 0L) timeNanos ?: 0L else maxOf(lastTimeNanos, timeNanos ?: (lastTimeNanos + 1_000_000L))
        val sample = StrokeSample(sequence++, DocumentPoint(x, y), lastTimeNanos, pressure, tilt, orientation)
        paint?.apply(PaintBatch(transactionId, ordinal++, listOf(sample), null, false))
    }
    private fun depositBlend(active: RasterTileBlendSession, x: Float, y: Float, pressure: Float, fraction: Float = 1f) {
        active.blend(dabX, dabY, x, y, radius * (.25f + pressure * .75f),
            strength = (.16f + .32f * pressure) * fraction, hardness = .25f)
        dabX = x; dabY = y
    }
    fun finish(): Boolean {
        val record = paint?.let { active ->
            active.finish(PaintBatch.empty(transactionId, ordinal++, true))
            active.publish().record.also { paint = null }
        } ?: blend?.let { active ->
            val remainder = hypot(lastX - dabX, lastY - dabY)
            if (remainder > .001f) depositBlend(active, lastX, lastY, lastPressure, (remainder / spacing).coerceAtMost(1f))
            try { active.commit() } finally { active.close(); blend = null }
        } ?: return false
        return record(record)
    }
    fun cancel() {
        paint?.cancel(); paint = null
        blend?.close(); blend = null
    }
    fun clear(): Boolean {
        cancel()
        if (surface.tileCount == 0) return false
        val write = surface.beginWrite("Clear mixing pigment")
        write.replacePremultipliedPixels(bounds, IntArray(width * height))
        return record(write.commit())
    }
    fun undo(): Boolean {
        cancel(); if (undo.isEmpty()) return false
        val record = undo.removeLast()
        surface.apply(record, PixelTileSurface.HistoryDirection.UNDO); redo.addLast(record)
        return true
    }
    fun redo(): Boolean {
        cancel(); if (redo.isEmpty()) return false
        val record = redo.removeLast()
        surface.apply(record, PixelTileSurface.HistoryDirection.REDO); undo.addLast(record)
        return true
    }
    private fun record(record: PixelTileTransactionRecord): Boolean {
        if (record.changedTileCount == 0) { record.close(); return false }
        if (undo.size == 12) undo.removeFirst().close()
        undo.addLast(record); clearHistory(redo)
        return true
    }
    private fun clearHistory(history: ArrayDeque<PixelTileTransactionRecord>) {
        history.forEach { it.close() }; history.clear()
    }
    override fun close() { cancel(); clearHistory(undo); clearHistory(redo) }

    companion object {
        const val PAPER = 0
        /** The brush sizes a board takes, in board pixels from the centre. */
        const val MIN_RADIUS = .5f
        const val MAX_RADIUS = 48f

        private fun premultiplied(color: Int): Int {
            val a = color ushr 24
            if (a == 0) return 0
            if (a == 255) return color
            fun c(shift: Int) = ((color ushr shift and 255) * a + 127) / 255
            return (a shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        private fun straight(color: Int): Int {
            val a = color ushr 24
            if (a == 0) return 0
            if (a == 255) return color
            fun c(shift: Int) = (((color ushr shift and 255) * 255 + a / 2) / a).coerceAtMost(255)
            return (a shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        fun sourceOver(a: Int, b: Int, coverage: Float): Int {
            val ba = (b ushr 24) / 255f * coverage.coerceIn(0f, 1f)
            return weighted(a, b, (a ushr 24) / 255f * (1f - ba), ba)
        }
        private fun weighted(a: Int, b: Int, aa: Float, ba: Float): Int {
            val alpha = aa + ba
            if (alpha <= 0f) return 0
            fun channel(shift: Int) = (((a ushr shift and 255) * aa + (b ushr shift and 255) * ba) / alpha).roundToInt().coerceIn(0, 255)
            return ((alpha * 255).roundToInt().coerceIn(0, 255) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}

package app.inkloom.color

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.DryInkDefinition
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.raster.PublishablePaintOpSession
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileTransactionRecord
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.engine.v5.tools.RasterTileBlendSession
import app.inkloom.engine.v5.tools.RasterBlendMode
import app.inkloom.document.ColorMixing
import app.inkloom.document.MixColor
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Independent pigment surface. PAINT is a mixing brush: on a clear area it lays the picked colour
 * exactly; over paint it mixes the picked colour into it as pigment, more of it the firmer the pen
 * (light pressure blends, firm pressure covers), and every pass over the same place brings in more.
 * BLEND moves the colours already there and carries none of the picked colour; ERASE takes paint off.
 */
class MixingBoard(val width: Int = 384, val height: Int = 256) : AutoCloseable {
    /** ERASE takes paint off with the same round tip PAINT lays it on with. New tools go last: the order is saved. */
    enum class Tool { PAINT, BLEND, PICK, ERASE }
    private val surface = PixelTileSurface(width, height, tileSize = 64)
    private val bounds = PixelRect(0, 0, width, height)
    private val undo = ArrayDeque<PixelTileTransactionRecord>()
    private val redo = ArrayDeque<PixelTileTransactionRecord>()
    private var paint: PublishablePaintOpSession? = null
    /** The stroke in progress erases: its preview is how much it takes away, not paint to lay over. */
    private var erasing = false
    private var blend: RasterTileBlendSession? = null
    private var wet: WetStroke? = null
    private val contribution = IntArray(width * height)
    private var transactionId = 0L
    private var ordinal = 0L
    private var sequence = 0L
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
        wet?.let { stroke ->
            stroke.working.copyInto(target)
            if (!NativeRasterOps.unpremultiplyInPlace(target)) for (i in target.indices) target[i] = straight(target[i])
            return
        }
        (blend?.previewSnapshot() ?: surface.snapshot()).copyPremultipliedPixels(bounds, target)
        paint?.let { active ->
            active.previewSnapshot().copyPremultipliedPixels(bounds, contribution)
            if (erasing) for (i in target.indices) target[i] = erasedPremultiplied(target[i], contribution[i] ushr 24)
            else if (!NativeRasterOps.compositePremultipliedTile(target, contribution, width, 0, 0, width, height, 0)) {
                for (i in target.indices) target[i] = overPremultiplied(target[i], contribution[i])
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
        wet?.let { return straight(it.working[py * width + px]) }
        val base = (blend?.previewSnapshot() ?: surface.snapshot()).pixelAt(px, py)
        return straight(paint?.let {
            val stroke = it.previewSnapshot().pixelAt(px, py)
            if (erasing) erasedPremultiplied(base, stroke ushr 24) else overPremultiplied(base, stroke)
        } ?: base)
    }
    fun begin(x: Float, y: Float, tool: Tool, color: Int, radius: Float, pressure: Float = 1f) {
        cancel()
        this.radius = radius.coerceIn(2f, 48f)
        lastX = x; lastY = y; lastPressure = pressure.coerceIn(0f, 1f)
        dabX = x; dabY = y; distanceToNext = spacing
        transactionId++; ordinal = 0; sequence = 0
        when (tool) {
            Tool.PAINT -> {
                val start = IntArray(width * height).also { surface.snapshot().copyPremultipliedPixels(bounds, it) }
                wet = WetStroke(start, start.copyOf(), FloatArray(width * height), FloatArray(width * height), color or (0xff shl 24))
                depositWet(x, y, lastPressure)
            }
            Tool.ERASE -> {
                erasing = true
                paint = DryInkPaintOp(surface, DryInkDefinition(
                    diameterPixels = this.radius * 2f, colorArgb = if (erasing) 0xff000000.toInt() else color or (0xff shl 24),
                    hardness = .65f, minimumPressureScale = .2f,
                    blend = if (erasing) DryBlend.DESTINATION_OUT else DryBlend.SOURCE_OVER,
                )).begin(PaintOpContext(transactionId, surface.revision, "mixing-paint")) as PublishablePaintOpSession
                applyPaint(x, y, lastPressure)
            }
            Tool.BLEND -> {
                blend = RasterTileBlendSession(surface, mode = RasterBlendMode.MIX).also {
                    depositBlend(it, x, y, lastPressure)
                }
            }
            Tool.PICK -> Unit
        }
    }
    fun move(x: Float, y: Float, pressure: Float = lastPressure) {
        val p = pressure.coerceIn(0f, 1f)
        paint?.let { applyPaint(x, y, p) }
        if (blend != null || wet != null) {
            val distance = hypot(x - lastX, y - lastY)
            // Carry spacing across packets: repeated/stationary events cannot add pigment,
            // and a fast sparse packet receives exactly the same deposits as dense input.
            var traveled = distanceToNext
            while (distance > 0f && traveled <= distance + .00001f) {
                val t = (traveled / distance).coerceIn(0f, 1f)
                val nextX = lastX + (x - lastX) * t
                val nextY = lastY + (y - lastY) * t
                val dabPressure = lastPressure + (p - lastPressure) * t
                blend?.let { depositBlend(it, nextX, nextY, dabPressure) } ?: depositWet(nextX, nextY, dabPressure)
                traveled += spacing
            }
            distanceToNext = traveled - distance
        }
        lastX = x; lastY = y; lastPressure = p
    }
    private fun applyPaint(x: Float, y: Float, pressure: Float) {
        val sample = StrokeSample(sequence++, DocumentPoint(x, y), sequence * 1_000_000L, pressure, 0f, 0f)
        paint?.apply(PaintBatch(transactionId, ordinal++, listOf(sample), null, false))
    }
    private fun depositBlend(active: RasterTileBlendSession, x: Float, y: Float, pressure: Float, fraction: Float = 1f) {
        active.blend(dabX, dabY, x, y, radius * (.25f + pressure * .75f),
            strength = (.16f + .32f * pressure) * fraction, hardness = .25f)
        dabX = x; dabY = y
    }
    /**
     * One dab of the mixing brush. Each pixel takes the largest share it has been given in this stroke,
     * against the board as it was when the stroke began: a clear pixel takes the picked colour as it
     * is, a painted one mixes it in by pigment ([ColorMixing.perceptualMix]) at [paintShare].
     */
    private fun depositWet(x: Float, y: Float, pressure: Float) {
        val stroke = wet ?: return
        val r = radius * (MIN_PRESSURE_SCALE + (1f - MIN_PRESSURE_SCALE) * pressure)
        val share = paintShare(pressure)
        val core = r * HARDNESS
        val left = (x - r - 1f).toInt().coerceAtLeast(0); val right = (x + r + 1f).toInt().coerceAtMost(width - 1)
        val top = (y - r - 1f).toInt().coerceAtLeast(0); val bottom = (y + r + 1f).toInt().coerceAtMost(height - 1)
        for (py in top..bottom) for (px in left..right) {
            val d = hypot(px + .5f - x, py + .5f - y)
            if (d >= r + .5f) continue
            val coverage = if (d <= core) 1f else ((r + .5f - d) / (r + .5f - core)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val i = py * width + px
            val startAlpha = (stroke.start[i] ushr 24) / 255f
            // Paint already there takes the picked colour at the pressure's share; a clear pixel takes it whole.
            val f = coverage * (share + (1f - share) * (1f - startAlpha))
            val grows = f > stroke.mask[i] + MASK_STEP || coverage > stroke.cover[i] + MASK_STEP ||
                (f >= 1f && stroke.mask[i] < 1f) || (coverage >= 1f && stroke.cover[i] < 1f)
            if (!grows) continue
            stroke.mask[i] = maxOf(stroke.mask[i], f); stroke.cover[i] = maxOf(stroke.cover[i], coverage)
            stroke.working[i] = mixed(stroke.start[i], stroke.color, stroke.mask[i], stroke.cover[i])
            stroke.touch(px, py)
        }
        dabX = x; dabY = y
    }
    fun finish(): Boolean {
        wet?.let { stroke ->
            wet = null
            val dirty = stroke.dirty() ?: return false
            val pixels = IntArray(dirty.width * dirty.height)
            for (row in 0 until dirty.height) stroke.working.copyInto(pixels, row * dirty.width,
                (dirty.top + row) * width + dirty.left, (dirty.top + row) * width + dirty.right)
            val write = surface.beginWrite("Mix paint")
            write.replacePremultipliedPixels(dirty, pixels)
            return record(write.commit())
        }
        val record = paint?.let { active ->
            active.finish(PaintBatch.empty(transactionId, ordinal++, true))
            active.publish().record.also { paint = null; erasing = false }
        } ?: blend?.let { active ->
            val remainder = hypot(lastX - dabX, lastY - dabY)
            if (remainder > .001f) depositBlend(active, lastX, lastY, lastPressure, (remainder / spacing).coerceAtMost(1f))
            try { active.commit() } finally { active.close(); blend = null }
        } ?: return false
        return record(record)
    }
    fun cancel() {
        wet = null
        paint?.cancel(); paint = null; erasing = false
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

    /** A mixing-brush stroke: the board when it began, the board now, and each pixel's share so far. */
    private inner class WetStroke(val start: IntArray, val working: IntArray, val mask: FloatArray, val cover: FloatArray, val argb: Int) {
        val color = MixColor.fromArgb(argb)
        private var left = Int.MAX_VALUE; private var top = Int.MAX_VALUE; private var right = -1; private var bottom = -1
        fun touch(x: Int, y: Int) {
            if (x < left) left = x; if (x > right) right = x; if (y < top) top = y; if (y > bottom) bottom = y
        }
        fun dirty(): PixelRect? = if (right < 0) null else PixelRect(left, top, right + 1, bottom + 1)
    }

    companion object {
        const val PAPER = 0
        /** The narrowest the brush gets at the lightest touch, as a share of its size. */
        private const val MIN_PRESSURE_SCALE = .2f
        private const val HARDNESS = .65f
        /** A pixel is mixed again only when its share has grown by this much, which keeps long strokes quick. */
        private const val MASK_STEP = 1f / 128f

        /** The picked colour's share of the mix over paint: light pressure blends, firm pressure covers. */
        fun paintShare(pressure: Float): Float = .25f + .6f * pressure.coerceIn(0f, 1f)

        /**
         * [start] (premultiplied) with the opaque [paint] mixed in: [f] is the paint's share of the colour,
         * [coverage] how much of the brush reached the pixel, which fills its alpha. Exactly [paint] where
         * [start] is clear or [f] is 1.
         */
        internal fun mixed(start: Int, paint: MixColor, f: Float, coverage: Float = f): Int {
            val share = f.coerceIn(0f, 1f)
            val startAlpha = (start ushr 24) / 255f
            val alpha = startAlpha + (1f - startAlpha) * coverage.coerceIn(0f, 1f)
            val paintArgb = (0xff shl 24) or ((paint.r * 255f).roundToInt() shl 16) or ((paint.g * 255f).roundToInt() shl 8) or (paint.b * 255f).roundToInt()
            if (startAlpha <= 0f || share >= 1f) return premultiplied((paintArgb and 0xffffff) or ((alpha * 255f).roundToInt().coerceIn(0, 255) shl 24))
            if (share <= 0f && coverage <= 0f) return start
            val under = MixColor.fromArgb(straight(start))
            val rgb = ColorMixing.mixRgb(under, paint, share, perceptual = true, brightness = 3)
            fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt()
            return premultiplied(((alpha * 255f).roundToInt().coerceIn(0, 255) shl 24) or (c(rgb.r) shl 16) or (c(rgb.g) shl 8) or c(rgb.b))
        }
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
        /**
         * A premultiplied pixel with [amount] (0..255) taken away. Rounds down, as the eraser's
         * finished stroke does, so the preview and the result are the same pixels.
         */
        private fun erasedPremultiplied(pixel: Int, amount: Int): Int {
            val keep = 255 - amount.coerceIn(0, 255)
            fun c(shift: Int) = (pixel ushr shift and 255) * keep / 255
            return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
        }
        private fun overPremultiplied(destination: Int, source: Int): Int {
            val inverse = 255 - (source ushr 24)
            fun c(shift: Int) = ((source ushr shift and 255) + (destination ushr shift and 255) * inverse / 255).coerceAtMost(255)
            return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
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

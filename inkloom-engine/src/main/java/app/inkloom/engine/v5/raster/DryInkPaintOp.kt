package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentRect
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaBlend
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileTransactionRecord
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

enum class DryBlend { SOURCE_OVER, DESTINATION_OUT, SOURCE_ATOP }

data class DryInkDefinition(
    val diameterPixels: Float,
    val colorArgb: Int,
    val opacity: Float = 1f,
    val minimumPressureScale: Float = .15f,
    val opacityPressureMinimum: Float = 1f,
    val flowPressureMinimum: Float = 1f,
    val hardness: Float = 1f,
    /** Anti-aliasing (BrushAntiAlias): the width of the hard edge's ramp, from none to 2 px. */
    val antiAlias: Int = app.inkloom.document.BrushAntiAlias.MEDIUM,
    /** At least 1 pixel: the line never gets thinner than one pixel. */
    val atLeastOnePixel: Boolean = false,
    val blend: DryBlend = DryBlend.SOURCE_OVER,
    val pencilGrain: Float = 0f,
    val grainSeed: Int = 0,
    val sizePressure: PressureResponse? = null,
    val sizeTilt: TiltResponse = TiltResponse.CONSTANT,
    val opacityPressure: PressureResponse? = null,
    val flowPressure: PressureResponse? = null,
) {
    init {
        require(diameterPixels.isFinite() && diameterPixels in .1f..app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        require(opacity.isFinite() && opacity in 0f..1f)
        require(minimumPressureScale.isFinite() && minimumPressureScale in 0f..1f)
        require(opacityPressureMinimum.isFinite() && opacityPressureMinimum in 0f..1f)
        require(flowPressureMinimum.isFinite() && flowPressureMinimum in 0f..1f)
        require(hardness.isFinite() && hardness in 0f..1f)
        require(pencilGrain.isFinite() && pencilGrain in 0f..1f)
    }
}

data class PublishedPaintDelta(
    val record: PixelTileTransactionRecord,
    val snapshot: PixelTileSurfaceSnapshot,
    val dirtyBounds: PixelRect?,
)

private const val CEILING_PRESSURE_STEPS = 8

/** Below this many pixels a step is not worth sharing between threads. */
private const val MINIMUM_SHARED_PIXELS = 32_768L

/** The stroke between two samples; [ceiling] is the most alpha it can give a pixel, the strengths are the ink's at its ends. */
private class InkSegment(
    val start: StrokeSample,
    val end: StrokeSample,
    val startRadius: Float,
    val endRadius: Float,
    val padding: Float,
    val bounds: PixelRect,
    val ceiling: Int,
    val startStrength: Float,
    val endStrength: Float,
)

/**
 * Incremental dry ink/pencil/eraser PaintOp. Each batch rasterizes only new segments into one
 * private sparse transaction. Finish performs no geometry reconstruction and no post-UP effect.
 */
class DryInkPaintOp(
    private val document: PixelTileSurface,
    private val definition: DryInkDefinition,
    private val selection: MaskTileSurfaceSnapshot? = null,
    private val sampleTransforms: List<PaintSampleTransform> = listOf(PaintSampleTransform.Identity),
    /** Anti-overflow: decides each pixel by the nearest centre on the stroke. */
    private val clip: DabClip? = null,
) : PaintOp {
    init {
        require(sampleTransforms.isNotEmpty())
    }
    override val capabilities = PaintOpCapabilities(
        kind = when {
            definition.blend == DryBlend.DESTINATION_OUT -> PaintOpKind.ERASER
            definition.pencilGrain > 0f -> PaintOpKind.PENCIL
            else -> PaintOpKind.DRY_INK
        },
        destinationSampling = definition.blend == DryBlend.DESTINATION_OUT,
        evolvesAfterInput = false,
        maximumHaloPixels = 1,
    )

    override fun begin(context: PaintOpContext): PaintOpSession {
        require(context.backdropGeneration == document.revision) {
            "Backdrop changed before PaintOp began"
        }
        return Session(
            context,
            ActiveStrokeDeltaTileSurface(
                document,
                "V5 ${capabilities.kind}",
                when (definition.blend) {
                    DryBlend.SOURCE_OVER -> ActiveStrokeDeltaBlend.SOURCE_OVER
                    DryBlend.DESTINATION_OUT -> ActiveStrokeDeltaBlend.DESTINATION_OUT
                    DryBlend.SOURCE_ATOP -> ActiveStrokeDeltaBlend.SOURCE_ATOP
                },
                context.composite,
            ),
        )
    }

    inner class Session constructor(
        private val context: PaintOpContext,
        private val delta: ActiveStrokeDeltaTileSurface,
    ) : CheckpointablePaintOpSession, AutoCloseable {
        override val presentationKind: PaintPresentationKind =
            when (definition.blend) {
                DryBlend.SOURCE_OVER -> PaintPresentationKind.SOURCE_DELTA
                DryBlend.DESTINATION_OUT -> PaintPresentationKind.ERASE_COVERAGE
                DryBlend.SOURCE_ATOP -> PaintPresentationKind.SOURCE_ATOP_DELTA
            }
        private val lastSamples = MutableList<StrokeSample?>(sampleTransforms.size) { null }
        private var lastOrdinal = -1L
        private var dirtyBounds: PixelRect? = null
        private var state = State.ACTIVE
        /**
         * The lowest alpha in each tile this stroke has drawn. Every blend here keeps the stronger
         * of old and new, so a segment that cannot reach above a tile's lowest alpha leaves the
         * tile as it is: a page-wide tip then skips the tiles it has already filled.
         */
        private val tileFloorAlpha = ConcurrentHashMap<PixelTileKey, Int>()

        val transactionId: Long get() = delta.transactionId
        val touchedTileCount: Int get() = delta.touchedTileCount
        val workingByteSize: Long get() = delta.workingByteSize

        override fun apply(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = false)

        override fun finish(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = true)

        override fun previewSnapshot(): PixelTileSurfaceSnapshot {
            requireActiveOrFinished()
            return delta.previewSnapshot()
        }

        override fun publish(): PublishedPaintDelta {
            check(state == State.FINISHED) { "PaintOp must finish before publication" }
            state = State.PUBLISHED
            val record = delta.publish()
            return PublishedPaintDelta(record, document.snapshot(), dirtyBounds)
        }

        override fun cancel() {
            requireActiveOrFinished()
            state = State.CANCELED
            delta.rollback()
        }

        override val supportsCheckpoints: Boolean get() = true
        override val checkpointedBytes: Long get() = delta.workingByteSize

        override fun checkpoint(): PaintCheckpoint {
            requireActive()
            return PaintCheckpoint(delta.openCheckpoint(), lastSamples.toList())
        }

        override fun restore(checkpoint: PaintCheckpoint) {
            requireActive()
            delta.rollbackToCheckpoint(checkpoint.id)
            tileFloorAlpha.clear()
            @Suppress("UNCHECKED_CAST")
            (checkpoint.state as List<StrokeSample?>).forEachIndexed { index, sample -> lastSamples[index] = sample }
        }

        override fun releaseOldestCheckpoint() = delta.releaseOldestCheckpoint()

        override fun close() {
            if (state == State.ACTIVE || state == State.FINISHED) cancel()
        }

        private fun applyInternal(batch: PaintBatch, finishing: Boolean): PaintResult {
            requireActive()
            require(batch.transactionId == context.transactionId)
            require(batch.ordinal == lastOrdinal + 1L) { "Paint batches must be consecutive" }
            require(finishing == batch.terminal) { "Terminal batch and finish call disagree" }
            lastOrdinal = batch.ordinal
            val segments = ArrayList<InkSegment>(batch.samples.size * sampleTransforms.size)
            sampleTransforms.forEachIndexed { transformIndex, transform ->
                batch.samples.forEach { input ->
                    val sample = transform.apply(input)
                    val previous = lastSamples[transformIndex]
                    val repeatedEndpoint = previous != null && previous.point == sample.point &&
                        previous.pressure == sample.pressure && previous.tiltRadians == sample.tiltRadians &&
                        previous.orientationRadians == sample.orientationRadians &&
                        previous.sizeScale == sample.sizeScale && previous.opacityScale == sample.opacityScale
                    if (!repeatedEndpoint) segment(previous ?: sample, sample)?.let(segments::add)
                    lastSamples[transformIndex] = sample
                }
            }
            // An anti-overflow clip works from the centre it was last asked about: one segment at a time.
            if (clip == null) rasterize(segments) else segments.forEach { rasterize(listOf(it)) }
            val batchDirtyBounds = segments.map { it.bounds }.reduceOrNull(PixelRect::union)
            batchDirtyBounds?.let { dirtyBounds = dirtyBounds?.union(it) ?: it }
            if (finishing) state = State.FINISHED
            return PaintResult(
                transactionId = context.transactionId,
                batchOrdinal = batch.ordinal,
                changed = batchDirtyBounds != null,
                dirtyBounds = batchDirtyBounds,
            )
        }

        private fun segment(start: StrokeSample, end: StrokeSample): InkSegment? {
            val floor = if (definition.atLeastOnePixel) .5f else 0f
            val startRadius = (radius(start.pressure, start.tiltRadians) * start.sizeScale).coerceAtLeast(floor)
            val endRadius = (radius(end.pressure, end.tiltRadians) * end.sizeScale).coerceAtLeast(floor)
            val padding = maxOf(startRadius, endRadius) + 1.5f
            val bounds = PixelRect(
                floor(minOf(start.point.x, end.point.x) - padding).toInt().coerceIn(0, document.logicalWidth),
                floor(minOf(start.point.y, end.point.y) - padding).toInt().coerceIn(0, document.logicalHeight),
                ceil(maxOf(start.point.x, end.point.x) + padding).toInt().coerceIn(0, document.logicalWidth),
                ceil(maxOf(start.point.y, end.point.y) + padding).toInt().coerceIn(0, document.logicalHeight),
            )
            if (bounds.isEmpty) return null
            // Pressure as it is worked out along the segment, so that its ends give exactly the same ink.
            return InkSegment(start, end, startRadius, endRadius, padding, bounds, segmentAlphaCeiling(start, end),
                strength(start.pressure), strength(start.pressure + (end.pressure - start.pressure)))
        }

        /** Draws [segments]. The strongest ink at a pixel stays, so tiles can be drawn in any order, and at the same time. */
        private fun rasterize(segments: List<InkSegment>) {
            val tileSize = document.tileSize
            val byTile = LinkedHashMap<PixelTileKey, MutableList<InkSegment>>()
            val dirty = LinkedHashMap<PixelTileKey, PixelRect>()
            var work = 0L
            for (segment in segments) {
                val bounds = segment.bounds
                for (row in bounds.top / tileSize..(bounds.bottom - 1) / tileSize) for (column in bounds.left / tileSize..(bounds.right - 1) / tileSize) {
                    val key = PixelTileKey(column, row)
                    if ((tileFloorAlpha[key] ?: -1) >= segment.ceiling) continue
                    val left = column * tileSize
                    val top = row * tileSize
                    val local = PixelRect(maxOf(bounds.left - left, 0), maxOf(bounds.top - top, 0),
                        minOf(bounds.right - left, tileSize), minOf(bounds.bottom - top, tileSize))
                    byTile.getOrPut(key, ::ArrayList) += segment
                    dirty[key] = dirty[key]?.union(local) ?: local
                    work += local.width.toLong() * local.height
                }
            }
            if (byTile.isEmpty()) return
            delta.editTiles(dirty, together = clip == null && work >= MINIMUM_SHARED_PIXELS) { key, pixels, stride ->
                val left = key.column * tileSize
                val top = key.row * tileSize
                for (segment in byTile.getValue(key)) drawSegment(segment, pixels, stride, left, top)
                tileFloorAlpha[key] = lowestAlpha(pixels, stride, minOf(tileSize, document.logicalWidth - left),
                    minOf(tileSize, document.logicalHeight - top))
            }
        }

        private fun drawSegment(segment: InkSegment, pixels: IntArray, stride: Int, tileLeft: Int, tileTop: Int) {
            val start = segment.start
            val end = segment.end
            val startX = start.point.x
            val startY = start.point.y
            val dx = end.point.x - startX
            val dy = end.point.y - startY
            val lengthSquared = dx * dx + dy * dy
            val left = maxOf(segment.bounds.left, tileLeft)
            val right = minOf(segment.bounds.right, tileLeft + document.tileSize)
            val top = maxOf(segment.bounds.top, tileTop)
            val bottom = minOf(segment.bounds.bottom, tileTop + document.tileSize)
            if (selection == null && clip == null && definition.pencilGrain <= 0f) {
                evenInk(segment, left + .5f, top + .5f, right - .5f, bottom - .5f)?.let { ink ->
                    val alpha = ink ushr 24
                    for (y in top until bottom) {
                        val row = (y - tileTop) * stride - tileLeft
                        for (index in row + left until row + right) if (pixels[index] ushr 24 < alpha) pixels[index] = ink
                    }
                    return
                }
            }
            for (y in top until bottom) {
                // The part of this row within reach of the segment.
                val centreY = y + .5f
                val away = maxOf(minOf(startY, end.point.y) - centreY, centreY - maxOf(startY, end.point.y), 0f)
                val reachSquared = segment.padding * segment.padding - away * away
                if (reachSquared <= 0f) continue
                val reach = sqrt(reachSquared)
                val from = maxOf(left, floor(minOf(startX, end.point.x) - reach).toInt())
                val until = minOf(right, ceil(maxOf(startX, end.point.x) + reach).toInt())
                val row = (y - tileTop) * stride - tileLeft
                for (x in from until until) {
                    val before = pixels[row + x]
                    if (before ushr 24 >= segment.ceiling) continue
                    val centreX = x + .5f
                    val t = if (lengthSquared <= 1e-6f) 0f else
                        (((centreX - startX) * dx + (centreY - startY) * dy) / lengthSquared).coerceIn(0f, 1f)
                    val nearestX = startX + dx * t
                    val nearestY = startY + dy * t
                    val radius = segment.startRadius + (segment.endRadius - segment.startRadius) * t
                    var coverage = coverage(sqrt((centreX - nearestX) * (centreX - nearestX) + (centreY - nearestY) * (centreY - nearestY)), radius)
                    if (coverage <= 0f) continue
                    selection?.let { mask ->
                        val selectionX = ((x + .5f) * mask.logicalWidth / document.logicalWidth)
                            .toInt().coerceIn(0, mask.logicalWidth - 1)
                        val selectionY = ((y + .5f) * mask.logicalHeight / document.logicalHeight)
                            .toInt().coerceIn(0, mask.logicalHeight - 1)
                        coverage *= mask.alphaAt(selectionX, selectionY) / 255f
                    }
                    clip?.let { coverage *= it.alphaAt(x, y, nearestX, nearestY) }
                    if (coverage <= 0f) continue
                    if (definition.pencilGrain > 0f) coverage *= grain(x, y)
                    coverage *= start.opacityScale + (end.opacityScale - start.opacityScale) * t
                    pixels[row + x] = if (definition.blend == DryBlend.DESTINATION_OUT) eraseCoverageOver(before, coverage)
                        // Beside a big tip most pixels lie at one of the ends.
                        else sourceOver(before, coverage, when (t) {
                            0f -> segment.startStrength
                            1f -> segment.endStrength
                            else -> strength(start.pressure + (end.pressure - start.pressure) * t)
                        })
                }
            }
        }

        private fun lowestAlpha(pixels: IntArray, stride: Int, width: Int, height: Int): Int {
            var lowest = 255
            for (y in 0 until height) {
                val row = y * stride
                for (x in 0 until width) {
                    val alpha = pixels[row + x] ushr 24
                    if (alpha < lowest) { lowest = alpha; if (lowest == 0) return 0 }
                }
            }
            return lowest
        }

        /**
         * The most alpha this segment can give any pixel: full coverage at the strongest pressure
         * between its ends. Pressure curves are sampled along the way, with one level to spare;
         * a segment that stays the same has its exact ink.
         */
        private fun segmentAlphaCeiling(start: StrokeSample, end: StrokeSample): Int {
            val opacityScale = maxOf(start.opacityScale, end.opacityScale)
            if (start.pressure == end.pressure && start.opacityScale == end.opacityScale) {
                return inkAlpha(if (definition.blend == DryBlend.DESTINATION_OUT) 255f * definition.opacity else strength(start.pressure), opacityScale)
            }
            if (definition.blend == DryBlend.DESTINATION_OUT) {
                return minOf(255, (255f * definition.opacity * opacityScale).toInt() + 1)
            }
            var strongest = 0f
            for (step in 0..CEILING_PRESSURE_STEPS) {
                val pressure = start.pressure + (end.pressure - start.pressure) * step / CEILING_PRESSURE_STEPS
                val pressureOpacity = definition.opacityPressure?.evaluate(pressure) ?: (definition.opacityPressureMinimum +
                    (1f - definition.opacityPressureMinimum) * pressure.coerceIn(0f, 1f))
                val pressureFlow = definition.flowPressure?.evaluate(pressure) ?: (definition.flowPressureMinimum +
                    (1f - definition.flowPressureMinimum) * pressure.coerceIn(0f, 1f))
                strongest = maxOf(strongest, pressureOpacity * pressureFlow)
            }
            return minOf(255, (((definition.colorArgb ushr 24) and 0xff) * definition.opacity * strongest * opacityScale).toInt() + 1)
        }

        private fun radius(pressure: Float, tiltRadians: Float): Float {
            val scale = definition.sizePressure?.evaluate(pressure) ?: (definition.minimumPressureScale +
                (1f - definition.minimumPressureScale) * pressure.coerceIn(0f, 1f))
            return definition.diameterPixels * scale * definition.sizeTilt.evaluate(tiltRadians) * .5f
        }

        /**
         * The one pixel value [segment] gives all of this rectangle of pixel centres, or null when it differs there:
         * so under a big tip, where a tile lies wholly beside one end and inside the edge.
         */
        private fun evenInk(segment: InkSegment, left: Float, top: Float, right: Float, bottom: Float): Int? {
            val start = segment.start
            val end = segment.end
            val dx = end.point.x - start.point.x
            val dy = end.point.y - start.point.y
            val lengthSquared = dx * dx + dy * dy
            // The place along the segment is lowest and highest at corners of the rectangle.
            fun along(x: Float, y: Float) = ((x - start.point.x) * dx + (y - start.point.y) * dy) / lengthSquared
            val t = when {
                lengthSquared <= 1e-6f -> 0f
                along(if (dx > 0f) right else left, if (dy > 0f) bottom else top) <= 0f -> 0f
                along(if (dx > 0f) left else right, if (dy > 0f) top else bottom) >= 1f -> 1f
                else -> return null
            }
            val x = start.point.x + dx * t
            val y = start.point.y + dy * t
            val farX = maxOf(x - left, right - x)
            val farY = maxOf(y - top, bottom - y)
            if (coverage(sqrt(farX * farX + farY * farY), segment.startRadius + (segment.endRadius - segment.startRadius) * t) < 1f) return null
            val opacityScale = start.opacityScale + (end.opacityScale - start.opacityScale) * t
            return if (definition.blend == DryBlend.DESTINATION_OUT) eraseCoverageOver(0, opacityScale)
                else sourceOver(0, opacityScale, if (t == 0f) segment.startStrength else segment.endStrength)
        }

        /** How much of a pixel [distance] from the stroke's centre line a tip of [radius] covers. */
        private fun coverage(distance: Float, radius: Float): Float {
            val soft = radius * (1f - definition.hardness) * .85f
            // The anti-aliasing ramp lies inside the edge; a softer tip's own ramp wins when wider.
            return if (soft > edgeRamp) ((radius + minOf(.5f, soft * .5f) - distance) / soft).coerceIn(0f, 1f)
                // A line thinner than the ramp keeps a one-pixel edge, so thin and tapered lines stay visible.
                else if (radius < edgeRamp) (radius + .5f - distance).coerceIn(0f, 1f)
                else app.inkloom.document.BrushAntiAlias.edgeCoverage(radius - distance, definition.antiAlias)
        }

        private val edgeRamp = app.inkloom.document.BrushAntiAlias.rampWidth(definition.antiAlias)

        private fun grain(x: Int, y: Int): Float {
            var value = x * 0x1f1f1f1f + y * 0x45d9f3b + definition.grainSeed
            value = value xor (value ushr 16)
            value *= 0x45d9f3b
            value = value xor (value ushr 16)
            val noise = (value and 0xffff) / 65535f
            return 1f - definition.pencilGrain * (.25f + noise * .75f)
        }

        /** The ink's alpha, 0 to 255, at full coverage. */
        private fun strength(pressure: Float): Float {
            val pressureOpacity = definition.opacityPressure?.evaluate(pressure) ?: (definition.opacityPressureMinimum +
                (1f - definition.opacityPressureMinimum) * pressure.coerceIn(0f, 1f))
            val pressureFlow = definition.flowPressure?.evaluate(pressure) ?: (definition.flowPressureMinimum +
                (1f - definition.flowPressureMinimum) * pressure.coerceIn(0f, 1f))
            return ((definition.colorArgb ushr 24) and 0xff) * definition.opacity * pressureOpacity * pressureFlow
        }

        private fun inkAlpha(strength: Float, coverage: Float): Int = (strength * coverage).toInt().coerceIn(0, 255)

        private fun sourceOver(destination: Int, coverage: Float, strength: Float): Int {
            val sourceAlpha = inkAlpha(strength, coverage)
            // Segments are geometry of one continuous ribbon, not separate deposits.
            // The delta is gesture-local; source-over against the previous stroke happens
            // exactly once at publication. Repeated caps must not darken sample joints.
            if (sourceAlpha <= (destination ushr 24)) return destination
            return (sourceAlpha shl 24) or
                ((((definition.colorArgb ushr 16) and 0xff) * sourceAlpha / 255) shl 16) or
                ((((definition.colorArgb ushr 8) and 0xff) * sourceAlpha / 255) shl 8) or
                ((definition.colorArgb and 0xff) * sourceAlpha / 255)
        }

        private fun eraseCoverageOver(destination: Int, coverage: Float): Int {
            val eraseAlpha = inkAlpha(255f * definition.opacity, coverage)
            val existing = (destination ushr 24) and 0xff
            val accumulated = maxOf(eraseAlpha, existing)
            return (accumulated shl 24) or (accumulated shl 16) or (accumulated shl 8) or accumulated
        }

        private fun requireActive() = check(state == State.ACTIVE) { "PaintOp session is $state" }
        private fun requireActiveOrFinished() = check(state == State.ACTIVE || state == State.FINISHED) {
            "PaintOp session is $state"
        }

    }

    private enum class State { ACTIVE, FINISHED, PUBLISHED, CANCELED }
}

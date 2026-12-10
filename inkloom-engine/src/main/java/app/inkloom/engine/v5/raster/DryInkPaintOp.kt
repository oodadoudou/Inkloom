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

/** One pixel's place on a segment; the session reuses one, as a big tip touches millions of pixels a segment. */
private class SegmentFootprint {
    var coverage = 0f
    var pressure = 0f
    var opacityScale = 0f
    var centreX = 0f
    var centreY = 0f
}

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
        private val footprint = SegmentFootprint()
        /**
         * The lowest alpha in each tile this stroke has drawn. Every blend here keeps the stronger
         * of old and new, so a segment that cannot reach above a tile's lowest alpha leaves the
         * tile as it is: a page-wide tip then skips the tiles it has already filled.
         */
        private val tileFloorAlpha = HashMap<PixelTileKey, Int>()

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
            var changed = false
            var batchDirtyBounds: PixelRect? = null
            sampleTransforms.forEachIndexed { transformIndex, transform ->
                batch.samples.forEach { input ->
                    val sample = transform.apply(input)
                    val previous = lastSamples[transformIndex]
                    val repeatedEndpoint = previous != null && previous.point == sample.point &&
                        previous.pressure == sample.pressure && previous.tiltRadians == sample.tiltRadians &&
                        previous.orientationRadians == sample.orientationRadians &&
                        previous.sizeScale == sample.sizeScale && previous.opacityScale == sample.opacityScale
                    if (!repeatedEndpoint) rasterizeSegment(previous ?: sample, sample)?.let { bounds ->
                        dirtyBounds = dirtyBounds?.union(bounds) ?: bounds
                        batchDirtyBounds = batchDirtyBounds?.union(bounds) ?: bounds
                        changed = true
                    }
                    lastSamples[transformIndex] = sample
                }
            }
            if (finishing) state = State.FINISHED
            return PaintResult(
                transactionId = context.transactionId,
                batchOrdinal = batch.ordinal,
                changed = changed,
                dirtyBounds = batchDirtyBounds,
            )
        }

        private fun rasterizeSegment(start: StrokeSample, end: StrokeSample): PixelRect? {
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
            val ceiling = segmentAlphaCeiling(start, end)
            val firstColumn = bounds.left / document.tileSize
            val lastColumn = (bounds.right - 1) / document.tileSize
            val firstRow = bounds.top / document.tileSize
            val lastRow = (bounds.bottom - 1) / document.tileSize
            for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                val tileLeft = column * document.tileSize
                val tileTop = row * document.tileSize
                val overlap = bounds.intersect(
                    PixelRect(
                        tileLeft,
                        tileTop,
                        minOf(tileLeft + document.tileSize, document.logicalWidth),
                        minOf(tileTop + document.tileSize, document.logicalHeight),
                    )
                )
                if (overlap.isEmpty) continue
                val key = PixelTileKey(column, row)
                if ((tileFloorAlpha[key] ?: -1) >= ceiling) continue
                val local = PixelRect(
                    overlap.left - tileLeft,
                    overlap.top - tileTop,
                    overlap.right - tileLeft,
                    overlap.bottom - tileTop,
                )
                delta.editTile(key, local) { pixels, stride ->
                    for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                        segmentCoverage(x + .5f, y + .5f, start, end, startRadius, endRadius)
                        var coverage = footprint.coverage
                        if (coverage <= 0f) continue
                        selection?.let { mask ->
                            val selectionX = ((x + .5f) * mask.logicalWidth / document.logicalWidth)
                                .toInt().coerceIn(0, mask.logicalWidth - 1)
                            val selectionY = ((y + .5f) * mask.logicalHeight / document.logicalHeight)
                                .toInt().coerceIn(0, mask.logicalHeight - 1)
                            coverage *= mask.alphaAt(selectionX, selectionY) / 255f
                        }
                        clip?.let { coverage *= it.alphaAt(x, y, footprint.centreX, footprint.centreY) }
                        if (coverage <= 0f) continue
                        if (definition.pencilGrain > 0f) coverage *= grain(x, y)
                        val index = (y - tileTop) * stride + x - tileLeft
                        pixels[index] = when (definition.blend) {
                            DryBlend.SOURCE_OVER -> sourceOver(pixels[index], coverage * footprint.opacityScale, footprint.pressure)
                            DryBlend.DESTINATION_OUT -> eraseCoverageOver(pixels[index], coverage * footprint.opacityScale)
                            DryBlend.SOURCE_ATOP -> sourceOver(pixels[index], coverage * footprint.opacityScale, footprint.pressure)
                        }
                    }
                    tileFloorAlpha[key] = lowestAlpha(pixels, stride, minOf(document.tileSize, document.logicalWidth - tileLeft),
                        minOf(document.tileSize, document.logicalHeight - tileTop))
                }
            }
            return bounds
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
         * between its ends. Pressure curves are sampled along the way, with one level to spare.
         */
        private fun segmentAlphaCeiling(start: StrokeSample, end: StrokeSample): Int {
            val opacityScale = maxOf(start.opacityScale, end.opacityScale)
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

        private fun segmentCoverage(
            x: Float,
            y: Float,
            start: StrokeSample,
            end: StrokeSample,
            startRadius: Float,
            endRadius: Float,
        ) {
            val dx = end.point.x - start.point.x
            val dy = end.point.y - start.point.y
            val lengthSquared = dx * dx + dy * dy
            val t = if (lengthSquared <= 1e-6f) 0f else
                (((x - start.point.x) * dx + (y - start.point.y) * dy) / lengthSquared).coerceIn(0f, 1f)
            val centerX = start.point.x + dx * t
            val centerY = start.point.y + dy * t
            val radius = startRadius + (endRadius - startRadius) * t
            val distance = sqrt((x - centerX) * (x - centerX) + (y - centerY) * (y - centerY))
            val soft = radius * (1f - definition.hardness) * .85f
            // The anti-aliasing ramp lies inside the edge; a softer tip's own ramp wins when wider.
            footprint.coverage = if (soft > edgeRamp) ((radius + minOf(.5f, soft * .5f) - distance) / soft).coerceIn(0f, 1f)
                    // A line thinner than the ramp keeps a one-pixel edge, so thin and tapered lines stay visible.
                    else if (radius < edgeRamp) (radius + .5f - distance).coerceIn(0f, 1f)
                    else app.inkloom.document.BrushAntiAlias.edgeCoverage(radius - distance, definition.antiAlias)
            footprint.pressure = start.pressure + (end.pressure - start.pressure) * t
            footprint.opacityScale = start.opacityScale + (end.opacityScale - start.opacityScale) * t
            footprint.centreX = centerX
            footprint.centreY = centerY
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

        private fun sourceOver(destination: Int, coverage: Float, pressure: Float): Int {
            val pressureOpacity = definition.opacityPressure?.evaluate(pressure) ?: (definition.opacityPressureMinimum +
                (1f - definition.opacityPressureMinimum) * pressure.coerceIn(0f, 1f))
            val pressureFlow = definition.flowPressure?.evaluate(pressure) ?: (definition.flowPressureMinimum +
                (1f - definition.flowPressureMinimum) * pressure.coerceIn(0f, 1f))
            val sourceAlpha = (((definition.colorArgb ushr 24) and 0xff) * definition.opacity * pressureOpacity * pressureFlow * coverage)
                .toInt().coerceIn(0, 255)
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
            val eraseAlpha = (255f * definition.opacity * coverage).toInt().coerceIn(0, 255)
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

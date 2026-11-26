package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.engine.v5.material.DocumentPaperGrain
import app.inkloom.engine.v5.material.BrushTipMask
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
import app.inkloom.brushpresetv5.DabTransferMode
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.pow

enum class DualBrushCompositeMode {
    NORMAL,
    MULTIPLY,
    ADD_GLOW,
    SUBTRACT,
    DARKEN,
    LIGHTEN,
    SCREEN,
    OVERLAY,
    COLOR_DODGE,
    COLOR_BURN,
    LINEAR_BURN,
    HARD_MIX,
    HEIGHT_LINEAR,
}

data class DualBrushCompositeDefinition(val mode: DualBrushCompositeMode = DualBrushCompositeMode.NORMAL)

/** A ribbon tip is cut into bands about this many source rows high, at most [RIBBON_MAX_BANDS]. */
private const val RIBBON_BAND_ROWS = 4
private const val RIBBON_MAX_BANDS = 48

data class StampBrushDefinition(
    val kind: PaintOpKind = PaintOpKind.DECORATION,
    val diameterPixels: Float,
    val colorArgb: Int,
    val opacity: Float = 1f,
    val flow: Float = 1f,
    val spacingRatio: Float = .12f,
    val spacingReferencePixels: Float = diameterPixels,
    val tips: List<BrushTipMask>,
    val grain: BrushTipMask? = null,
    val paperGrain: DocumentPaperGrain? = null,
    val grainDensity: Float = 0f,
    val grainScalePercent: Float = 100f,
    val grainMovement: Float = 0f,
    val grainZoom: Float = 0f,
    val grainRotationRadians: Float = 0f,
    val grainPhaseX: Float = 0f,
    val grainPhaseY: Float = 0f,
    val grainOffsetJitter: Boolean = false,
    val sizePressure: PressureResponse = PressureResponse.CONSTANT,
    val sizeTilt: TiltResponse = TiltResponse.CONSTANT,
    val opacityPressure: PressureResponse = PressureResponse.CONSTANT,
    val flowPressure: PressureResponse = PressureResponse.CONSTANT,
    val roundness: Float = 1f,
    val rotationRadians: Float = 0f,
    val followStrokeDirection: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val renderSeed: Int = 0,
    val particlesPerPlot: Int = 1,
    val scatterRadiusPixels: Float = 0f,
    val scatterBias: Float = 0f,
    val randomRotationRadians: Float = 0f,
    val repeatStationarySamples: Boolean = false,
    val transferMode: DabTransferMode = DabTransferMode.UNIFORM_GLAZE,
    val lateralPathJitterPixels: Float = 0f,
    val longitudinalPathJitterPixels: Float = 0f,
    val horizontalRoundnessJitter: Float = 0f,
    val verticalRoundnessJitter: Float = 0f,
    val directionRotationFactor: Float = 0f,
    val strokeRotationJitterRadians: Float = 0f,
    val particlesPerPlotJitter: Float = 0f,
    val blend: DryBlend = DryBlend.SOURCE_OVER,
    val tipOrder: app.inkloom.brushpresetv5.TipOrder = app.inkloom.brushpresetv5.TipOrder.RANDOM,
    /** Lay tips end to end along the stroke, turned to follow it (CSP ribbon). */
    val ribbon: Boolean = false,
    /** Per-dab colour variation: hue in degrees either way, saturation and value as fractions either way. */
    val hueJitterDegrees: Float = 0f,
    val saturationJitter: Float = 0f,
    val valueJitter: Float = 0f,
) {
    val jittersColor: Boolean get() = hueJitterDegrees > 0f || saturationJitter > 0f || valueJitter > 0f

    /**
     * Ribbon tips cut into thin bands along their height, so a long tip bends with the stroke: each
     * band is laid and turned on its own. Bands run bottom first, as the tip's top points forward.
     */
    val ribbonBands: List<List<BrushTipMask>> by lazy {
        if (!ribbon) emptyList() else tips.map { tip ->
            val count = (tip.height / RIBBON_BAND_ROWS).coerceIn(1, RIBBON_MAX_BANDS)
            (count - 1 downTo 0).map { tip.band(it, count) }
        }
    }

    init {
        require(diameterPixels.isFinite() && diameterPixels in .1f..4096f)
        require(opacity.isFinite() && opacity in 0f..1f)
        require(flow.isFinite() && flow in 0f..1f)
        require(spacingRatio.isFinite() && spacingRatio in .005f..4f)
        require(spacingReferencePixels.isFinite() && spacingReferencePixels in .1f..4096f)
        require(tips.isNotEmpty())
        require(grainDensity.isFinite() && grainDensity in 0f..1f)
        require(grainScalePercent.isFinite() && grainScalePercent in 1f..4000f)
        require(grainMovement.isFinite() && grainMovement in 0f..1f)
        require(grainZoom.isFinite() && grainZoom in 0f..1f)
        require(grainRotationRadians.isFinite())
        require(roundness.isFinite() && roundness in .01f..1f)
        require(rotationRadians.isFinite())
        require(particlesPerPlot in 1..32)
        require(scatterRadiusPixels.isFinite() && scatterRadiusPixels >= 0f)
        require(scatterBias.isFinite() && scatterBias in -1f..1f)
        require(randomRotationRadians.isFinite() && randomRotationRadians >= 0f)
        require(lateralPathJitterPixels.isFinite() && lateralPathJitterPixels >= 0f)
        require(longitudinalPathJitterPixels.isFinite() && longitudinalPathJitterPixels >= 0f)
        require(horizontalRoundnessJitter.isFinite() && horizontalRoundnessJitter in 0f..1f)
        require(verticalRoundnessJitter.isFinite() && verticalRoundnessJitter in 0f..1f)
        require(directionRotationFactor.isFinite() && directionRotationFactor in -1f..1f)
        require(strokeRotationJitterRadians.isFinite() && strokeRotationJitterRadians >= 0f)
        require(particlesPerPlotJitter.isFinite() && particlesPerPlotJitter in 0f..1f)
        require(kind in setOf(PaintOpKind.PENCIL, PaintOpKind.DRY_BRUSH, PaintOpKind.ERASER, PaintOpKind.AIRBRUSH, PaintOpKind.DECORATION))
    }
}

/**
 * Append-only shape-stamp PaintOp for imported Ink/Pencil/Decoration and brush-shaped erasers.
 * Fractional spacing state crosses batch boundaries, so MOVE and UP never replay older samples.
 */
class StampPaintOp(
    private val document: PixelTileSurface,
    private val definition: StampBrushDefinition,
    private val selection: MaskTileSurfaceSnapshot? = null,
    secondaryDefinitions: List<StampBrushDefinition> = emptyList(),
    private val sampleTransforms: List<PaintSampleTransform> = listOf(PaintSampleTransform.Identity),
    dualComposite: DualBrushCompositeDefinition? = null,
) : PaintOp {
    private val streamDefinitions = listOf(definition) + secondaryDefinitions
    private val dualComposite = dualComposite ?: secondaryDefinitions.singleOrNull()?.let {
        DualBrushCompositeDefinition()
    }

    init {
        require(sampleTransforms.isNotEmpty())
        require(this.dualComposite == null || secondaryDefinitions.size == 1) {
            "Dual brush compositing requires exactly one secondary stream"
        }
    }

    override val capabilities = PaintOpCapabilities(
        kind = if (definition.blend == DryBlend.DESTINATION_OUT) PaintOpKind.ERASER else definition.kind,
        destinationSampling = definition.blend == DryBlend.DESTINATION_OUT,
        evolvesAfterInput = false,
        maximumHaloPixels = 1,
    )

    override fun begin(context: PaintOpContext): PaintOpSession {
        require(document.pixelFormat == app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        require(context.backdropGeneration == document.revision)
        return Session(
            context,
            ActiveStrokeDeltaTileSurface(
                document,
                "V5 ${capabilities.kind} stamp",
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
        private var state = State.ACTIVE
        private var lastOrdinal = -1L
        private val streams = streamDefinitions.map { StreamRuntime(it, context.transactionId) }
        private val streamStates = sampleTransforms.map { streams.map { StreamState() } }
        private val dualCoverage = if (dualComposite != null) {
            List(2) { linkedMapOf<PixelTileKey, ByteArray>() }
        } else emptyList()
        private var dirtyBounds: PixelRect? = null

        override fun apply(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = false)

        override fun finish(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = true)

        override fun previewSnapshot(): PixelTileSurfaceSnapshot {
            requireActiveOrFinished()
            return delta.previewSnapshot()
        }

        override fun publish(): PublishedPaintDelta {
            check(state == State.FINISHED)
            state = State.PUBLISHED
            val record = delta.publish()
            return PublishedPaintDelta(record, document.snapshot(), dirtyBounds)
        }

        override fun cancel() {
            requireActiveOrFinished()
            state = State.CANCELED
            delta.rollback()
        }

        override fun close() {
            if (state == State.ACTIVE || state == State.FINISHED) cancel()
        }

        /** Dual brushes keep coverage tiles outside the delta, which a checkpoint does not save. */
        override val supportsCheckpoints: Boolean get() = dualComposite == null

        override fun checkpoint(): PaintCheckpoint {
            check(state == State.ACTIVE && supportsCheckpoints)
            return PaintCheckpoint(delta.openCheckpoint(), streamStates.map { states -> states.map(StreamState::copy) })
        }

        override fun restore(checkpoint: PaintCheckpoint) {
            check(state == State.ACTIVE && supportsCheckpoints)
            delta.rollbackToCheckpoint(checkpoint.id)
            @Suppress("UNCHECKED_CAST")
            (checkpoint.state as List<List<StreamState>>).forEachIndexed { transformIndex, states ->
                states.forEachIndexed { streamIndex, saved -> streamStates[transformIndex][streamIndex].assign(saved) }
            }
        }

        override fun releaseOldestCheckpoint() = delta.releaseOldestCheckpoint()

        private fun applyInternal(batch: PaintBatch, finishing: Boolean): PaintResult {
            check(state == State.ACTIVE)
            require(batch.transactionId == context.transactionId)
            require(batch.ordinal == lastOrdinal + 1L)
            require(finishing == batch.terminal)
            lastOrdinal = batch.ordinal

            var batchDirty: PixelRect? = null
            val dualDabs = if (dualComposite != null) List(2) { mutableListOf<ResolvedDab>() } else emptyList()
            sampleTransforms.forEachIndexed { transformIndex, transform ->
                streams.forEachIndexed { streamIndex, stream ->
                    val streamState = streamStates[transformIndex][streamIndex]
                    val dabs = dualDabs.getOrNull(streamIndex) ?: mutableListOf()
                    batch.samples.forEach { input ->
                        val sample = transform.apply(input)
                        val previous = streamState.lastSample
                        if (previous == null) {
                            resolveDabs(sample, directionRadians = stream.definition.rotationRadians, dabs, stream, streamState)
                            streamState.distanceToNextDab = nextSpacing(sample, stream.definition, streamState)
                        } else if (!sameSample(previous, sample)) {
                            emitSegment(previous, sample, dabs, stream, streamState)
                        } else if (stream.definition.repeatStationarySamples) {
                            resolveDabs(sample, stream.definition.rotationRadians, dabs, stream, streamState)
                        }
                        streamState.lastSample = sample
                    }
                    if (dualComposite == null) {
                        rasterize(dabs, stream)?.let { bounds ->
                            batchDirty = batchDirty?.union(bounds) ?: bounds
                        }
                    }
                }
            }
            if (dualComposite != null) {
                val dirtyTiles = linkedMapOf<PixelTileKey, PixelRect>()
                dualDabs.forEachIndexed { streamIndex, dabs ->
                    rasterizeCoverage(dabs, streams[streamIndex], dualCoverage[streamIndex]).forEach { (key, dirty) ->
                        dirtyTiles[key] = dirtyTiles[key]?.union(dirty) ?: dirty
                    }
                }
                compositeDualCoverage(dirtyTiles)?.let { bounds ->
                    batchDirty = batchDirty?.union(bounds) ?: bounds
                }
            }
            if (batchDirty != null) dirtyBounds = dirtyBounds?.union(batchDirty) ?: batchDirty
            if (finishing) state = State.FINISHED
            return PaintResult(context.transactionId, batch.ordinal, batchDirty != null, batchDirty)
        }

        private fun emitSegment(
            start: StrokeSample,
            end: StrokeSample,
            output: MutableList<ResolvedDab>,
            stream: StreamRuntime,
            streamState: StreamState,
        ) {
            val dx = end.point.x - start.point.x
            val dy = end.point.y - start.point.y
            val length = hypot(dx, dy)
            if (length <= 1e-4f) return
            val direction = atan2(dy, dx)
            var travelled = 0f
            // Residual phase may be smaller than a full dab spacing; clamping it
            // makes dense input reports lose distance (or never emit another dab).
            var remaining = streamState.distanceToNextDab.coerceAtLeast(0f)
            while (travelled + remaining <= length) {
                travelled += remaining
                val t = (travelled / length).coerceIn(0f, 1f)
                val sample = interpolate(start, end, t)
                resolveDabs(sample, direction, output, stream, streamState)
                remaining = nextSpacing(sample, stream.definition, streamState)
            }
            streamState.distanceToNextDab = (remaining - (length - travelled)).coerceAtLeast(0f)
        }

        private fun resolveDabs(
            sample: StrokeSample,
            directionRadians: Float,
            output: MutableList<ResolvedDab>,
            stream: StreamRuntime,
            streamState: StreamState,
        ) {
            val definition = stream.definition
            val count = jitteredStampCount(definition.particlesPerPlot, definition.particlesPerPlotJitter,
                randomUnit(streamState.dabSequence, 71, definition.renderSeed))
            repeat(count) { particle ->
                output += resolveDab(sample, directionRadians, particle, stream, streamState)
            }
        }

        private fun resolveDab(
            sample: StrokeSample,
            directionRadians: Float,
            particle: Int,
            stream: StreamRuntime,
            streamState: StreamState,
        ): ResolvedDab {
            val definition = stream.definition
            val dabSequence = streamState.dabSequence
            val size = definition.diameterPixels * definition.sizePressure.evaluate(sample.pressure) *
                definition.sizeTilt.evaluate(sample.tiltRadians) * sample.sizeScale
            val tipIndex = if (definition.ribbon) {
                if (streamState.ribbonBand == 0) streamState.ribbonTip = tipIndex(definition.tipOrder, streamState.ribbonTipOrdinal,
                    stream.transactionId, definition.renderSeed, definition.tips.size)
                streamState.ribbonTip
            } else tipIndex(definition.tipOrder, dabSequence, stream.transactionId, definition.renderSeed, definition.tips.size)
            val fullTip = definition.tips[tipIndex]
            val bands = if (definition.ribbon) definition.ribbonBands[tipIndex] else null
            val tip = bands?.get(streamState.ribbonBand) ?: fullTip
            val aspect = fullTip.width.toFloat() / fullTip.height
            val horizontalRoundness = 1f - randomUnit(dabSequence, particle * 13 + 7, definition.renderSeed) *
                definition.horizontalRoundnessJitter
            val verticalRoundness = 1f - randomUnit(dabSequence, particle * 13 + 8, definition.renderSeed) *
                definition.verticalRoundnessJitter
            val radiusX = ((if (aspect >= 1f) size * .5f else size * aspect * .5f) * horizontalRoundness).coerceAtLeast(.05f)
            val radiusY = (if (aspect <= 1f) size * .5f else size / aspect * .5f)
                .times(definition.roundness * verticalRoundness).coerceAtLeast(.05f)
            // A ribbon runs the tip's vertical axis along the stroke, as CSP does: each band is its share of the
            // tip's height, and the next band starts where this one ends.
            if (bands != null) {
                val bandHeight = radiusY * tip.height / fullTip.height
                streamState.ribbonLength = (bandHeight * 2f).coerceAtLeast(.25f)
                streamState.ribbonBand += 1
                if (streamState.ribbonBand == bands.size) { streamState.ribbonBand = 0; streamState.ribbonTipOrdinal += 1 }
            }
            val dabRadiusY = if (bands != null) (radiusY * tip.height / fullTip.height).coerceAtLeast(.05f) else radiusY
            val scatterAngle = randomUnit(dabSequence, particle * 2, definition.renderSeed) * (Math.PI * 2.0).toFloat()
            val scatterUnit = randomUnit(dabSequence, particle * 2 + 1, definition.renderSeed)
            val scatterExponent = if (definition.scatterBias >= 0f) {
                .5f + definition.scatterBias * 3.5f
            } else {
                .5f / (1f + -definition.scatterBias * 3f)
            }
            val scatterDistance = scatterUnit.pow(scatterExponent) * definition.scatterRadiusPixels
            val randomRotation = (randomUnit(dabSequence, particle * 2 + 2, definition.renderSeed) * 2f - 1f) *
                definition.randomRotationRadians
            val strokeRotation = streamState.strokeRotationRadians ?: (
                (randomUnit(context.transactionId, 89, definition.renderSeed) * 2f - 1f) * definition.strokeRotationJitterRadians
                ).also { streamState.strokeRotationRadians = it }
            val angle = definition.rotationRadians + randomRotation + when {
                definition.ribbon -> directionRadians + (Math.PI / 2).toFloat()
                definition.followStylusOrientation -> sample.orientationRadians
                definition.followStrokeDirection -> directionRadians
                else -> directionRadians * definition.directionRotationFactor
            } + strokeRotation
            val lateral = (randomUnit(dabSequence, particle * 17 + 11, definition.renderSeed) * 2f - 1f) *
                definition.lateralPathJitterPixels
            val longitudinal = (randomUnit(dabSequence, particle * 17 + 12, definition.renderSeed) * 2f - 1f) *
                definition.longitudinalPathJitterPixels
            return ResolvedDab(
                centerX = sample.point.x + cos(scatterAngle) * scatterDistance +
                    cos(directionRadians) * longitudinal - sin(directionRadians) * lateral,
                centerY = sample.point.y + sin(scatterAngle) * scatterDistance +
                    sin(directionRadians) * longitudinal + cos(directionRadians) * lateral,
                radiusX = radiusX,
                radiusY = dabRadiusY,
                angleRadians = angle,
                depositedAlpha = definition.opacity * definition.flow *
                    definition.opacityPressure.evaluate(sample.pressure) *
                    definition.flowPressure.evaluate(sample.pressure) * sample.opacityScale,
                tip = tip,
                paperAttenuation = definition.paperGrain?.strengthAt(sample.tiltRadians) ?: 0f,
                sequence = dabSequence,
                colorArgb = if (definition.jittersColor) jitteredColor(definition, dabSequence * 31 + particle) else definition.colorArgb,
            )
                .also { streamState.dabSequence++ }
        }

        /** A ribbon's next tip starts where the last one ended; other brushes use their spacing. */
        private fun nextSpacing(sample: StrokeSample, definition: StampBrushDefinition, streamState: StreamState): Float =
            if (definition.ribbon) streamState.ribbonLength * RIBBON_OVERLAP else spacingFor(sample, definition)

        private fun spacingFor(sample: StrokeSample, definition: StampBrushDefinition): Float =
            (definition.spacingReferencePixels * definition.sizePressure.evaluate(sample.pressure) * sample.sizeScale *
                definition.spacingRatio).coerceAtLeast(.25f)

        private fun rasterize(dabs: List<ResolvedDab>, stream: StreamRuntime): PixelRect? {
            if (dabs.isEmpty()) return null
            val definition = stream.definition
            val byTile = linkedMapOf<PixelTileKey, MutableList<ResolvedDab>>()
            val tileDirty = linkedMapOf<PixelTileKey, PixelRect>()
            var allDirty: PixelRect? = null
            dabs.forEach { dab ->
                val bounds = dab.bounds(document.logicalWidth, document.logicalHeight)
                if (bounds.isEmpty) return@forEach
                allDirty = allDirty?.union(bounds) ?: bounds
                val firstColumn = bounds.left / document.tileSize
                val lastColumn = (bounds.right - 1) / document.tileSize
                val firstRow = bounds.top / document.tileSize
                val lastRow = (bounds.bottom - 1) / document.tileSize
                for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                    val key = PixelTileKey(column, row)
                    val tileBounds = PixelRect(
                        column * document.tileSize,
                        row * document.tileSize,
                        minOf((column + 1) * document.tileSize, document.logicalWidth),
                        minOf((row + 1) * document.tileSize, document.logicalHeight),
                    )
                    val overlap = bounds.intersect(tileBounds)
                    if (overlap.isEmpty) continue
                    byTile.getOrPut(key, ::mutableListOf) += dab
                    val local = PixelRect(
                        overlap.left - tileBounds.left,
                        overlap.top - tileBounds.top,
                        overlap.right - tileBounds.left,
                        overlap.bottom - tileBounds.top,
                    )
                    tileDirty[key] = tileDirty[key]?.union(local) ?: local
                }
            }
            byTile.forEach { (key, tileDabs) ->
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val localDirty = requireNotNull(tileDirty[key])
                delta.editTile(key, localDirty) { pixels, stride ->
                    for (dab in tileDabs) {
                        val overlap = dab.bounds(document.logicalWidth, document.logicalHeight).intersect(
                            PixelRect(
                                tileLeft + localDirty.left,
                                tileTop + localDirty.top,
                                tileLeft + localDirty.right,
                                tileTop + localDirty.bottom,
                            )
                        )
                        if (selection == null && definition.paperGrain == null &&
                            definition.transferMode == DabTransferMode.UNIFORM_GLAZE &&
                            definition.blend != DryBlend.DESTINATION_OUT
                        ) {
                            val tip = dab.nativeTip
                            val grain = stream.nativeGrain
                            if (NativeRasterOps.depositUniformStamp(
                                pixels, stride, tileLeft, tileTop,
                                overlap.left, overlap.top, overlap.right, overlap.bottom,
                                dab.centerX, dab.centerY, dab.radiusX, dab.radiusY,
                                dab.cosine, dab.sine, dab.depositedAlpha,
                                tip.coverage, tip.width, tip.height,
                                grain?.coverage, grain?.width ?: 0, grain?.height ?: 0,
                                definition.grainDensity, stream.grainCosine, stream.grainSine,
                                stream.grainWavelength, definition.grainMovement,
                                stream.grainPhaseX, stream.grainPhaseY, dab.colorArgb,
                            )) continue
                        }
                        for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                            var coverage = transferredCoverage(coverageAt(dab, definition, stream, x, y), definition.transferMode)
                            if (coverage <= 0f) continue
                            selection?.let { mask ->
                                val selectionX = ((x + .5f) * mask.logicalWidth / document.logicalWidth)
                                    .toInt().coerceIn(0, mask.logicalWidth - 1)
                                val selectionY = ((y + .5f) * mask.logicalHeight / document.logicalHeight)
                                    .toInt().coerceIn(0, mask.logicalHeight - 1)
                                coverage *= mask.alphaAt(selectionX, selectionY) / 255f
                            }
                            if (coverage <= 0f) continue
                            val index = (y - tileTop) * stride + x - tileLeft
                            pixels[index] = when (definition.blend) {
                                DryBlend.SOURCE_OVER -> if (definition.transferMode.usesMaximumTransfer()) {
                                    maximumTransfer(pixels[index], dab.colorArgb, coverage)
                                } else sourceOver(pixels[index], dab.colorArgb, coverage)
                                DryBlend.DESTINATION_OUT -> eraseCoverageOver(pixels[index], coverage)
                                DryBlend.SOURCE_ATOP -> sourceOver(pixels[index], dab.colorArgb, coverage)
                            }
                        }
                    }
                }
            }
            return allDirty
        }

        private fun rasterizeCoverage(
            dabs: List<ResolvedDab>,
            stream: StreamRuntime,
            coverageTiles: MutableMap<PixelTileKey, ByteArray>,
        ): Map<PixelTileKey, PixelRect> {
            if (dabs.isEmpty()) return emptyMap()
            val definition = stream.definition
            val byTile = linkedMapOf<PixelTileKey, MutableList<ResolvedDab>>()
            val dirtyByTile = linkedMapOf<PixelTileKey, PixelRect>()
            dabs.forEach { dab ->
                val bounds = dab.bounds(document.logicalWidth, document.logicalHeight)
                if (bounds.isEmpty) return@forEach
                for (row in bounds.top / document.tileSize..(bounds.bottom - 1) / document.tileSize) {
                    for (column in bounds.left / document.tileSize..(bounds.right - 1) / document.tileSize) {
                        val key = PixelTileKey(column, row)
                        val tileLeft = column * document.tileSize
                        val tileTop = row * document.tileSize
                        val tileBounds = PixelRect(
                            tileLeft,
                            tileTop,
                            minOf(tileLeft + document.tileSize, document.logicalWidth),
                            minOf(tileTop + document.tileSize, document.logicalHeight),
                        )
                        val overlap = bounds.intersect(tileBounds)
                        if (overlap.isEmpty) continue
                        byTile.getOrPut(key, ::mutableListOf) += dab
                        val local = PixelRect(
                            overlap.left - tileLeft,
                            overlap.top - tileTop,
                            overlap.right - tileLeft,
                            overlap.bottom - tileTop,
                        )
                        dirtyByTile[key] = dirtyByTile[key]?.union(local) ?: local
                    }
                }
            }
            byTile.forEach { (key, tileDabs) ->
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val localDirty = requireNotNull(dirtyByTile[key])
                val alpha = coverageTiles.getOrPut(key) { ByteArray(document.tileSize * document.tileSize) }
                tileDabs.forEach dabLoop@ { dab ->
                    val overlap = dab.bounds(document.logicalWidth, document.logicalHeight).intersect(
                        PixelRect(
                            tileLeft + localDirty.left,
                            tileTop + localDirty.top,
                            tileLeft + localDirty.right,
                            tileTop + localDirty.bottom,
                        ),
                    )
                    if (definition.paperGrain == null) {
                        val tip = dab.nativeTip
                        val grain = stream.nativeGrain
                        if (NativeRasterOps.accumulateStampCoverage(
                            alpha, document.tileSize, tileLeft, tileTop,
                            overlap.left, overlap.top, overlap.right, overlap.bottom,
                            dab.centerX, dab.centerY, dab.radiusX, dab.radiusY,
                            dab.cosine, dab.sine, dab.depositedAlpha,
                            tip.coverage, tip.width, tip.height,
                            grain?.coverage, grain?.width ?: 0, grain?.height ?: 0,
                            definition.grainDensity, stream.grainCosine, stream.grainSine,
                            stream.grainWavelength, definition.grainMovement,
                            stream.grainPhaseX, stream.grainPhaseY,
                        )) return@dabLoop
                    }
                    for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                        val incoming = (coverageAt(dab, definition, stream, x, y) * 255f + .5f).toInt().coerceIn(0, 255)
                        if (incoming == 0) continue
                        val index = (y - tileTop) * document.tileSize + x - tileLeft
                        val existing = alpha[index].toInt() and 0xff
                        alpha[index] = (incoming + existing * (255 - incoming) / 255).coerceAtMost(255).toByte()
                    }
                }
            }
            return dirtyByTile
        }

        private fun compositeDualCoverage(dirtyTiles: Map<PixelTileKey, PixelRect>): PixelRect? {
            if (dirtyTiles.isEmpty()) return null
            val composite = requireNotNull(dualComposite)
            var allDirty: PixelRect? = null
            dirtyTiles.forEach { (key, localDirty) ->
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val primary = dualCoverage[0][key]
                val secondary = dualCoverage[1][key]
                delta.editTile(key, localDirty) { pixels, stride ->
                    if (selection == null && NativeRasterOps.compositeDualCoverage(
                        pixels, primary, secondary, stride,
                        localDirty.left, localDirty.top, localDirty.right, localDirty.bottom,
                        composite.mode.ordinal, definition.colorArgb, definition.blend == DryBlend.DESTINATION_OUT,
                    )) return@editTile
                    for (localY in localDirty.top until localDirty.bottom) {
                        for (localX in localDirty.left until localDirty.right) {
                            val x = tileLeft + localX
                            val y = tileTop + localY
                            val index = localY * stride + localX
                            val alphaIndex = localY * document.tileSize + localX
                            var coverage = combineDualCoverage(
                                (primary?.get(alphaIndex)?.toInt() ?: 0) and 0xff,
                                (secondary?.get(alphaIndex)?.toInt() ?: 0) and 0xff,
                                composite.mode,
                            ) / 255f
                            selection?.let { mask ->
                                val selectionX = ((x + .5f) * mask.logicalWidth / document.logicalWidth)
                                    .toInt().coerceIn(0, mask.logicalWidth - 1)
                                val selectionY = ((y + .5f) * mask.logicalHeight / document.logicalHeight)
                                    .toInt().coerceIn(0, mask.logicalHeight - 1)
                                coverage *= mask.alphaAt(selectionX, selectionY) / 255f
                            }
                            pixels[index] = when (definition.blend) {
                                DryBlend.SOURCE_OVER -> sourcePixel(definition.colorArgb, coverage)
                                DryBlend.DESTINATION_OUT -> coveragePixel(coverage)
                                DryBlend.SOURCE_ATOP -> sourcePixel(definition.colorArgb, coverage)
                            }
                        }
                    }
                }
                val documentDirty = PixelRect(
                    tileLeft + localDirty.left,
                    tileTop + localDirty.top,
                    tileLeft + localDirty.right,
                    tileTop + localDirty.bottom,
                )
                allDirty = allDirty?.union(documentDirty) ?: documentDirty
            }
            return allDirty
        }

        private fun coverageAt(
            dab: ResolvedDab,
            definition: StampBrushDefinition,
            stream: StreamRuntime,
            x: Int,
            y: Int,
        ): Float {
            var coverage = dab.coverageAt(x + .5f, y + .5f) * dab.depositedAlpha
            if (coverage <= 0f) return 0f
            definition.paperGrain?.let { paper ->
                coverage *= paper.coverageAt(x + .5f, y + .5f, dab.paperAttenuation)
            }
            definition.grain?.let { grain ->
                val movement = definition.grainMovement
                val grainX = x + .5f - dab.centerX * (1f - movement)
                val grainY = y + .5f - dab.centerY * (1f - movement)
                val rotatedX = stream.grainCosine * grainX + stream.grainSine * grainY
                val rotatedY = -stream.grainSine * grainX + stream.grainCosine * grainY
                fun repeat(value: Float): Float = value - kotlin.math.floor(value)
                val sampled = grain.coverageAt(
                    repeat(rotatedX / stream.grainWavelength + stream.grainPhaseX),
                    repeat(rotatedY / stream.grainWavelength + stream.grainPhaseY),
                )
                coverage *= 1f - definition.grainDensity + sampled * definition.grainDensity
            }
            return coverage.coerceIn(0f, 1f)
        }

        private fun requireActiveOrFinished() = check(state == State.ACTIVE || state == State.FINISHED)
    }

    private class StreamState {
        var lastSample: StrokeSample? = null
        var distanceToNextDab: Float = 0f
        var dabSequence: Long = 0L
        var strokeRotationRadians: Float? = null
        /** The length along the stroke of the last ribbon band placed. */
        var ribbonLength: Float = 1f
        var ribbonTip: Int = 0
        var ribbonBand: Int = 0
        var ribbonTipOrdinal: Long = 0L

        fun copy(): StreamState = StreamState().also { it.assign(this) }

        fun assign(other: StreamState) {
            lastSample = other.lastSample
            distanceToNextDab = other.distanceToNextDab
            dabSequence = other.dabSequence
            strokeRotationRadians = other.strokeRotationRadians
            ribbonLength = other.ribbonLength
            ribbonTip = other.ribbonTip
            ribbonBand = other.ribbonBand
            ribbonTipOrdinal = other.ribbonTipOrdinal
        }
    }

    private data class StreamRuntime(val definition: StampBrushDefinition, val transactionId: Long) {
        val grainPhaseX = definition.grainPhaseX + if (definition.grainOffsetJitter) strokeGrainPhase(transactionId, definition.renderSeed, 101) else 0f
        val grainPhaseY = definition.grainPhaseY + if (definition.grainOffsetJitter) strokeGrainPhase(transactionId, definition.renderSeed, 102) else 0f
        val nativeGrain = definition.grain?.nativeLevel(0)
        val grainCosine = cos(definition.grainRotationRadians)
        val grainSine = sin(definition.grainRotationRadians)
        val grainWavelength = (
            definition.diameterPixels * definition.grainScalePercent / 100f *
                (100f / definition.diameterPixels.coerceAtLeast(.1f)).pow(definition.grainZoom)
            ).coerceAtLeast(1f)
    }

    private data class ResolvedDab(
        val centerX: Float,
        val centerY: Float,
        val radiusX: Float,
        val radiusY: Float,
        val angleRadians: Float,
        val depositedAlpha: Float,
        val tip: BrushTipMask,
        val paperAttenuation: Float,
        val sequence: Long,
        val colorArgb: Int,
    ) {
        val cosine = cos(angleRadians)
        val sine = sin(angleRadians)
        private val tipLevel = tip.levelForOutput(radiusX * 2f, radiusY * 2f)
        val nativeTip = tip.nativeLevel(tipLevel)

        fun bounds(width: Int, height: Int): PixelRect {
            val extentX = kotlin.math.abs(cosine * radiusX) + kotlin.math.abs(sine * radiusY) + 1f
            val extentY = kotlin.math.abs(sine * radiusX) + kotlin.math.abs(cosine * radiusY) + 1f
            return PixelRect(
                floor(centerX - extentX).toInt().coerceIn(0, width),
                floor(centerY - extentY).toInt().coerceIn(0, height),
                ceil(centerX + extentX).toInt().coerceIn(0, width),
                ceil(centerY + extentY).toInt().coerceIn(0, height),
            )
        }

        fun coverageAt(x: Float, y: Float): Float {
            val dx = x - centerX
            val dy = y - centerY
            val localX = cosine * dx + sine * dy
            val localY = -sine * dx + cosine * dy
            return tip.coverageAtPixel(localX, localY, radiusX, radiusY, cosine, sine, tipLevel)
        }
    }

    private enum class State { ACTIVE, FINISHED, PUBLISHED, CANCELED }

    companion object {
        fun transferredCoverage(alpha: Float, mode: DabTransferMode): Float {
            if (mode == DabTransferMode.UNIFORM_GLAZE) {
                // Preserve the original Float cancellation/rounding; returning alpha directly
                // changes coverage for small values. pow(x, 1) itself adds no transformation.
                return (1f - (1f - alpha.coerceIn(0f, 1f))).coerceIn(0f, 1f)
            }
            val exponent = when (mode) {
                DabTransferMode.LIGHT_GLAZE -> .65f
                DabTransferMode.UNIFORM_GLAZE -> 1f
                DabTransferMode.INTENSE_GLAZE -> 1.25f
                DabTransferMode.HEAVY_GLAZE -> 1.5f
                DabTransferMode.UNIFORM_BLENDING -> 1.75f
                DabTransferMode.INTENSE_BLENDING -> 2f
            }
            return (1f - (1f - alpha.coerceIn(0f, 1f)).pow(exponent)).coerceIn(0f, 1f)
        }

        private fun DabTransferMode.usesMaximumTransfer(): Boolean =
            this == DabTransferMode.LIGHT_GLAZE || this == DabTransferMode.HEAVY_GLAZE

        private fun maximumTransfer(destination: Int, colorArgb: Int, coverage: Float): Int {
            val incoming = sourcePixel(colorArgb, coverage)
            return if ((incoming ushr 24) > (destination ushr 24)) incoming else destination
        }

        fun combineDualCoverage(primary: Int, secondary: Int, mode: DualBrushCompositeMode): Int {
            val base = primary.coerceIn(0, 255) / 255f
            val blend = secondary.coerceIn(0, 255) / 255f
            val value = when (mode) {
                DualBrushCompositeMode.NORMAL -> blend + base * (1f - blend)
                DualBrushCompositeMode.MULTIPLY -> base * blend
                DualBrushCompositeMode.ADD_GLOW -> minOf(1f, base + blend)
                DualBrushCompositeMode.SUBTRACT -> maxOf(0f, base - blend)
                DualBrushCompositeMode.DARKEN -> minOf(base, blend)
                DualBrushCompositeMode.LIGHTEN -> maxOf(base, blend)
                DualBrushCompositeMode.SCREEN -> 1f - (1f - base) * (1f - blend)
                DualBrushCompositeMode.OVERLAY -> if (base <= .5f) 2f * base * blend else 1f - 2f * (1f - base) * (1f - blend)
                DualBrushCompositeMode.COLOR_DODGE -> if (blend >= 1f - DUAL_EPSILON) {
                    if (base <= DUAL_EPSILON) 0f else 1f
                } else minOf(1f, base / (1f - blend))
                DualBrushCompositeMode.COLOR_BURN -> if (base >= 1f - DUAL_EPSILON) {
                    1f
                } else if (blend <= DUAL_EPSILON) {
                    0f
                } else 1f - minOf(1f, (1f - base) / blend)
                DualBrushCompositeMode.LINEAR_BURN -> maxOf(0f, base + blend - 1f)
                DualBrushCompositeMode.HARD_MIX -> if (base + blend >= 1f) 1f else 0f
                DualBrushCompositeMode.HEIGHT_LINEAR -> base * (1f - blend)
            }
            return (value.coerceIn(0f, 1f) * 255f + .5f).toInt()
        }

        private const val DUAL_EPSILON = 1f / 65_535f

        /** Ribbon bands overlap by a hair so curves show no seams. */
        private const val RIBBON_OVERLAP = .9f

        /** The length along the stroke of a ribbon tip of [size] (its larger side) and width/height [aspect]:
         * its height, since a ribbon runs the tip's vertical axis along the stroke. */
        fun ribbonLength(size: Float, aspect: Float): Float =
            (if (aspect <= 1f) size else size / aspect).coerceAtLeast(.25f)

        /** The brush colour moved by up to the definition's hue, saturation and value jitter, the same for the same [key]. */
        fun jitteredColor(definition: StampBrushDefinition, key: Long): Int {
            val color = definition.colorArgb
            val r = (color ushr 16 and 255) / 255f; val g = (color ushr 8 and 255) / 255f; val b = (color and 255) / 255f
            val max = maxOf(r, g, b); val min = minOf(r, g, b); val delta = max - min
            var hue = when {
                delta == 0f -> 0f
                max == r -> 60f * (((g - b) / delta) % 6f)
                max == g -> 60f * ((b - r) / delta + 2f)
                else -> 60f * ((r - g) / delta + 4f)
            }
            var saturation = if (max == 0f) 0f else delta / max
            var value = max
            fun spread(channel: Int) = randomUnit(key, channel, definition.renderSeed) * 2f - 1f
            hue = ((hue + spread(201) * definition.hueJitterDegrees) % 360f + 360f) % 360f
            saturation = (saturation + spread(202) * definition.saturationJitter).coerceIn(0f, 1f)
            value = (value + spread(203) * definition.valueJitter).coerceIn(0f, 1f)
            val chroma = value * saturation
            val x = chroma * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
            val m = value - chroma
            val (red, green, blue) = when ((hue / 60f).toInt()) {
                0 -> Triple(chroma, x, 0f); 1 -> Triple(x, chroma, 0f); 2 -> Triple(0f, chroma, x)
                3 -> Triple(0f, x, chroma); 4 -> Triple(x, 0f, chroma); else -> Triple(chroma, 0f, x)
            }
            fun channel(v: Float) = ((v + m) * 255f + .5f).toInt().coerceIn(0, 255)
            return (color and 0xff000000.toInt()) or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
        }

        /** The tip the [sequence]th dab of stroke [transactionId] uses among [count] tips. */
        fun tipIndex(order: app.inkloom.brushpresetv5.TipOrder, sequence: Long, transactionId: Long, seed: Int, count: Int): Int {
            if (count <= 1) return 0
            return when (order) {
                app.inkloom.brushpresetv5.TipOrder.RANDOM -> deterministicTipIndex(sequence, seed, count)
                app.inkloom.brushpresetv5.TipOrder.REPEAT -> (sequence % count).toInt()
                app.inkloom.brushpresetv5.TipOrder.PING_PONG -> {
                    val period = 2L * (count - 1)
                    val step = (sequence % period).toInt()
                    if (step < count) step else (period - step).toInt()
                }
                app.inkloom.brushpresetv5.TipOrder.PER_STROKE -> deterministicTipIndex(transactionId, seed, count)
            }
        }

        private fun deterministicTipIndex(sequence: Long, seed: Int, count: Int): Int {
            if (count == 1) return 0
            var value = sequence xor seed.toLong().shl(32)
            value = (value xor (value ushr 30)) * -4658895280553007687L
            value = (value xor (value ushr 27)) * -7723592293110705685L
            value = value xor (value ushr 31)
            return ((value and Long.MAX_VALUE) % count).toInt()
        }

        private fun randomUnit(sequence: Long, channel: Int, seed: Int): Float {
            var value = sequence xor seed.toLong().shl(32) xor (channel.toLong() * -7046029254386353131L)
            value = (value xor (value ushr 30)) * -4658895280553007687L
            value = (value xor (value ushr 27)) * -7723592293110705685L
            value = value xor (value ushr 31)
            return ((value ushr 40) and 0xffffff).toFloat() / 0xffffff
        }

        private fun interpolate(start: StrokeSample, end: StrokeSample, t: Float): StrokeSample = StrokeSample(
            inputSequence = end.inputSequence,
            point = app.inkloom.engine.v5.coordinates.DocumentPoint(
                start.point.x + (end.point.x - start.point.x) * t,
                start.point.y + (end.point.y - start.point.y) * t,
            ),
            eventTimeNanos = start.eventTimeNanos + ((end.eventTimeNanos - start.eventTimeNanos) * t).toLong(),
            pressure = start.pressure + (end.pressure - start.pressure) * t,
            tiltRadians = start.tiltRadians + (end.tiltRadians - start.tiltRadians) * t,
            orientationRadians = start.orientationRadians + (end.orientationRadians - start.orientationRadians) * t,
            sizeScale = start.sizeScale + (end.sizeScale - start.sizeScale) * t,
            opacityScale = start.opacityScale + (end.opacityScale - start.opacityScale) * t,
        )

        private fun sameSample(left: StrokeSample, right: StrokeSample): Boolean =
            left.point == right.point && left.pressure == right.pressure &&
                left.tiltRadians == right.tiltRadians && left.orientationRadians == right.orientationRadians &&
                left.sizeScale == right.sizeScale && left.opacityScale == right.opacityScale

        private fun sourceOver(destination: Int, sourceColor: Int, alpha: Float): Int {
            val sourceAlpha = (((sourceColor ushr 24) and 0xff) * alpha).toInt().coerceIn(0, 255)
            if (sourceAlpha == 0) return destination
            val inverse = 255 - sourceAlpha
            val destinationAlpha = (destination ushr 24) and 0xff
            val sourceRed = ((sourceColor ushr 16) and 0xff) * sourceAlpha / 255
            val sourceGreen = ((sourceColor ushr 8) and 0xff) * sourceAlpha / 255
            val sourceBlue = (sourceColor and 0xff) * sourceAlpha / 255
            return ((sourceAlpha + destinationAlpha * inverse / 255).coerceAtMost(255) shl 24) or
                ((sourceRed + ((destination ushr 16) and 0xff) * inverse / 255).coerceAtMost(255) shl 16) or
                ((sourceGreen + ((destination ushr 8) and 0xff) * inverse / 255).coerceAtMost(255) shl 8) or
                (sourceBlue + (destination and 0xff) * inverse / 255).coerceAtMost(255)
        }

        private fun eraseCoverageOver(destination: Int, alpha: Float): Int {
            val incoming = (255f * alpha).toInt().coerceIn(0, 255)
            val existing = (destination ushr 24) and 0xff
            return coveragePixel((incoming + existing * (255 - incoming) / 255) / 255f)
        }

        private fun coveragePixel(alpha: Float): Int {
            val value = (alpha.coerceIn(0f, 1f) * 255f + .5f).toInt()
            return (value shl 24) or (value shl 16) or (value shl 8) or value
        }

        private fun sourcePixel(color: Int, alpha: Float): Int {
            val value = (((color ushr 24) and 0xff) * alpha.coerceIn(0f, 1f) + .5f).toInt().coerceIn(0, 255)
            return (value shl 24) or
                ((((color ushr 16) and 0xff) * value / 255) shl 16) or
                ((((color ushr 8) and 0xff) * value / 255) shl 8) or
                ((color and 0xff) * value / 255)
        }
    }
}

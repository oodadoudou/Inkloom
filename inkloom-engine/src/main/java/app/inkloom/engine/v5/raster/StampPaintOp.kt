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
import app.inkloom.engine.v5.surface.TileWorkers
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
    /** Page pixels per pixel of the texture image at scale 100%; 0 measures the texture by the brush size (GrainTile). */
    val grainPixelsPerTexel: Float = 0f,
    val grainRotationRadians: Float = 0f,
    val grainPhaseX: Float = 0f,
    val grainPhaseY: Float = 0f,
    val grainOffsetJitter: Boolean = false,
    val sizePressure: PressureResponse = PressureResponse.CONSTANT,
    /** Spray: pen pressure for each particle's size and for how many particles a plot lays. */
    val particleSizePressure: PressureResponse = PressureResponse.CONSTANT,
    val particleDensityPressure: PressureResponse = PressureResponse.CONSTANT,
    /** At least 1 pixel: no dab is laid thinner than one pixel. */
    val atLeastOnePixel: Boolean = false,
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
    /** Anti-aliasing (BrushAntiAlias): how the tip's edge pixels are kept. */
    val antiAlias: Int = app.inkloom.document.BrushAntiAlias.MEDIUM,
    /** Texture mode (TextureComposite) for [grain]. */
    val grainMode: Int = app.inkloom.document.TextureComposite.MULTIPLY,
    /** Apply by each plot: on, every dab is textured; off, the texture caps the stroke once. */
    val grainPerPlot: Boolean = true,
    /** The texture's light-pressure amount (BrushMaterials.pressedDensity); 0 leaves its density as it is. */
    val grainLightPressure: Float = 0f,
    /**
     * The brush settings' Shape: a pattern lying on the page that eats into each dab's soft edge
     * where it is light, so the stroke's rim breaks up as paint bleeding into paper. Every dab sees
     * the same pattern at a spot, so going over it keeps the rim. Null draws the tip as it is.
     */
    val edgePattern: BrushTipMask? = null,
    /** How far [edgePattern] eats in, 0 to 1. */
    val edgePatternStrength: Float = 0f,
    /** The page pixels [edgePattern] spans before it repeats. */
    val edgePatternWavelength: Float = 128f,
    /** Tip flips. */
    val flipHorizontal: app.inkloom.brushpresetv5.TipFlip = app.inkloom.brushpresetv5.TipFlip.OFF,
    val flipVertical: app.inkloom.brushpresetv5.TipFlip = app.inkloom.brushpresetv5.TipFlip.OFF,
    /** Blend brush tips with Darken: overlapping dabs keep the darker, not build up. */
    val darkenTips: Boolean = false,
    /** Lay tips end to end along the stroke, turned to follow it (ribbon). */
    val ribbon: Boolean = false,
    /** Direction of thickness: true thins the tip's height, false its width. */
    val thicknessVertical: Boolean = true,
    /** Color jitter Change target (DabColorJitter.TARGET_*). */
    val colorJitterTarget: Int = DabColorJitter.TARGET_BOTH,
    /** Spray toward center and Direction of whole spray. */
    val particlesTowardCenter: Boolean = false,
    val particlesShareRotation: Boolean = false,
    /** Per-dab colour variation: hue in degrees either way, saturation and value as fractions either way. */
    val hueJitterDegrees: Float = 0f,
    val saturationJitter: Float = 0f,
    val valueJitter: Float = 0f,
    /** The colour dabs may mix toward, up to [subColorJitter] of the way. */
    val subColorArgb: Int = colorArgb,
    val subColorJitter: Float = 0f,
    /** Drawn once per stroke, before each dab's own jitter (Randomize per stroke). */
    val strokeColorJitter: ColorJitterAmounts = ColorJitterAmounts.NONE,
) {
    val dabColorJitter: ColorJitterAmounts get() = ColorJitterAmounts(hueJitterDegrees, saturationJitter, valueJitter, subColorJitter)
    val jittersColor: Boolean get() = dabColorJitter.isActive || strokeColorJitter.isActive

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
        require(diameterPixels.isFinite() && diameterPixels in .1f..app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        require(opacity.isFinite() && opacity in 0f..1f)
        require(flow.isFinite() && flow in 0f..1f)
        require(spacingRatio.isFinite() && spacingRatio in .005f..4f)
        require(spacingReferencePixels.isFinite() && spacingReferencePixels in .1f..app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        require(tips.isNotEmpty())
        require(grainDensity.isFinite() && grainDensity in 0f..1f)
        require(grainLightPressure.isFinite() && grainLightPressure in 0f..1f)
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
        require(subColorJitter.isFinite() && subColorJitter in 0f..1f)
        require(kind in setOf(PaintOpKind.PENCIL, PaintOpKind.DRY_BRUSH, PaintOpKind.ERASER, PaintOpKind.AIRBRUSH, PaintOpKind.DECORATION))
    }

    /**
     * Apply by each plot off, in a mode that looks at how dense the paint is: the texture is worked
     * out from the stroke as a whole, after its dabs have added up. Multiply needs no such step, as a
     * cap on the stroke (strokeTextureCap) comes to the same.
     */
    val texturesWholeStroke: Boolean get() = grain != null && !grainPerPlot && grainDensity > 0f &&
        grainMode != app.inkloom.document.TextureComposite.MULTIPLY

    /** The native depositors know only a tip read by whole pixels, Multiply texture by each plot, no flips and build-up. */
    val nativeCoverage: Boolean get() = app.inkloom.document.BrushAntiAlias.readsTipByWholePixels(antiAlias) && edgePattern == null &&
        (grain == null || grainMode == app.inkloom.document.TextureComposite.MULTIPLY && grainPerPlot) &&
        flipHorizontal == app.inkloom.brushpresetv5.TipFlip.OFF && flipVertical == app.inkloom.brushpresetv5.TipFlip.OFF && !darkenTips &&
        tips.none { it.subShare != null || it.ownColor != null }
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
    /** Anti-overflow: decides each pixel by the dab's centre. */
    private val clip: DabClip? = null,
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
        private val streams = streamDefinitions.map { definition ->
            StreamRuntime(definition, context.transactionId).also { it.pageTexture = pageTexture(it); it.pageTextureEdge = pageTextureEdge(it) }
        }
        private val streamStates = sampleTransforms.map { streams.map { StreamState() } }
        private val dualCoverage = if (dualComposite != null) {
            List(2) { linkedMapOf<PixelTileKey, ByteArray>() }
        } else emptyList()
        /** The stroke's paint before its texture, where the texture is laid on the stroke as a whole. */
        private val strokeCoverage = if (dualComposite == null && definition.texturesWholeStroke) StrokeCoverageTiles(document.tileSize) else null
        private var dirtyBounds: PixelRect? = null
        /** The first dab's, and whether every dab since laid the same one: then a full pixel stays as it is. */
        private var strokeInk: Ink? = null
        private var oneInk = streamDefinitions.size == 1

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
        override val checkpointedBytes: Long get() = delta.workingByteSize + (strokeCoverage?.byteSize ?: 0L)

        override fun checkpoint(): PaintCheckpoint {
            check(state == State.ACTIVE && supportsCheckpoints)
            val id = delta.openCheckpoint()
            strokeCoverage?.openCheckpoint(id)
            return PaintCheckpoint(id, streamStates.map { states -> states.map(StreamState::copy) })
        }

        override fun restore(checkpoint: PaintCheckpoint) {
            check(state == State.ACTIVE && supportsCheckpoints)
            delta.rollbackToCheckpoint(checkpoint.id)
            strokeCoverage?.rollbackToCheckpoint(checkpoint.id)
            @Suppress("UNCHECKED_CAST")
            (checkpoint.state as List<List<StreamState>>).forEachIndexed { transformIndex, states ->
                states.forEachIndexed { streamIndex, saved -> streamStates[transformIndex][streamIndex].assign(saved) }
            }
        }

        override fun releaseOldestCheckpoint() {
            delta.releaseOldestCheckpoint()
            strokeCoverage?.releaseOldestCheckpoint()
        }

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
                        // The dual brush (every stream after the first) adds its own Starting and ending.
                        val sample = transform.apply(input).let { if (streamIndex > 0) it.channels.forDual(it) else it }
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
            val authored = jitteredStampCount(definition.particlesPerPlot, definition.particlesPerPlotJitter,
                randomUnit(streamState.dabSequence, 71, definition.renderSeed))
            val densityScale = (if (definition.particleDensityPressure.enabled) definition.particleDensityPressure.evaluate(sample.pressure) else 1f) *
                sample.channels.particleDensity
            val count = if (densityScale == 1f) authored else kotlin.math.round(authored * densityScale).toInt().coerceIn(1, 32)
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
            val size = (definition.diameterPixels * definition.sizePressure.evaluate(sample.pressure) *
                definition.particleSizePressure.evaluate(sample.pressure) * sample.channels.particleSize *
                definition.sizeTilt.evaluate(sample.tiltRadians) * sample.sizeScale).let { if (definition.atLeastOnePixel) it.coerceAtLeast(1f) else it }
            val tipIndex = if (definition.ribbon) {
                if (streamState.ribbonBand == 0) streamState.ribbonTip = tipIndex(definition.tipOrder, streamState.ribbonTipOrdinal,
                    stream.transactionId, definition.renderSeed, definition.tips.size)
                streamState.ribbonTip
            } else tipIndex(definition.tipOrder, dabSequence, stream.transactionId, definition.renderSeed, definition.tips.size)
            // One time only and One random cycle draw nothing once every tip has been used.
            val exhausted = tipIndex < 0
            val fullTip = definition.tips[tipIndex.coerceAtLeast(0)]
            val bands = if (definition.ribbon) definition.ribbonBands[tipIndex.coerceAtLeast(0)] else null
            val tip = bands?.get(streamState.ribbonBand) ?: fullTip
            val aspect = fullTip.width.toFloat() / fullTip.height
            val horizontalRoundness = 1f - randomUnit(dabSequence, particle * 13 + 7, definition.renderSeed) *
                definition.horizontalRoundnessJitter
            val verticalRoundness = 1f - randomUnit(dabSequence, particle * 13 + 8, definition.renderSeed) *
                definition.verticalRoundnessJitter
            val thickness = app.inkloom.engine.v5.material.dabThickness(definition.roundness, size) * sample.thicknessScale
            val radiusX = ((if (aspect >= 1f) size * .5f else size * aspect * .5f) * horizontalRoundness *
                (if (definition.thicknessVertical) 1f else thickness)).coerceAtLeast(.05f)
            val radiusY = (if (aspect <= 1f) size * .5f else size / aspect * .5f)
                .times(verticalRoundness * (if (definition.thicknessVertical) thickness else 1f)).coerceAtLeast(.05f)
            // A ribbon runs the tip's vertical axis along the stroke: each band is its share of the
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
            val randomRotation = (randomUnit(dabSequence, if (definition.particlesShareRotation) 2 else particle * 2 + 2,
                definition.renderSeed) * 2f - 1f) * definition.randomRotationRadians
            val strokeRotation = streamState.strokeRotationRadians ?: (
                (randomUnit(context.transactionId, 89, definition.renderSeed) * 2f - 1f) * definition.strokeRotationJitterRadians
                ).also { streamState.strokeRotationRadians = it }
            val angle = definition.rotationRadians + randomRotation + when {
                definition.ribbon -> directionRadians + (Math.PI / 2).toFloat()
                definition.particlesTowardCenter -> scatterAngle + Math.PI.toFloat()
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
                // Brush density is each tip's own alpha and builds up within the stroke;
                // Opacity (with its pressure and taper) is the stroke's ceiling.
                depositedAlpha = if (exhausted) 0f else definition.flow * definition.flowPressure.evaluate(sample.pressure),
                ceiling = definition.opacity * definition.opacityPressure.evaluate(sample.pressure) * sample.opacityScale,
                grainDensity = app.inkloom.brushpresetv5.BrushMaterials.pressedDensity(
                    (definition.grainDensity * sample.channels.textureDensity).coerceIn(0f, 1f), definition.grainLightPressure, sample.pressure),
                tip = tip,
                paperAttenuation = definition.paperGrain?.strengthAt(sample.tiltRadians) ?: 0f,
                sequence = dabSequence,
                colorArgb = if (definition.jittersColor) dabColor(definition, stream.strokeColor, dabSequence * 31 + particle, sample.channels)
                    else definition.colorArgb,
                subColorArgb = definition.subColorArgb,
                antiAlias = definition.antiAlias,
                flipX = flips(definition.flipHorizontal, dabSequence, particle * 17 + 13, definition.renderSeed,
                    returning(definition.tipOrder, dabSequence, definition.tips.size)),
                flipY = flips(definition.flipVertical, dabSequence, particle * 17 + 14, definition.renderSeed,
                    returning(definition.tipOrder, dabSequence, definition.tips.size)),
            )
                .also { streamState.dabSequence++ }
        }

        /** A ribbon's next tip starts where the last one ended; other brushes use their spacing. */
        private fun nextSpacing(sample: StrokeSample, definition: StampBrushDefinition, streamState: StreamState): Float =
            if (definition.ribbon) streamState.ribbonLength * RIBBON_OVERLAP else spacingFor(sample, definition)

        private fun spacingFor(sample: StrokeSample, definition: StampBrushDefinition): Float =
            (definition.spacingReferencePixels * definition.sizePressure.evaluate(sample.pressure) * sample.sizeScale *
                definition.spacingRatio * sample.channels.gap).coerceAtLeast(.25f)

        private fun rasterize(dabs: List<ResolvedDab>, stream: StreamRuntime): PixelRect? {
            if (dabs.isEmpty()) return null
            val definition = stream.definition
            val byTile = linkedMapOf<PixelTileKey, MutableList<ResolvedDab>>()
            val tileDirty = linkedMapOf<PixelTileKey, PixelRect>()
            var allDirty: PixelRect? = null
            var work = 0L
            dabs.forEach { dab ->
                val bounds = dab.bounds(document.logicalWidth, document.logicalHeight)
                // A brush that has used up its tips once lays empty dabs.
                if (bounds.isEmpty || dab.depositedAlpha <= 0f) return@forEach
                if (oneInk) oneInk = dab.plain && dab.ink == (strokeInk ?: dab.ink.also { strokeInk = it })
                work += bounds.width.toLong() * bounds.height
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
            val totals = strokeCoverage?.let { coverage -> byTile.keys.associateWith(coverage::edit) }
            delta.editTiles(tileDirty, together = together(work)) { key, pixels, stride ->
                val tileDabs = byTile.getValue(key)
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val localDirty = tileDirty.getValue(key)
                val total = totals?.get(key)
                val texture = stream.textureOn(key)
                for (dab in tileDabs) {
                    val plain = dab.plain
                    val opaque = dab.colorArgb ushr 24 == 255
                    val overlap = dab.bounds(document.logicalWidth, document.logicalHeight).intersect(
                        PixelRect(
                            tileLeft + localDirty.left,
                            tileTop + localDirty.top,
                            tileLeft + localDirty.right,
                            tileTop + localDirty.bottom,
                        )
                    )
                    if (selection == null && clip == null && definition.paperGrain == null && definition.nativeCoverage &&
                        definition.transferMode == DabTransferMode.UNIFORM_GLAZE && dab.ceiling >= FULL_CEILING &&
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
                            dab.grainDensity, stream.grainCosine, stream.grainSine,
                            stream.grainTile.width, stream.grainTile.height, definition.grainMovement,
                            stream.grainPhaseX, stream.grainPhaseY, dab.colorArgb,
                        )) continue
                    }
                    for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                        // Most of a brush's dab lies on paint the stroke has already laid in full.
                        val index = (y - tileTop) * stride + x - tileLeft
                        if (total == null || total[(y - tileTop) * document.tileSize + x - tileLeft] == StrokeCoverageTiles.FULL) {
                            if (total != null && oneInk) continue
                            if (if (definition.blend == DryBlend.DESTINATION_OUT) pixels[index] ushr 24 == 255
                                else plain && opaque && pixels[index] == dab.colorArgb) continue
                        }
                        var coverage = transferredCoverage(coverageAt(dab, definition, stream, x, y), definition.transferMode)
                        clip?.let { coverage *= it.alphaAt(x, y, dab.centerX, dab.centerY) }
                        if (coverage <= 0f) continue
                        val selected = selection?.let { mask ->
                            val selectionX = ((x + .5f) * mask.logicalWidth / document.logicalWidth)
                                .toInt().coerceIn(0, mask.logicalWidth - 1)
                            val selectionY = ((y + .5f) * mask.logicalHeight / document.logicalHeight)
                                .toInt().coerceIn(0, mask.logicalHeight - 1)
                            mask.alphaAt(selectionX, selectionY) / 255f
                        } ?: 1f
                        if (selected <= 0f) continue
                        if (total != null) {
                            val at = (y - tileTop) * document.tileSize + x - tileLeft
                            val before = StrokeCoverageTiles.value(total[at])
                            val after = if (definition.darkenTips || definition.transferMode.usesMaximumTransfer()) maxOf(before, coverage)
                                else before + (1f - before) * coverage.coerceIn(0f, 1f)
                            total[at] = StrokeCoverageTiles.stored(after)
                            val alpha = strokeTexture(definition, texture, x, y, dab, after) * dab.ceiling * selected
                            pixels[index] = if (definition.blend == DryBlend.DESTINATION_OUT) {
                                val erased = coveragePixel(alpha)
                                if ((erased ushr 24) > (pixels[index] ushr 24)) erased else pixels[index]
                            } else raisedTo(pixels[index], dab.colorAt(x + .5f, y + .5f), alpha, coverage / after)
                            continue
                        }
                        coverage *= selected
                        val cap = strokeTextureCap(definition, texture, x, y, dab) * dab.ceiling
                        val color = dab.colorAt(x + .5f, y + .5f)
                        pixels[index] = when (definition.blend) {
                            DryBlend.SOURCE_OVER -> if (definition.darkenTips || definition.transferMode.usesMaximumTransfer()) {
                                maximumTransfer(pixels[index], color, coverage * cap)
                            } else if (cap < FULL_CEILING) cappedSourceOver(pixels[index], color, coverage, cap)
                            else sourceOver(pixels[index], color, coverage)
                            DryBlend.DESTINATION_OUT -> eraseCoverageOver(pixels[index], coverage * dab.ceiling)
                            DryBlend.SOURCE_ATOP -> sourceOver(pixels[index], color, coverage * dab.ceiling)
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
            var work = 0L
            dabs.forEach { dab ->
                val bounds = dab.bounds(document.logicalWidth, document.logicalHeight)
                if (bounds.isEmpty || dab.depositedAlpha <= 0f) return@forEach
                work += bounds.width.toLong() * bounds.height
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
            byTile.keys.forEach { key -> coverageTiles.getOrPut(key) { ByteArray(document.tileSize * document.tileSize) } }
            TileWorkers.forEach(byTile.entries.toList(), together(work)) { (key, tileDabs) ->
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val localDirty = dirtyByTile.getValue(key)
                val alpha = coverageTiles.getValue(key)
                val texture = stream.textureOn(key)
                tileDabs.forEach dabLoop@ { dab ->
                    val overlap = dab.bounds(document.logicalWidth, document.logicalHeight).intersect(
                        PixelRect(
                            tileLeft + localDirty.left,
                            tileTop + localDirty.top,
                            tileLeft + localDirty.right,
                            tileTop + localDirty.bottom,
                        ),
                    )
                    if (definition.paperGrain == null && definition.nativeCoverage && clip == null) {
                        val tip = dab.nativeTip
                        val grain = stream.nativeGrain
                        if (NativeRasterOps.accumulateStampCoverage(
                            alpha, document.tileSize, tileLeft, tileTop,
                            overlap.left, overlap.top, overlap.right, overlap.bottom,
                            dab.centerX, dab.centerY, dab.radiusX, dab.radiusY,
                            dab.cosine, dab.sine, dab.depositedAlpha * dab.ceiling,
                            tip.coverage, tip.width, tip.height,
                            grain?.coverage, grain?.width ?: 0, grain?.height ?: 0,
                            dab.grainDensity, stream.grainCosine, stream.grainSine,
                            stream.grainTile.width, stream.grainTile.height, definition.grainMovement,
                            stream.grainPhaseX, stream.grainPhaseY,
                        )) return@dabLoop
                    }
                    val darken = definition.darkenTips || definition.transferMode.usesMaximumTransfer()
                    for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                        val index = (y - tileTop) * document.tileSize + x - tileLeft
                        val existing = alpha[index].toInt() and 0xff
                        if (existing == 255) continue
                        val coverage = transferredCoverage(coverageAt(dab, definition, stream, x, y), definition.transferMode) *
                            (clip?.alphaAt(x, y, dab.centerX, dab.centerY) ?: 1f)
                        if (coverage <= 0f) continue
                        // The same three ways the colour path lays a dab: Darken keeps the most,
                        // a per-stroke texture fills toward its ceiling, otherwise build up.
                        val cap = strokeTextureCap(definition, texture, x, y, dab) * dab.ceiling
                        alpha[index] = when {
                            darken -> maxOf(existing, (coverage * cap * 255f + .5f).toInt().coerceIn(0, 255))
                            cap < FULL_CEILING -> {
                                val limit = (cap * 255f).toInt().coerceIn(0, 255)
                                if (existing >= limit) existing
                                else (existing + (limit - existing) * coverage.coerceIn(0f, 1f)).toInt().coerceIn(existing, limit)
                            }
                            else -> {
                                val incoming = (coverage * dab.ceiling * 255f + .5f).toInt().coerceIn(0, 255)
                                (incoming + existing * (255 - incoming) / 255).coerceAtMost(255)
                            }
                        }.toByte()
                    }
                }
            }
            return dirtyByTile
        }

        private fun compositeDualCoverage(dirtyTiles: Map<PixelTileKey, PixelRect>): PixelRect? {
            if (dirtyTiles.isEmpty()) return null
            val composite = requireNotNull(dualComposite)
            var allDirty: PixelRect? = null
            // A brush whose texture lies on the whole stroke is textured here, once its dabs have added up.
            val textured = streams.any { it.definition.texturesWholeStroke }
            delta.editTiles(dirtyTiles, together(dirtyTiles.values.sumOf { it.width.toLong() * it.height })) { key, pixels, stride ->
                val localDirty = dirtyTiles.getValue(key)
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
                val primary = dualCoverage[0][key]
                val secondary = dualCoverage[1][key]
                val textures = streams.map { it.textureOn(key) }
                fun textured(stream: Int, value: Int, x: Int, y: Int): Int = streams[stream].definition.let { own ->
                    if (value == 0 || !own.texturesWholeStroke) value
                    else (strokeTexture(own, textures[stream], x, y, null, value / 255f) * 255f + .5f).toInt()
                }
                if (!textured && selection == null && NativeRasterOps.compositeDualCoverage(
                    pixels, primary, secondary, stride,
                    localDirty.left, localDirty.top, localDirty.right, localDirty.bottom,
                    composite.mode.ordinal, definition.colorArgb, definition.blend == DryBlend.DESTINATION_OUT,
                )) return@editTiles
                for (localY in localDirty.top until localDirty.bottom) {
                    for (localX in localDirty.left until localDirty.right) {
                        val x = tileLeft + localX
                        val y = tileTop + localY
                        val index = localY * stride + localX
                        val alphaIndex = localY * document.tileSize + localX
                        var coverage = combineDualCoverage(
                            textured(0, (primary?.get(alphaIndex)?.toInt() ?: 0) and 0xff, x, y),
                            textured(1, (secondary?.get(alphaIndex)?.toInt() ?: 0) and 0xff, x, y),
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
            dirtyTiles.forEach { (key, localDirty) ->
                val tileLeft = key.column * document.tileSize
                val tileTop = key.row * document.tileSize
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
            val shape = definition.edgePattern?.let { edged(dab, it, definition, x, y) }
                ?: dab.coverageAt(x + .5f, y + .5f)
            var coverage = (if (app.inkloom.document.BrushAntiAlias.keepsTipGreys(definition.antiAlias)) shape
                else app.inkloom.document.BrushAntiAlias.tipCoverage(shape, definition.antiAlias)) * dab.depositedAlpha
            if (coverage <= 0f) return 0f
            definition.paperGrain?.let { paper ->
                coverage *= paper.coverageAt(x + .5f, y + .5f, dab.paperAttenuation)
            }
            if (definition.grain != null && definition.grainPerPlot) {
                val sampled = grainAt(definition, stream, x + .5f, y + .5f, dab.centerX, dab.centerY)
                coverage = if (definition.grainMode == app.inkloom.document.TextureComposite.MULTIPLY)
                    coverage * (1f - dab.grainDensity + sampled * dab.grainDensity)
                else app.inkloom.document.TextureComposite.density(coverage, sampled, dab.grainDensity, definition.grainMode,
                    grainEdgeAt(definition, stream, x, y, dab.centerX, dab.centerY))
            }
            return coverage.coerceIn(0f, 1f)
        }

        /**
         * The dab's coverage at (x, y) with the Shape pattern: the lighter the pattern there, the
         * further in from the dab's outline paint is taken away, so a hard pen's rim tears as well
         * as a soft brush's; the middle lightens a little where the pattern is lightest.
         */
        private fun edged(dab: ResolvedDab, pattern: BrushTipMask, definition: StampBrushDefinition, x: Int, y: Int): Float {
            val tip = dab.coverageAt(x + .5f, y + .5f)
            if (tip <= 0f) return 0f
            val strength = definition.edgePatternStrength
            if (strength <= 0f) return tip
            fun repeat(value: Float): Float = value - kotlin.math.floor(value)
            val wavelength = definition.edgePatternWavelength
            val keep = pattern.coverageAt(repeat((x + .5f) / wavelength), repeat((y + .5f) / wavelength))
            val eaten = strength * (1f - keep)
            // How far out from the centre (x, y) lies, 1 at the dab's outline.
            val dx = x + .5f - dab.centerX
            val dy = y + .5f - dab.centerY
            val along = (dab.cosine * dx + dab.sine * dy) / dab.radiusX.coerceAtLeast(.5f)
            val across = (-dab.sine * dx + dab.cosine * dy) / dab.radiusY.coerceAtLeast(.5f)
            val reach = kotlin.math.sqrt(along * along + across * across)
            // The outer part of the dab, up to half its radius at full strength on the lightest
            // pattern, fades out; the soft rim of a soft tip goes the same way.
            val inner = 1f - eaten * .5f
            val outline = if (reach <= inner) 1f else ((1f - reach) / (1f - inner).coerceAtLeast(1e-3f)).coerceIn(0f, 1f)
            val rim = ((tip - eaten * .5f) / (1f - eaten * .5f)).coerceIn(0f, 1f)
            return minOf(rim, tip * outline) * (1f - eaten * .3f)
        }

        /** The texture at (x, y): in the document with Movement 1, following the dab with Movement 0. */
        private fun grainAt(definition: StampBrushDefinition, stream: StreamRuntime, x: Float, y: Float, centerX: Float, centerY: Float): Float {
            val grain = requireNotNull(definition.grain)
            val movement = definition.grainMovement
            val grainX = x - centerX * (1f - movement)
            val grainY = y - centerY * (1f - movement)
            val rotatedX = stream.grainCosine * grainX + stream.grainSine * grainY
            val rotatedY = -stream.grainSine * grainX + stream.grainCosine * grainY
            fun repeat(value: Float): Float = value - kotlin.math.floor(value)
            return grain.coverageAtLevel(
                repeat(rotatedX / stream.grainTile.width + stream.grainPhaseX),
                repeat(rotatedY / stream.grainTile.height + stream.grainPhaseY), stream.grainTile.level,
            )
        }

        /** Outline's texture edge at (x, y): how fast the texture changes across one of its pixels. */
        private fun grainEdgeAt(definition: StampBrushDefinition, stream: StreamRuntime, x: Int, y: Int, centerX: Float, centerY: Float): Float {
            if (definition.grainMode != app.inkloom.document.TextureComposite.OUTLINE) return 0f
            return app.inkloom.document.TextureComposite.edge(x + .5f, y + .5f, stream.grainTile.edgeStep) { u, v -> grainAt(definition, stream, u, v, centerX, centerY) }
        }

        /**
         * Apply by each plot off: the texture is laid on the stroke once, as the most alpha the
         * stroke may reach at (x, y). The texture then sits in the document, as Movement 1. With a
         * light-pressure amount the cap follows the dab's pressure, so a firmer pass fills in more.
         */
        private fun strokeTextureCap(definition: StampBrushDefinition, texture: TextureOnTile?, x: Int, y: Int, dab: ResolvedDab): Float {
            val density = if (definition.grainLightPressure > 0f) dab.grainDensity else definition.grainDensity
            if (texture == null || definition.texturesWholeStroke || density <= 0f) return 1f
            return app.inkloom.document.TextureComposite.density(1f, texture.value.at(x, y), density, definition.grainMode,
                texture.edge?.at(x, y) ?: 0f).coerceIn(0f, 1f)
        }

        /** The stroke's paint [total] at (x, y) with the texture laid on the stroke as a whole. */
        private fun strokeTexture(definition: StampBrushDefinition, texture: TextureOnTile?, x: Int, y: Int, dab: ResolvedDab?, total: Float): Float {
            val density = if (dab != null && definition.grainLightPressure > 0f) dab.grainDensity else definition.grainDensity
            return app.inkloom.document.TextureComposite.density(total, requireNotNull(texture).value.at(x, y), density,
                definition.grainMode, texture.edge?.at(x, y) ?: 0f).coerceIn(0f, 1f)
        }

        /** The stream's texture on the page tile [key], for the thread that draws the tile; null when no texture lies on the stroke. */
        private fun StreamRuntime.textureOn(key: PixelTileKey): TextureOnTile? =
            pageTexture?.let { TextureOnTile(it.tile(key.column, key.row), pageTextureEdge?.tile(key.column, key.row)) }

        private fun pageTexture(stream: StreamRuntime): PageTextureTiles? =
            if (stream.definition.grain == null || stream.definition.grainPerPlot) null
            else PageTextureTiles(document.tileSize) { x, y -> grainAt(stream.definition, stream, x + .5f, y + .5f, 0f, 0f) }

        private fun pageTextureEdge(stream: StreamRuntime): PageTextureTiles? =
            if (stream.pageTexture == null || stream.definition.grainMode != app.inkloom.document.TextureComposite.OUTLINE) null
            else PageTextureTiles(document.tileSize) { x, y -> grainEdgeAt(stream.definition, stream, x, y, 0f, 0f) }

        /** Whether tiles are worth sharing between threads: not for a thin line, and never with a [clip], which remembers its last dab. */
        private fun together(pixels: Long): Boolean = clip == null && pixels >= MINIMUM_SHARED_PIXELS

        /** [destination] brought up to [alpha] of the source colour's own, its colour moved [share] of the way to the source's. */
        private fun raisedTo(destination: Int, sourceColor: Int, alpha: Float, share: Float): Int {
            val current = destination ushr 24
            val target = maxOf(current, ((sourceColor ushr 24) * alpha + .5f).toInt().coerceIn(0, 255))
            if (target == 0) return destination
            val weight = if (current == 0) 1f else share.coerceIn(0f, 1f)
            fun channel(shift: Int): Int {
                val source = sourceColor ushr shift and 0xff
                if (weight >= 1f) return source
                val old = ((destination ushr shift and 0xff) * 255f / current).coerceAtMost(255f)
                return (old + (source - old) * weight + .5f).toInt().coerceIn(0, 255)
            }
            return sourcePixel((0xff shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0), target / 255f)
        }

        /** Source-over that only fills the stroke toward [cap] of the source's alpha. */
        private fun cappedSourceOver(destination: Int, sourceColor: Int, alpha: Float, cap: Float): Int {
            val limit = (((sourceColor ushr 24) and 0xff) * cap).toInt().coerceIn(0, 255)
            val current = (destination ushr 24) and 0xff
            if (current >= limit) return destination
            val target = (current + (limit - current) * alpha.coerceIn(0f, 1f)).toInt().coerceIn(current, limit)
            if (target == current) return destination
            return sourcePixel(sourceColor and 0x00ffffff or (255 shl 24), target / 255f)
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
        val strokeColor: Int = strokeColor(definition, transactionId)
        val grainPhaseX = definition.grainPhaseX + if (definition.grainOffsetJitter) strokeGrainPhase(transactionId, definition.renderSeed, 101) else 0f
        val grainPhaseY = definition.grainPhaseY + if (definition.grainOffsetJitter) strokeGrainPhase(transactionId, definition.renderSeed, 102) else 0f
        val grainTile = app.inkloom.engine.v5.material.GrainTile(definition.grain, definition.diameterPixels,
            definition.grainScalePercent, definition.grainZoom, definition.grainPixelsPerTexel)
        val nativeGrain = definition.grain?.nativeLevel(grainTile.level)
        val grainCosine = cos(definition.grainRotationRadians)
        val grainSine = sin(definition.grainRotationRadians)
        /** The texture and its edges as they lie on the page, for a texture laid on the stroke as a whole. */
        var pageTexture: PageTextureTiles? = null
        var pageTextureEdge: PageTextureTiles? = null
    }

    private class TextureOnTile(val value: PageTextureTiles.Tile, val edge: PageTextureTiles.Tile?)

    /** What one dab lays where its tip is solid. */
    private data class Ink(val colorArgb: Int, val ceiling: Float, val grainDensity: Float)

    private data class ResolvedDab(
        val centerX: Float,
        val centerY: Float,
        val radiusX: Float,
        val radiusY: Float,
        val angleRadians: Float,
        val depositedAlpha: Float,
        /** The stroke's opacity ceiling at this dab: Opacity with its pressure and taper. */
        val ceiling: Float = 1f,
        val tip: BrushTipMask,
        val paperAttenuation: Float,
        val sequence: Long,
        val colorArgb: Int,
        val flipX: Boolean = false,
        val flipY: Boolean = false,
        /** The sub colour a grey tip's white paints. */
        val subColorArgb: Int = 0,
        /** Texture density for this dab, after Texture density's dynamics. */
        val grainDensity: Float = 0f,
        val antiAlias: Int = app.inkloom.document.BrushAntiAlias.MEDIUM,
    ) {
        val cosine = cos(angleRadians)
        val sine = sin(angleRadians)
        private val tipLevel = tip.levelForOutput(radiusX * 2f, radiusY * 2f, antiAlias)
        val nativeTip = tip.nativeLevel(tipLevel)
        /** Paints one colour, not the tip's own. */
        val plain: Boolean get() = tip.subShare == null && tip.ownColor == null
        val ink: Ink get() = Ink(colorArgb, ceiling, grainDensity)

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
            val localX = (cosine * dx + sine * dy).let { if (flipX) -it else it }
            val localY = (-sine * dx + cosine * dy).let { if (flipY) -it else it }
            return tip.coverageAtPixel(localX, localY, radiusX, radiusY, cosine, sine, tipLevel, antiAlias)
        }

        /** The colour at (x, y): a grey tip mixes toward the sub colour as its grey lightens, a coloured one has its own. */
        fun colorAt(x: Float, y: Float): Int {
            if (tip.subShare == null && tip.ownColor == null) return colorArgb
            val dx = x - centerX
            val dy = y - centerY
            val localX = (cosine * dx + sine * dy).let { if (flipX) -it else it }
            val localY = (-sine * dx + cosine * dy).let { if (flipY) -it else it }
            tip.ownColorAtPixel(localX, localY, radiusX, radiusY, tipLevel)?.let { return it and (colorArgb or 0xffffff) }
            val share = tip.subShareAtPixel(localX, localY, radiusX, radiusY, tipLevel)
            return if (share <= 0f) colorArgb else DabColorJitter.mix(colorArgb, subColorArgb, share)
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

        /** The brush colour moved by up to the definition's per-dab jitter, the same for the same [key]. */
        fun jitteredColor(definition: StampBrushDefinition, key: Long): Int = dabColor(definition, definition.colorArgb, key)

        /** The colour a whole stroke [transactionId] starts from: the brush colour moved once by the per-stroke jitter. */
        fun strokeColor(definition: StampBrushDefinition, transactionId: Long): Int =
            DabColorJitter.shift(definition.colorArgb, definition.subColorArgb, definition.strokeColorJitter,
                transactionId, definition.renderSeed, DabColorJitter.STROKE_SALT, definition.colorJitterTarget)

        /** One dab's colour: [strokeColor] moved by the per-dab jitter. */
        fun dabColor(definition: StampBrushDefinition, strokeColor: Int, key: Long,
                     channels: app.inkloom.engine.v5.stroke.ChannelScales = app.inkloom.engine.v5.stroke.ChannelScales.NONE): Int {
            val authored = definition.dabColorJitter
            // Color jitter's dynamics scale each part of the jitter.
            val amounts = if (channels == app.inkloom.engine.v5.stroke.ChannelScales.NONE) authored else ColorJitterAmounts(
                (authored.hueDegrees * channels.hue).coerceIn(0f, 180f), (authored.saturation * channels.saturation).coerceIn(0f, 1f),
                (authored.value * channels.value).coerceIn(0f, 1f), (authored.subColor * channels.subColor).coerceIn(0f, 1f))
            return DabColorJitter.shift(strokeColor, definition.subColorArgb, amounts, key, definition.renderSeed, target = definition.colorJitterTarget)
        }

        /** The tip the [sequence]th dab of stroke [transactionId] uses among [count] tips; -1 once One time only or One random cycle is used up. */
        fun tipIndex(order: app.inkloom.brushpresetv5.TipOrder, sequence: Long, transactionId: Long, seed: Int, count: Int): Int {
            if (order == app.inkloom.brushpresetv5.TipOrder.ONCE || order == app.inkloom.brushpresetv5.TipOrder.RANDOM_CYCLE) {
                if (sequence >= count) return -1
                if (count <= 1) return 0
            }
            if (count <= 1) return 0
            return when (order) {
                app.inkloom.brushpresetv5.TipOrder.DO_NOT_REPEAT -> sequence.coerceAtMost(count - 1L).toInt()
                app.inkloom.brushpresetv5.TipOrder.ONCE -> sequence.toInt()
                app.inkloom.brushpresetv5.TipOrder.RANDOM_CYCLE -> randomCycle(count, transactionId, seed)[sequence.toInt()]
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

        /** Every tip index once, shuffled per stroke. */
        private fun randomCycle(count: Int, transactionId: Long, seed: Int): IntArray {
            val order = IntArray(count) { it }
            for (i in count - 1 downTo 1) {
                val j = (randomUnit(transactionId, 400 + i, seed) * (i + 1)).toInt().coerceAtMost(i)
                val swap = order[i]; order[i] = order[j]; order[j] = swap
            }
            return order
        }

        /** Whether the [sequence]th dab is on Reverse's way back through the tips. */
        fun returning(order: app.inkloom.brushpresetv5.TipOrder, sequence: Long, count: Int): Boolean {
            if (order != app.inkloom.brushpresetv5.TipOrder.PING_PONG || count <= 1) return false
            return sequence % (2L * (count - 1)) >= count
        }

        /** Whether a dab's tip is mirrored on one axis: never, always, at random per dab, or on Reverse's way back. */
        private fun flips(mode: app.inkloom.brushpresetv5.TipFlip, sequence: Long, channel: Int, seed: Int, returning: Boolean): Boolean = when (mode) {
            app.inkloom.brushpresetv5.TipFlip.OFF -> false
            app.inkloom.brushpresetv5.TipFlip.ON -> true
            app.inkloom.brushpresetv5.TipFlip.RANDOM -> randomUnit(sequence, channel, seed) < .5f
            app.inkloom.brushpresetv5.TipFlip.REVERSED -> returning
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
            thicknessScale = start.thicknessScale + (end.thicknessScale - start.thicknessScale) * t,
            channels = start.channels.lerp(end.channels, t),
        )

        private fun sameSample(left: StrokeSample, right: StrokeSample): Boolean =
            left.point == right.point && left.pressure == right.pressure &&
                left.tiltRadians == right.tiltRadians && left.orientationRadians == right.orientationRadians &&
                left.sizeScale == right.sizeScale && left.opacityScale == right.opacityScale &&
                left.thicknessScale == right.thicknessScale && left.channels == right.channels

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

/** Dabs covering fewer pixels than this are quicker on one thread. */
private const val MINIMUM_SHARED_PIXELS = 48_000L

/** At or above this, a stroke has no opacity ceiling below full. */
private const val FULL_CEILING = .999f

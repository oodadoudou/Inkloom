package app.inkloom.engine.v5.raster

import app.inkloom.document.ColorMixMode
import app.inkloom.document.ColorMixing
import app.inkloom.document.MixColor
import app.inkloom.document.PaintBlending
import app.inkloom.document.PaintTool
import app.inkloom.brushpresetv5.DabTransferMode
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaBlend
import app.inkloom.engine.v5.surface.ActiveStrokeDeltaTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.NativeRasterOps
import kotlin.math.ceil
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.pow

data class WetPaintDefinition(
    val diameterPixels: Float,
    val colorArgb: Int,
    val opacity: Float = 1f,
    val hardness: Float = .7f,
    val dilution: Float = .35f,
    val charge: Float = .65f,
    val attack: Float = .7f,
    val pull: Float = .35f,
    val tips: List<BrushTipMask> = emptyList(),
    val grain: BrushTipMask? = null,
    val grainDensity: Float = 0f,
    /** The texture's light-pressure amount (BrushMaterials.pressedDensity); 0 leaves its density as it is. */
    val grainLightPressure: Float = 0f,
    /** Texture mode for [grain] (TextureComposite); the native depositor knows Multiply only. */
    val grainMode: Int = app.inkloom.document.TextureComposite.MULTIPLY,
    /** At least 1 pixel. */
    val atLeastOnePixel: Boolean = false,
    val grainScalePercent: Float = 100f,
    val grainMovement: Float = 0f,
    val grainZoom: Float = 0f,
    /** Page pixels per pixel of the texture image at scale 100%; 0 measures the texture by the brush size (GrainTile). */
    val grainPixelsPerTexel: Float = 0f,
    val grainRotationRadians: Float = 0f,
    val grainPhaseX: Float = 0f,
    val grainPhaseY: Float = 0f,
    val grainOffsetJitter: Boolean = false,
    val spacingRatio: Float = .16f,
    val roundness: Float = 1f,
    val rotationRadians: Float = 0f,
    val followStrokeDirection: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val randomRotationRadians: Float = 0f,
    val renderSeed: Int = 0,
    val particlesPerPlot: Int = 1,
    val particlesPerPlotJitter: Float = 0f,
    val horizontalRoundnessJitter: Float = 0f,
    val verticalRoundnessJitter: Float = 0f,
    val directionRotationFactor: Float = 0f,
    val strokeRotationJitterRadians: Float = 0f,
    val sizePressure: PressureResponse = PressureResponse.CONSTANT,
    val sizeTilt: TiltResponse = TiltResponse.CONSTANT,
    val opacityPressure: PressureResponse = PressureResponse.CONSTANT,
    val flowPressure: PressureResponse = PressureResponse.CONSTANT,
    val blend: DryBlend = DryBlend.SOURCE_OVER,
    val transferMode: DabTransferMode = DabTransferMode.UNIFORM_GLAZE,
    val flow: Float = 1f,
    /** Color mixing; when its mode is set it decides the paint colour instead of [dilution], [charge] and [pull]. */
    val mixSettings: app.inkloom.brushpresetv5.WetMixSettings? = null,
    /** Anti-aliasing (BrushAntiAlias); the native depositors know Middle only. */
    val antiAlias: Int = app.inkloom.document.BrushAntiAlias.MEDIUM,
    /** Direction of thickness: true thins the tip's height, false its width. */
    val thicknessVertical: Boolean = true,
    /** Spraying effect: a particle's size as a share of the brush, how far from the centre particles land, and which way they point. */
    val particleScale: Float = 1f,
    val scatterRadiusPixels: Float = 0f,
    val scatterBias: Float = 0f,
    val particlesTowardCenter: Boolean = false,
    val particlesShareRotation: Boolean = false,
    val particleSizePressure: PressureResponse = PressureResponse.CONSTANT,
    val particleDensityPressure: PressureResponse = PressureResponse.CONSTANT,
) {
    init {
        require(diameterPixels.isFinite() && diameterPixels in .1f..app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        require(opacity.isFinite() && opacity in 0f..1f)
        require(flow.isFinite() && flow in 0f..1f)
        require(hardness.isFinite() && hardness in 0f..1f)
        require(dilution.isFinite() && dilution in 0f..1f)
        require(charge.isFinite() && charge in 0f..1f)
        require(attack.isFinite() && attack in 0f..1f)
        require(pull.isFinite() && pull in 0f..1f)
        require(spacingRatio.isFinite() && spacingRatio in .005f..4f)
        require(grainDensity.isFinite() && grainDensity in 0f..1f)
        require(grainLightPressure.isFinite() && grainLightPressure in 0f..1f)
        require(grainScalePercent.isFinite() && grainScalePercent in 1f..4000f)
        require(grainMovement.isFinite() && grainMovement in 0f..1f)
        require(grainZoom.isFinite() && grainZoom in 0f..1f)
        require(grainRotationRadians.isFinite())
        require(roundness.isFinite() && roundness in .01f..1f)
        require(rotationRadians.isFinite())
        require(randomRotationRadians.isFinite() && randomRotationRadians >= 0f)
        require(particlesPerPlot in 1..32)
        require(particleScale.isFinite() && particleScale > 0f)
        require(scatterRadiusPixels.isFinite() && scatterRadiusPixels >= 0f && scatterBias in -1f..1f)
        require(particlesPerPlotJitter.isFinite() && particlesPerPlotJitter in 0f..1f)
        require(horizontalRoundnessJitter.isFinite() && horizontalRoundnessJitter in 0f..1f)
        require(verticalRoundnessJitter.isFinite() && verticalRoundnessJitter in 0f..1f)
        require(directionRotationFactor.isFinite() && directionRotationFactor in -1f..1f)
        require(strokeRotationJitterRadians.isFinite() && strokeRotationJitterRadians >= 0f)
    }
}

/**
 * Incremental wet-pigment PaintOp. A gesture owns one reservoir and one private tile delta:
 * destination colour is picked up before each dab, carried along the path, and deposited into the
 * same generations that are presented live and eventually published. There is no pen-up replay.
 */
class WetPaintOp(
    private val document: PixelTileSurface,
    private val definition: WetPaintDefinition,
    private val selection: MaskTileSurfaceSnapshot? = null,
    private val sampleTransforms: List<PaintSampleTransform> = listOf(PaintSampleTransform.Identity),
    /** Anti-overflow: decides each pixel by the dab's centre. */
    private val clip: DabClip? = null,
) : PaintOp {
    private val grainCosine = cos(definition.grainRotationRadians)
    private val edgeRamp = app.inkloom.document.BrushAntiAlias.rampWidth(definition.antiAlias)
    private val grainSine = sin(definition.grainRotationRadians)
    private val grainTile = app.inkloom.engine.v5.material.GrainTile(definition.grain, definition.diameterPixels,
        definition.grainScalePercent, definition.grainZoom, definition.grainPixelsPerTexel)
    init {
        require(sampleTransforms.isNotEmpty())
    }
    override val capabilities = PaintOpCapabilities(
        kind = PaintOpKind.WET,
        destinationSampling = true,
        evolvesAfterInput = false,
        maximumHaloPixels = 2,
    )

    override fun begin(context: PaintOpContext): PaintOpSession {
        require(context.backdropGeneration == document.revision)
        return Session(
            context,
            ActiveStrokeDeltaTileSurface(
                document,
                "V5 wet paint",
                if (definition.blend == DryBlend.SOURCE_ATOP) ActiveStrokeDeltaBlend.SOURCE_ATOP
                else ActiveStrokeDeltaBlend.SOURCE_OVER,
                context.composite,
            ),
        )
    }

    inner class Session constructor(
        private val context: PaintOpContext,
        private val delta: ActiveStrokeDeltaTileSurface,
    ) : PublishablePaintOpSession, AutoCloseable {
        override val presentationKind: PaintPresentationKind =
            if (definition.blend == DryBlend.SOURCE_ATOP) PaintPresentationKind.SOURCE_ATOP_DELTA
            else PaintPresentationKind.SOURCE_DELTA
        private val grainPhaseX = definition.grainPhaseX + if (definition.grainOffsetJitter) strokeGrainPhase(context.transactionId, definition.renderSeed, 101) else 0f
        private val grainPhaseY = definition.grainPhaseY + if (definition.grainOffsetJitter) strokeGrainPhase(context.transactionId, definition.renderSeed, 102) else 0f
        private var state = State.ACTIVE
        private var lastOrdinal = -1L
        private val tracks = sampleTransforms.map { WetTrack() }
        private var dirtyBounds: PixelRect? = null
        private val finePixelColors = HashMap<Long, PremultipliedColor>()

        override fun apply(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = false)

        override fun finish(batch: PaintBatch): PaintResult = applyInternal(batch, finishing = true)

        override fun previewSnapshot(): PixelTileSurfaceSnapshot {
            requireActiveOrFinished()
            return delta.previewSnapshot()
        }

        override fun publish(): PublishedPaintDelta {
            check(state == State.FINISHED)
            state = State.PUBLISHED
            finePixelColors.clear()
            return PublishedPaintDelta(delta.publish(), document.snapshot(), dirtyBounds)
        }

        override fun cancel() {
            requireActiveOrFinished()
            state = State.CANCELED
            finePixelColors.clear()
            delta.rollback()
        }

        override fun close() {
            if (state == State.ACTIVE || state == State.FINISHED) cancel()
        }

        private fun applyInternal(batch: PaintBatch, finishing: Boolean): PaintResult {
            check(state == State.ACTIVE)
            require(batch.transactionId == context.transactionId)
            require(batch.ordinal == lastOrdinal + 1L)
            require(finishing == batch.terminal)
            lastOrdinal = batch.ordinal
            var batchDirty: PixelRect? = null
            sampleTransforms.forEachIndexed { transformIndex, transform ->
                val track = tracks[transformIndex]
                batch.samples.forEach { input ->
                    val sample = transform.apply(input)
                    val previous = track.lastSample
                    if (previous == null) {
                        deposit(sample, track, definition.rotationRadians)?.let {
                            batchDirty = batchDirty?.union(it) ?: it
                        }
                        track.distanceToNextDab = spacing(sample)
                    } else if (!sameSample(previous, sample)) {
                        val dx = sample.point.x - previous.point.x
                        val dy = sample.point.y - previous.point.y
                        val length = hypot(dx, dy)
                        val direction = atan2(dy, dx)
                        var travelled = 0f
                        // Residual phase may be smaller than a full dab spacing; clamping it
                        // makes dense input reports lose distance (or never emit another dab).
                        var remaining = track.distanceToNextDab.coerceAtLeast(0f)
                        while (travelled + remaining <= length) {
                            travelled += remaining
                            val resolved = interpolate(previous, sample, travelled / length)
                            deposit(resolved, track, direction)?.let { batchDirty = batchDirty?.union(it) ?: it }
                            remaining = spacing(resolved)
                        }
                        track.distanceToNextDab = (remaining - (length - travelled)).coerceAtLeast(0f)
                    }
                    track.lastSample = sample
                }
            }
            if (batchDirty != null) dirtyBounds = dirtyBounds?.union(batchDirty!!) ?: batchDirty
            if (finishing) state = State.FINISHED
            return PaintResult(context.transactionId, batch.ordinal, batchDirty != null, batchDirty)
        }

        private fun deposit(sample: StrokeSample, track: WetTrack, directionRadians: Float): PixelRect? {
            val diameter = (definition.diameterPixels * definition.sizePressure.evaluate(sample.pressure) *
                definition.sizeTilt.evaluate(sample.tiltRadians) * sample.sizeScale).let { if (definition.atLeastOnePixel) it.coerceAtLeast(1f) else it }
            if (diameter <= 0f) return null
            val mix = definition.mixSettings?.takeIf { it.mixMode != null }
            // Mixing reads the layer as it was before this stroke, so a stroke never re-mixes its own fresh paint.
            val picked = if (mix?.mixMode == ColorMixMode.PAINT_BLEND) (diameter * .5f).let { radius ->
                    // Paint blend picks up just ahead of the brush; the first dab has no direction yet.
                    val ahead = if (track.lastSample == null) 0f else radius * PaintBlending.PICKUP_AHEAD
                    sampleFootprint(sample.point.x + kotlin.math.cos(directionRadians) * ahead,
                        sample.point.y + kotlin.math.sin(directionRadians) * ahead, radius * PaintBlending.PICKUP_REACH)
                }
                else sampleColour(sample.point.x, sample.point.y, if (mix?.mixMode == ColorMixMode.RUNNING_COLOR)
                    ColorMixing.runningPickupOffset(diameter * .5f, mix.blurAutomatic, mix.blurPixels) else diameter * .5f * .22f,
                    backdrop = mix != null)
            if (mix != null) track.reservoir = mixedPaint(mix, sample, track, picked, diameter)
            else if (!track.reservoirInitialized) {
                if (picked.a > .001f) track.reservoir = picked
                track.reservoirInitialized = true
            } else if (picked.a > .001f) {
                val pickup = definition.pull * (1f - definition.dilution * .5f)
                track.reservoir = track.reservoir.mix(picked, pickup)
            }
            if (mix == null) {
                val fresh = PremultipliedColor.fromStraight(definition.colorArgb)
                val freshRatio = definition.charge * (1f - definition.dilution)
                track.reservoir = track.reservoir.mix(fresh, freshRatio)
            }
            var dirty: PixelRect? = null
            val count = jitteredStampCount(definition.particlesPerPlot, definition.particlesPerPlotJitter,
                randomUnit(track.dabSequence, 71, definition.renderSeed)).let { authored ->
                val density = definition.particleDensityPressure.evaluate(sample.pressure) * sample.channels.particleDensity
                if (density == 1f) authored else kotlin.math.round(authored * density).toInt().coerceIn(1, 32)
            }
            val particleDiameter = diameter * definition.particleScale * definition.particleSizePressure.evaluate(sample.pressure) * sample.channels.particleSize
            repeat(count) { particle ->
                val angle = randomUnit(track.dabSequence, particle * 19 + 201, definition.renderSeed)
                val place = if (definition.scatterRadiusPixels <= 0f) sample else app.inkloom.document.SprayGeometry.offset(definition.scatterRadiusPixels, angle,
                    randomUnit(track.dabSequence, particle * 19 + 202, definition.renderSeed), definition.scatterBias * 100f)
                    .let { sample.copy(point = app.inkloom.engine.v5.coordinates.DocumentPoint(sample.point.x + it.x, sample.point.y + it.y)) }
                val pointing = if (definition.particlesTowardCenter) (angle * 2.0 * Math.PI + Math.PI).toFloat() else null
                rasterizeDeposit(place, track, directionRadians, particleDiameter, particle, pointing)?.let { bounds ->
                    dirty = dirty?.union(bounds) ?: bounds
                }
            }
            track.dabSequence++
            return dirty
        }

        /** Color mixing for one dab: the paint the brush lays down, from what it carries and what lies under it. */
        private fun mixedPaint(mix: app.inkloom.brushpresetv5.WetMixSettings, sample: StrokeSample, track: WetTrack,
                             picked: PremultipliedColor, diameter: Float): PremultipliedColor {
            track.lastDab?.let { track.travelled += hypot(sample.point.x - it.x, sample.point.y - it.y) }
            track.lastDab = sample.point
            val under = picked.straight()
            if (mix.mixMode == ColorMixMode.PAINT_BLEND) {
                val first = !track.reservoirInitialized
                // Half of the moving brush lies on paint it has just laid, so it samples that as well as the layer.
                val own = track.reservoir.straight()
                val carried = if (first) under
                    else PaintBlending.carry(track.carried, PaintBlending.pickup(under, own), mix.persistence, definition.spacingRatio)
                track.underOpacity = if (first) under.a
                    else PaintBlending.carryOpacity(track.underOpacity, under.a, mix.persistence, definition.spacingRatio)
                track.reservoirInitialized = true
                track.carried = carried
                // Below the blur pressure the brush only spreads the colour it carries, and over nothing lays nothing.
                if (PaintBlending.blursOnly(mix.blurPressure, sample.pressure)) {
                    val blur = PaintBlending.blur(carried)
                    return PremultipliedColor(blur.a, blur.r * blur.a, blur.g * blur.a, blur.b * blur.a)
                }
                val blending = PaintBlending.blendingAt(mix.blending, mix.blendingByPressure, sample.pressure)
                val water = PaintBlending.waterAt(mix.water, mix.waterByPressure, sample.pressure)
                val paint = PaintBlending.paint(MixColor.fromArgb(definition.colorArgb).copy(a = 1f), carried, blending,
                    water, track.underOpacity, mix.paintMode, PaintTool.normalize(mix.paintTool))
                // Keep opacity: the stroke builds its opacity up as it goes instead of settling at the water's.
                val opacity = if (!mix.keepOpacity) paint.a else maxOf(paint.a, if (first) paint.a
                    else PaintBlending.builtOpacity(track.builtOpacity, PaintBlending.waterOpacity(water), definition.spacingRatio))
                track.builtOpacity = opacity
                return PremultipliedColor(opacity, paint.r * opacity, paint.g * opacity, paint.b * opacity)
            }
            val canvas = if (mix.mixMode == ColorMixMode.RUNNING_COLOR || !track.reservoirInitialized) under
                else ColorMixing.carry(track.carried, under, ColorMixing.carriedPickup(definition.spacingRatio))
            track.reservoirInitialized = true
            track.carried = canvas
            val canvasWeight = ColorMixing.stretchCanvasWeight(track.travelled, diameter, mix.colorStretch)
            val amount = ColorMixing.stretched(mix.amountOfPaint, ColorMixing.pressureScale(mix.amountPressureMinimum, app.inkloom.document.BrushDynamics.curve(mix.amountPressureCurve, sample.pressure)), canvasWeight)
            val density = ColorMixing.stretched(mix.densityOfPaint, ColorMixing.pressureScale(mix.densityPressureMinimum, app.inkloom.document.BrushDynamics.curve(mix.densityPressureCurve, sample.pressure)), canvasWeight)
            val paint = MixColor.fromArgb(definition.colorArgb).copy(a = 1f)
            val rgb = ColorMixing.mixRgb(canvas, paint, amount, mix.perceptual, mix.brightnessCorrection)
            val alpha = if (mix.mixMode == ColorMixMode.SMEAR) ColorMixing.smearAlpha(canvas.a, amount)
                else ColorMixing.mixAlpha(canvas.a, density)
            return PremultipliedColor(alpha, rgb.r * alpha, rgb.g * alpha, rgb.b * alpha)
        }

        private fun rasterizeDeposit(
            sample: StrokeSample,
            track: WetTrack,
            directionRadians: Float,
            diameter: Float,
            particle: Int,
            pointing: Float?,
        ): PixelRect? {
            val tip = definition.tips.takeIf { it.isNotEmpty() }?.let { tips ->
                tips[deterministicTipIndex(track.dabSequence + particle * 7919, definition.renderSeed, tips.size)]
            }
            val tipAspect = tip?.let { it.width.toFloat() / it.height } ?: 1f
            val horizontal = 1f - randomUnit(track.dabSequence, particle * 13 + 7, definition.renderSeed) * definition.horizontalRoundnessJitter
            val vertical = 1f - randomUnit(track.dabSequence, particle * 13 + 8, definition.renderSeed) * definition.verticalRoundnessJitter
            val thickness = app.inkloom.engine.v5.material.dabThickness(definition.roundness, diameter) * sample.thicknessScale
            val radiusX = ((if (tipAspect >= 1f) diameter * .5f else diameter * tipAspect * .5f) * horizontal *
                (if (definition.thicknessVertical) 1f else thickness)).coerceAtLeast(.05f)
            val radiusY = (if (tipAspect <= 1f) diameter * .5f else diameter / tipAspect * .5f)
                .times(vertical * (if (definition.thicknessVertical) thickness else 1f)).coerceAtLeast(.05f)
            val grainDensity = app.inkloom.brushpresetv5.BrushMaterials.pressedDensity(
                (definition.grainDensity * sample.channels.textureDensity).coerceIn(0f, 1f), definition.grainLightPressure, sample.pressure)
            val randomRotation = (randomUnit(track.dabSequence, if (definition.particlesShareRotation) 0 else particle, definition.renderSeed) * 2f - 1f) *
                definition.randomRotationRadians
            val angle = definition.rotationRadians + randomRotation + when {
                pointing != null -> pointing
                definition.followStylusOrientation -> sample.orientationRadians
                definition.followStrokeDirection -> directionRadians
                else -> directionRadians * definition.directionRotationFactor
            } + track.strokeRotation
            val cosine = cos(angle)
            val sine = sin(angle)
            val extentX = kotlin.math.abs(cosine * radiusX) + kotlin.math.abs(sine * radiusY) + 1f
            val extentY = kotlin.math.abs(sine * radiusX) + kotlin.math.abs(cosine * radiusY) + 1f
            val bounds = PixelRect(
                floor(sample.point.x - extentX).toInt().coerceIn(0, document.logicalWidth),
                floor(sample.point.y - extentY).toInt().coerceIn(0, document.logicalHeight),
                ceil(sample.point.x + extentX).toInt().coerceIn(0, document.logicalWidth),
                ceil(sample.point.y + extentY).toInt().coerceIn(0, document.logicalHeight),
            )
            if (bounds.isEmpty) return null
            val firstColumn = bounds.left / document.tileSize
            val lastColumn = (bounds.right - 1) / document.tileSize
            val firstRow = bounds.top / document.tileSize
            val lastRow = (bounds.bottom - 1) / document.tileSize
            val radius = minOf(radiusX, radiusY)
            val outerRadius = radius + .5f
            val outerRadiusSquared = outerRadius * outerRadius
            val edge = maxOf(1f, radius * (1f - definition.hardness) * .85f)
            val innerRadius = (outerRadius - edge).coerceAtLeast(0f)
            val innerRadiusSquared = innerRadius * innerRadius
            val inverseEdge = 1f / edge
            // The anti-aliasing ramp, as the round pens draw it: inside the edge of a hard round tip
            // at least as wide as the ramp; softer tips keep their own wider ramp.
            val measuredEdge = tip == null && radius * (1f - definition.hardness) * .85f <= edgeRamp && radius >= edgeRamp
            val baseDeposition = definition.opacity * definition.flow * definition.opacityPressure.evaluate(sample.pressure) *
                definition.flowPressure.evaluate(sample.pressure) * definition.attack * (.3f + .7f * definition.charge) *
                sample.opacityScale
            val selectionScaleX = selection?.let { it.logicalWidth.toFloat() / document.logicalWidth } ?: 1f
            val selectionScaleY = selection?.let { it.logicalHeight.toFloat() / document.logicalHeight } ?: 1f
            val tipLevel = tip?.levelForOutput(radiusX * 2f, radiusY * 2f, definition.antiAlias) ?: 0
            val fineTip = radiusX < 1f || radiusY < 1f
            val settles = definition.mixSettings?.mixMode == ColorMixMode.PAINT_BLEND
            // A brush that holds no paint of its own only moves what is there.
            val movesOnly = !settles && definition.mixSettings?.let { it.mixMode != null && it.amountOfPaint <= 0f && it.densityOfPaint <= 0f } == true
            val moved = track.reservoir.straight()
            if (!fineTip) finePixelColors.clear()
            var wrotePixel = false
            for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                val tileLeft = column * document.tileSize
                val tileTop = row * document.tileSize
                val overlap = bounds.intersect(PixelRect(
                    tileLeft,
                    tileTop,
                    minOf(tileLeft + document.tileSize, document.logicalWidth),
                    minOf(tileTop + document.tileSize, document.logicalHeight),
                ))
                if (overlap.isEmpty) continue
                val local = PixelRect(overlap.left - tileLeft, overlap.top - tileTop, overlap.right - tileLeft, overlap.bottom - tileTop)
                delta.editTile(PixelTileKey(column, row), local) { pixels, stride ->
                    if (!settles && !movesOnly && selection == null && clip == null && !fineTip && !measuredEdge &&
                        (definition.antiAlias == app.inkloom.document.BrushAntiAlias.MEDIUM ||
                            tip != null && app.inkloom.document.BrushAntiAlias.readsTipByWholePixels(definition.antiAlias)) &&
                        (definition.grain == null ||
                            definition.grainMode == app.inkloom.document.TextureComposite.MULTIPLY)) {
                        val tipLevelData = tip?.nativeLevel(tipLevel)
                        val grainLevelData = definition.grain?.nativeLevel(grainTile.level)
                        val nativeResult = if (tipLevelData == null && grainLevelData == null) NativeRasterOps.depositRoundWet(
                            destination = pixels,
                            stride = stride,
                            tileLeft = tileLeft,
                            tileTop = tileTop,
                            left = overlap.left,
                            top = overlap.top,
                            right = overlap.right,
                            bottom = overlap.bottom,
                            centerX = sample.point.x,
                            centerY = sample.point.y,
                            outerRadius = outerRadius,
                            innerRadius = innerRadius,
                            inverseEdge = inverseEdge,
                            baseDeposition = baseDeposition,
                            transferMode = definition.transferMode.ordinal,
                            reservoirAlpha = track.reservoir.a,
                            reservoirRed = track.reservoir.r,
                            reservoirGreen = track.reservoir.g,
                            reservoirBlue = track.reservoir.b,
                            opacityLimit = definition.opacity,
                        ) else NativeRasterOps.depositTexturedWet(
                            destination = pixels,
                            stride = stride,
                            tileLeft = tileLeft,
                            tileTop = tileTop,
                            left = overlap.left,
                            top = overlap.top,
                            right = overlap.right,
                            bottom = overlap.bottom,
                            centerX = sample.point.x,
                            centerY = sample.point.y,
                            radiusX = radiusX,
                            radiusY = radiusY,
                            cosine = cosine,
                            sine = sine,
                            outerRadius = outerRadius,
                            innerRadius = innerRadius,
                            inverseEdge = inverseEdge,
                            tip = tipLevelData?.coverage,
                            tipWidth = tipLevelData?.width ?: 0,
                            tipHeight = tipLevelData?.height ?: 0,
                            grain = grainLevelData?.coverage,
                            grainWidth = grainLevelData?.width ?: 0,
                            grainHeight = grainLevelData?.height ?: 0,
                            grainDensity = grainDensity,
                            grainCosine = grainCosine,
                            grainSine = grainSine,
                            grainWavelength = grainTile.width,
                            grainWavelengthY = grainTile.height,
                            grainMovement = definition.grainMovement,
                            grainPhaseX = grainPhaseX,
                            grainPhaseY = grainPhaseY,
                            baseDeposition = baseDeposition,
                            transferMode = definition.transferMode.ordinal,
                            reservoirAlpha = track.reservoir.a,
                            reservoirRed = track.reservoir.r,
                            reservoirGreen = track.reservoir.g,
                            reservoirBlue = track.reservoir.b,
                            opacityLimit = definition.opacity,
                        )
                        if (nativeResult >= 0) {
                            if (nativeResult > 0) wrotePixel = true
                            return@editTile
                        }
                    }
                    for (y in overlap.top until overlap.bottom) for (x in overlap.left until overlap.right) {
                        val dx = x + .5f - sample.point.x
                        val dy = y + .5f - sample.point.y
                        var coverage = if (tip != null) {
                            val localX = cosine * dx + sine * dy
                            val localY = -sine * dx + cosine * dy
                            tip.coverageAtPixel(localX, localY, radiusX, radiusY, cosine, sine, tipLevel, definition.antiAlias)
                        } else {
                            val distanceSquared = dx * dx + dy * dy
                            if (distanceSquared >= outerRadiusSquared) continue
                            // Most pixels in a hard or medium-hard dab are fully covered. Avoiding
                            // a sqrt for the interior preserves the original round-tip fast path.
                            if (measuredEdge) app.inkloom.document.BrushAntiAlias.edgeCoverage(radius - sqrt(distanceSquared), definition.antiAlias)
                            else if (distanceSquared <= innerRadiusSquared) 1f else {
                                (outerRadius - sqrt(distanceSquared)) * inverseEdge
                            }
                        }
                        if (!measuredEdge && definition.antiAlias != app.inkloom.document.BrushAntiAlias.MEDIUM)
                            coverage = if (tip != null) app.inkloom.document.BrushAntiAlias.tipCoverage(coverage, definition.antiAlias)
                                else app.inkloom.document.BrushAntiAlias.shapeCoverage(coverage, definition.antiAlias)
                        if (coverage <= 0f) continue
                        definition.grain?.let { grain ->
                            fun repeat(value: Float): Float = value - floor(value)
                            fun textureAt(px: Float, py: Float): Float {
                                val grainX = px - sample.point.x * (1f - definition.grainMovement)
                                val grainY = py - sample.point.y * (1f - definition.grainMovement)
                                val rotatedX = grainCosine * grainX + grainSine * grainY
                                val rotatedY = -grainSine * grainX + grainCosine * grainY
                                return grain.coverageAtLevel(
                                    repeat(rotatedX / grainTile.width + grainPhaseX),
                                    repeat(rotatedY / grainTile.height + grainPhaseY), grainTile.level,
                                )
                            }
                            val sampled = textureAt(x + .5f, y + .5f)
                            coverage = if (definition.grainMode == app.inkloom.document.TextureComposite.MULTIPLY)
                                coverage * (1f - grainDensity + sampled * grainDensity)
                            else app.inkloom.document.TextureComposite.density(coverage, sampled, grainDensity, definition.grainMode,
                                if (definition.grainMode != app.inkloom.document.TextureComposite.OUTLINE) 0f
                                else app.inkloom.document.TextureComposite.edge(x + .5f, y + .5f, grainTile.edgeStep, ::textureAt))
                        }
                        if (coverage <= 0f) continue
                        selection?.let { mask ->
                            val sx = ((x + .5f) * selectionScaleX).toInt().coerceIn(0, mask.logicalWidth - 1)
                            val sy = ((y + .5f) * selectionScaleY).toInt().coerceIn(0, mask.logicalHeight - 1)
                            coverage *= mask.alphaAt(sx, sy) / 255f
                        }
                        clip?.let { coverage *= it.alphaAt(x, y, sample.point.x, sample.point.y) }
                        if (coverage <= 0f) continue
                        val deposition = StampPaintOp.transferredCoverage(
                            baseDeposition * coverage,
                            definition.transferMode,
                        )
                        val index = (y - tileTop) * stride + x - tileLeft
                        val before = pixels[index]
                        val ceiling = if (!movesOnly) definition.opacity
                            else minOf(definition.opacity, ColorMixing.movedCeiling(moved, PremultipliedColor.fromPacked(document.pixelAt(x, y)).straight()))
                        val after = if (settles) {
                            // Paint blend keeps its fine-tip remainders the same way, so a hairline stays whole.
                            val key = y.toLong() * document.logicalWidth + x
                            val previous = (if (fineTip) finePixelColors[key] else null) ?: PremultipliedColor.fromPacked(before)
                            val settled = track.reservoir.towards(previous, deposition).limitAlpha(definition.opacity)
                            if (fineTip) finePixelColors[key] = settled
                            settled.packedVisible()
                        } else if (fineTip) {
                            // Do not round each tiny deposit back to zero before the next dab.
                            val key = y.toLong() * document.logicalWidth + x
                            val previous = finePixelColors[key] ?: PremultipliedColor.fromPacked(before)
                            val accumulated = track.reservoir.over(previous, deposition).limitAlpha(ceiling)
                            finePixelColors[key] = accumulated
                            accumulated.packedVisible()
                        } else track.reservoir.sourceOver(before, deposition, ceiling)
                        if (after != before) {
                            pixels[index] = after
                            wrotePixel = true
                        }
                    }
                }
            }
            return bounds.takeIf { wrotePixel }
        }

        /** The colour under the brush: the centre and four points [reach] pixels out. */
        private fun sampleColour(cx: Float, cy: Float, reach: Float, backdrop: Boolean = false): PremultipliedColor {
            val offset = maxOf(1, reach.toInt())
            val positions = arrayOf(
                cx.toInt() to cy.toInt(),
                (cx.toInt() - offset) to cy.toInt(),
                (cx.toInt() + offset) to cy.toInt(),
                cx.toInt() to (cy.toInt() - offset),
                cx.toInt() to (cy.toInt() + offset),
            )
            var total = PremultipliedColor.ZERO
            var count = 0
            positions.forEach { (x, y) ->
                if (x !in 0 until document.logicalWidth || y !in 0 until document.logicalHeight) return@forEach
                val value = if (backdrop) document.pixelAt(x, y) else delta.compositedPixelAt(x, y)
                if ((value ushr 24) != 0) {
                    total += PremultipliedColor.fromPremultiplied(value)
                    count++
                }
            }
            return if (count == 0) PremultipliedColor.ZERO else total / count.toFloat()
        }

        /** Paint blend: the layer as it was before the stroke, averaged over a disc of [radius] (empty pixels count as empty). */
        private fun sampleFootprint(cx: Float, cy: Float, radius: Float): PremultipliedColor {
            var total = PremultipliedColor.ZERO
            var count = 0
            for (i in 0 until FOOTPRINT_SAMPLES) {
                val r = radius * kotlin.math.sqrt((i + .5f) / FOOTPRINT_SAMPLES)
                val angle = i * GOLDEN_ANGLE
                val x = (cx + r * kotlin.math.cos(angle)).toInt()
                val y = (cy + r * kotlin.math.sin(angle)).toInt()
                if (x !in 0 until document.logicalWidth || y !in 0 until document.logicalHeight) continue
                total += PremultipliedColor.fromPremultiplied(document.pixelAt(x, y))
                count++
            }
            return if (count == 0) PremultipliedColor.ZERO else total / count.toFloat()
        }

        private fun spacing(sample: StrokeSample): Float {
            val diameter = definition.diameterPixels * definition.sizePressure.evaluate(sample.pressure) * sample.sizeScale
            // A fixed quarter-pixel floor can exceed the entire low-pressure tip diameter.
            val minimum = minOf(.25f, (diameter * .25f).coerceAtLeast(.05f))
            return (diameter * definition.spacingRatio * sample.channels.gap).coerceAtLeast(minimum)
        }

        private fun requireActiveOrFinished() = check(state == State.ACTIVE || state == State.FINISHED)

        private inner class WetTrack {
            var lastSample: StrokeSample? = null
            var distanceToNextDab = 0f
            var reservoir = PremultipliedColor.fromStraight(definition.colorArgb)
            var reservoirInitialized = false
            /** Color mixing: the colours the brush has passed over, the distance drawn and the last dab. */
            var carried = MixColor.CLEAR
            /** Paint blend: the layer's opacity as the brush carries it, and the opacity Keep opacity has built. */
            var underOpacity = 0f
            var builtOpacity = 0f
            var travelled = 0f
            var lastDab: app.inkloom.engine.v5.coordinates.DocumentPoint? = null
            var dabSequence = 0L
            val strokeRotation = (randomUnit(context.transactionId, 89, definition.renderSeed) * 2f - 1f) *
                definition.strokeRotationJitterRadians
        }
    }

    private enum class State { ACTIVE, FINISHED, PUBLISHED, CANCELED }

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
}

private data class PremultipliedColor(val a: Float, val r: Float, val g: Float, val b: Float) {
    operator fun plus(other: PremultipliedColor) = PremultipliedColor(a + other.a, r + other.r, g + other.g, b + other.b)
    operator fun div(value: Float) = PremultipliedColor(a / value, r / value, g / value, b / value)

    fun straight(): MixColor = if (a <= 1e-6f) MixColor.CLEAR else MixColor(r / a, g / a, b / a, a)

    fun mix(other: PremultipliedColor, amount: Float): PremultipliedColor {
        val t = amount.coerceIn(0f, 1f)
        return PremultipliedColor(a + (other.a - a) * t, r + (other.r - r) * t, g + (other.g - g) * t, b + (other.b - b) * t)
    }

    fun over(destination: PremultipliedColor, coverage: Float): PremultipliedColor {
        val sourceAlpha = (a * coverage).coerceIn(0f, 1f)
        val inverse = 1f - sourceAlpha
        return PremultipliedColor(sourceAlpha + destination.a * inverse,
            r * coverage + destination.r * inverse, g * coverage + destination.g * inverse,
            b * coverage + destination.b * inverse)
    }

    /**
     * Paint blend's transfer: the pixel moves [coverage] of the way to this colour, alpha too, so
     * overlapping dabs of one stroke settle on the paint rather than building up past it.
     */
    fun towards(destination: PremultipliedColor, coverage: Float): PremultipliedColor = destination.mix(this, coverage)

    fun limitAlpha(maximum: Float): PremultipliedColor =
        if (a <= maximum || a <= 0f) this else {
            val scale = maximum / a
            PremultipliedColor(maximum, r * scale, g * scale, b * scale)
        }

    fun packed(): Int = (a * 255f + .5f).toInt().coerceIn(0, 255).shl(24) or
        (r * 255f + .5f).toInt().coerceIn(0, 255).shl(16) or
        (g * 255f + .5f).toInt().coerceIn(0, 255).shl(8) or
        (b * 255f + .5f).toInt().coerceIn(0, 255)

    /**
     * [packed], but ink that reached a pixel keeps at least one alpha level. A fine tip at low
     * pressure under grain can leave well under half a level per pixel; rounding that to zero
     * cut a hairline into dashes. Colour channels never exceed alpha, so they round to zero here.
     */
    fun packedVisible(): Int {
        val packed = packed()
        return if (a > 0f && packed ushr 24 == 0) 1 shl 24 else packed
    }

    fun sourceOver(destination: Int, coverage: Float, opacityLimit: Float): Int {
        val sourceAlpha = (a * coverage).coerceIn(0f, 1f)
        val inverse = 1f - sourceAlpha
        val da = ((destination ushr 24) and 0xff) / 255f
        val dr = ((destination ushr 16) and 0xff) / 255f
        val dg = ((destination ushr 8) and 0xff) / 255f
        val db = (destination and 0xff) / 255f
        val alpha = sourceAlpha + da * inverse
        // Limit only this gesture's contribution; committed strokes remain the backdrop.
        // Keep full-opacity wet mixing bit-identical and keep flow independent of the ceiling.
        val scale = if (alpha > opacityLimit && alpha > 0f) opacityLimit / alpha else 1f
        return (minOf(alpha, opacityLimit) * 255f + .5f).toInt().coerceIn(0, 255).shl(24) or
            ((r * coverage + dr * inverse) * scale * 255f + .5f).toInt().coerceIn(0, 255).shl(16) or
            ((g * coverage + dg * inverse) * scale * 255f + .5f).toInt().coerceIn(0, 255).shl(8) or
            ((b * coverage + db * inverse) * scale * 255f + .5f).toInt().coerceIn(0, 255)
    }

    companion object {
        val ZERO = PremultipliedColor(0f, 0f, 0f, 0f)
        fun fromPacked(argb: Int) = PremultipliedColor((argb ushr 24) / 255f,
            ((argb ushr 16) and 255) / 255f, ((argb ushr 8) and 255) / 255f, (argb and 255) / 255f)
        fun fromStraight(argb: Int): PremultipliedColor {
            val a = ((argb ushr 24) and 0xff) / 255f
            return PremultipliedColor(
                a,
                ((argb ushr 16) and 0xff) / 255f * a,
                ((argb ushr 8) and 0xff) / 255f * a,
                (argb and 0xff) / 255f * a,
            )
        }

        fun fromPremultiplied(argb: Int) = PremultipliedColor(
            ((argb ushr 24) and 0xff) / 255f,
            ((argb ushr 16) and 0xff) / 255f,
            ((argb ushr 8) and 0xff) / 255f,
            (argb and 0xff) / 255f,
        )
    }
}

private fun sameSample(left: StrokeSample, right: StrokeSample): Boolean =
    left.point == right.point && left.pressure == right.pressure &&
        left.tiltRadians == right.tiltRadians && left.orientationRadians == right.orientationRadians &&
        left.sizeScale == right.sizeScale && left.opacityScale == right.opacityScale &&
        left.thicknessScale == right.thicknessScale && left.channels == right.channels

private fun interpolate(start: StrokeSample, end: StrokeSample, amount: Float): StrokeSample {
    val t = amount.coerceIn(0f, 1f)
    return StrokeSample(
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
}

/** Paint blend picks up over a disc at this many points, spread evenly on a sunflower spiral. */
private const val FOOTPRINT_SAMPLES = 24
private const val GOLDEN_ANGLE = 2.3999632f

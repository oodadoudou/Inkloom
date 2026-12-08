package app.inkloom.engine.v5.tools

import android.graphics.Color
import app.inkloom.brushpresetv5.CompiledBrushProgramV5
import app.inkloom.brushpresetv5.DabTransferMode
import app.inkloom.brushpresetv5.ProceduralTipKind
import app.inkloom.brushpresetv5.RenderBackend
import app.inkloom.brushpresetv5.SpraySettings
import app.inkloom.brushpresetv5.TextureGrainSettings
import app.inkloom.document.GrainBehavior
import app.inkloom.document.GrainOffset
import app.inkloom.document.SprayGeometry
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.material.BrushTipMaskCache
import app.inkloom.engine.v5.material.BrushTipMaskRequest
import app.inkloom.engine.v5.material.GrainMaskRequest
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.material.TiltResponse
import app.inkloom.engine.v5.raster.DryBlend
import app.inkloom.engine.v5.raster.DryInkDefinition
import app.inkloom.engine.v5.raster.DryInkPaintOp
import app.inkloom.engine.v5.raster.PaintOp
import app.inkloom.engine.v5.raster.PaintOpKind
import app.inkloom.engine.v5.raster.PaintSampleTransform
import app.inkloom.engine.v5.raster.StampBrushDefinition
import app.inkloom.engine.v5.raster.StampPaintOp
import app.inkloom.engine.v5.raster.WetPaintDefinition
import app.inkloom.engine.v5.raster.WetPaintOp
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface

/**
 * What a compiled brush paints with, for one contact or one vector line replay. [opacity] is
 * the master opacity shown in the UI. With [widthFromSamples] the brush's own pressure and tilt
 * size responses are off: a vector line's stored width profile, carried as each sample's size
 * scale, sets the dab size instead.
 */
data class BrushPaintRequest(
    val program: CompiledBrushProgramV5,
    val surface: PixelTileSurface,
    val diameterPixels: Float,
    val colorArgb: Int,
    val opacity: Float,
    val subColorArgb: Int,
    val blend: DryBlend = DryBlend.SOURCE_OVER,
    val selection: MaskTileSurfaceSnapshot? = null,
    val sampleTransforms: List<PaintSampleTransform> = listOf(PaintSampleTransform.Identity),
    val widthFromSamples: Boolean = false,
    /** Anti-aliasing for the brush (BrushAntiAlias). */
    val antiAlias: Int = app.inkloom.document.BrushAntiAlias.MEDIUM,
    /** Anti-overflow, decided by each dab's centre. */
    val clip: app.inkloom.engine.v5.raster.DabClip? = null,
) {
    val erase: Boolean get() = blend == DryBlend.DESTINATION_OUT
    val inkColor: Int get() = if (erase) Color.TRANSPARENT else colorArgb
}

/** A brush's paint operation, how far its dabs reach from the centre line, and its backend name. */
class BrushPaint(val paintOp: PaintOp, val maximumRadius: Float, val backend: String)

/**
 * Builds the raster paint operation for a compiled V5 brush: stamps, airbrush, wet paint or the
 * continuous dry ribbon. Live strokes and vector line replays share this one translation, so a
 * vector line keeps the look of the brush it was drawn with.
 */
class BrushProgramPaintOps(private val masks: BrushTipMaskCache) {
    private val stamps = StampBrushPaintOps(this)

    /** The paint operation; null when a tip or texture cannot be resolved or the brush cannot erase. */
    fun build(request: BrushPaintRequest): BrushPaint? {
        val program = request.program
        if (program.backend in STAMP_BACKENDS || program.dual != null) return stamps.build(request)
        return when (program.backend) {
            RenderBackend.AIRBRUSH -> airbrush(request)
            RenderBackend.WET_PAINT -> wet(request)
            RenderBackend.CONTINUOUS_RIBBON -> dry(request)
            RenderBackend.ASSET_STAMP, RenderBackend.PROCEDURAL_STAMP -> error("Stamp brushes are configured above")
        }
    }

    /** How far, in pixels, the brush paints from the centre line at [diameterPixels]; needs no tip. */
    fun maximumRadius(program: CompiledBrushProgramV5, authoredDiameter: Float, surfaceWidth: Float): Float {
        // Tilt Maximum can make a laid-flat stroke larger than the brush size.
        val diameterPixels = authoredDiameter * if (program.tilt.widthEnabled) program.tilt.sizeMaximum.coerceIn(1f, 10f) else 1f
        if (program.backend in STAMP_BACKENDS || program.dual != null) {
            val stamp = program.stamp
            val dual = program.dual
            val particle = particleDiameter(diameterPixels, stamp?.spray, surfaceWidth)
            val scatter = scatterRadius(diameterPixels, stamp?.spray)
            val dualReach = dual?.let {
                val dualDiameter = (diameterPixels * it.sizeScale).coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
                particleDiameter(dualDiameter, it.spray, surfaceWidth) to scatterRadius(dualDiameter, it.spray)
            }
            val maximumDiameter = dualReach?.first?.coerceAtLeast(particle) ?: particle
            val pathJitter = diameterPixels * (stamp?.lateralPathJitter ?: 0f) + diameterPixels * (stamp?.longitudinalPathJitter ?: 0f)
            val maximumScatter = (dualReach?.second?.coerceAtLeast(scatter) ?: scatter) + pathJitter
            return maximumDiameter * .5f + maximumScatter + 2f
        }
        if (program.backend == RenderBackend.AIRBRUSH) {
            val spray = program.stamp?.spray
            return particleDiameter(diameterPixels, spray, surfaceWidth) * .5f + scatterRadius(diameterPixels, spray) + 2f
        }
        return diameterPixels * .5f + 2f
    }

    internal fun particleDiameter(diameterPixels: Float, spray: SpraySettings?, surfaceWidth: Float): Float = spray?.let {
        SprayGeometry.particleDiameter(diameterPixels, it.particleSize, it.particleSizeUnit, it.particleSizeTracksBrush, surfaceWidth)
    } ?: diameterPixels

    internal fun scatterRadius(diameterPixels: Float, spray: SpraySettings?): Float =
        spray?.let { diameterPixels * .5f * it.spread.coerceIn(0f, 4f) } ?: 0f

    internal fun tip(request: BrushTipMaskRequest): BrushTipMask? = masks.resolve(request)

    /** The program's tips: its imported tips, or one procedural tip. Null when an imported tip is missing. */
    internal fun programTips(program: CompiledBrushProgramV5): List<BrushTipMask>? {
        val assets = program.tip.tipTexture?.assetPaths.orEmpty()
        if (assets.isEmpty()) return listOf(
            BrushTipMask.procedural(program.tip.tipTexture?.proceduralKind ?: ProceduralTipKind.ROUND, 96, program.renderSeed,
                program.tip.tipTexture?.toothStrength?.coerceIn(0f, 1f) ?: .8f, program.tip.hardness.coerceIn(0f, 1f)),
        )
        return assets.map { path -> masks.resolve(tipRequest(program, path)) ?: return null }
    }

    internal fun textureGrain(settings: TextureGrainSettings?, seed: Int): Pair<BrushTipMask?, GrainOffset> {
        if (settings == null) return null to GrainOffset(0f, 0f)
        val mask = masks.resolveGrain(
            GrainMaskRequest(settings.assetPath, settings.brightness, settings.contrast, settings.reversed, settings.emphasized),
        ) ?: return null to GrainOffset(0f, 0f)
        return mask to GrainBehavior.offset(seed, settings.offsetJitter)
    }

    private fun airbrush(request: BrushPaintRequest): BrushPaint {
        val program = request.program
        val diameter = request.diameterPixels
        val responses = BrushResponses(program, request.widthFromSamples)
        val stampProgram = program.stamp
        val sprayProgram = stampProgram?.spray
        val particleDiameter = particleDiameter(diameter, sprayProgram, request.surface.logicalWidth.toFloat())
        val stamp = StampBrushDefinition(
            kind = PaintOpKind.AIRBRUSH,
            diameterPixels = particleDiameter.coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS),
            spacingReferencePixels = diameter,
            colorArgb = request.inkColor,
            opacity = request.opacity.coerceIn(0f, 1f),
            flow = gapAdjustedFlow(program),
            spacingRatio = program.spacingPolicy?.value?.coerceIn(.01f, 2f) ?: .12f,
            tips = listOf(BrushTipMask.solidCircle(96, program.tip.hardness.coerceIn(0f, 1f))),
            sizePressure = responses.size,
            sizeTilt = responses.sizeTilt,
            opacityPressure = responses.opacity,
            flowPressure = responses.flow,
            rotationRadians = Math.toRadians((sprayProgram?.particleRotationDegrees ?: 0f).toDouble()).toFloat(),
            followStrokeDirection = sprayProgram?.followStrokeDirection == true,
            followStylusOrientation = sprayProgram?.followStylusOrientation == true,
            particlesTowardCenter = sprayProgram?.particlesTowardCenter == true,
            particlesShareRotation = sprayProgram?.particlesShareDirection == true,
            renderSeed = program.renderSeed,
            particlesPerPlot = sprayProgram?.let { SprayGeometry.particlesPerPlot(it.density) } ?: stampProgram?.particlesPerPlot ?: 1,
            scatterRadiusPixels = scatterRadius(diameter, sprayProgram),
            scatterBias = (sprayProgram?.bias?.div(100f) ?: 0f).coerceIn(-1f, 1f),
            randomRotationRadians = Math.toRadians(
                ((stampProgram?.randomRotationDegrees ?: 0f) + (sprayProgram?.randomRotationDegrees ?: 0f)).toDouble(),
            ).toFloat(),
            repeatStationarySamples = stampProgram?.continuousPlot == true,
            blend = request.blend,
        )
        return BrushPaint(StampPaintOp(request.surface, stamp, request.selection, sampleTransforms = request.sampleTransforms, clip = request.clip),
            maximumRadius(program, diameter, request.surface.logicalWidth.toFloat()), "airbrush")
    }

    private fun wet(request: BrushPaintRequest): BrushPaint? {
        if (request.erase) return null
        val program = request.program
        val authored = program.wetMix ?: return null
        val stampProgram = program.stamp
        val responses = BrushResponses(program, request.widthFromSamples)
        val wetTips = program.tip.tipTexture?.assetPaths.orEmpty().map { path -> masks.resolve(tipRequest(program, path)) ?: return null }.ifEmpty {
            // A first-party wet brush may ask for a procedural tip; round stays the wet engine's own.
            program.tip.tipTexture?.takeIf { it.procedural && it.proceduralKind != ProceduralTipKind.ROUND }?.let { texture ->
                listOf(BrushTipMask.procedural(texture.proceduralKind, 96, program.renderSeed,
                    texture.toothStrength.coerceIn(0f, 1f), program.tip.hardness.coerceIn(0f, 1f)))
            }.orEmpty()
        }
        val (grain, grainOffset) = textureGrain(program.textureGrain, program.renderSeed)
        val wet = WetPaintDefinition(
            diameterPixels = request.diameterPixels,
            colorArgb = request.colorArgb,
            opacity = request.opacity.coerceIn(0f, 1f),
            flow = gapAdjustedFlow(program),
            hardness = program.tip.hardness.coerceIn(0f, 1f),
            dilution = authored.dilution.coerceIn(0f, 1f),
            charge = authored.charge.coerceIn(0f, 1f),
            attack = authored.attack.coerceIn(0f, 1f),
            pull = authored.pull.coerceIn(0f, 1f),
            mixSettings = authored.takeIf { it.mixMode != null },
            antiAlias = request.antiAlias,
            thicknessVertical = program.preset.tip.thicknessVertical,
            tips = wetTips,
            grain = grain,
            grainDensity = program.textureGrain?.density ?: 0f,
            grainScalePercent = program.textureGrain?.scale ?: 100f,
            grainMovement = program.textureGrain?.movement ?: 0f,
            grainZoom = program.textureGrain?.zoom ?: 0f,
            grainRotationRadians = Math.toRadians((program.textureGrain?.rotationDegrees ?: 0f).toDouble()).toFloat(),
            grainPhaseX = grainOffset.x,
            grainPhaseY = grainOffset.y,
            grainOffsetJitter = program.textureGrain?.offsetJitter == true,
            grainMode = program.textureGrain?.mode ?: app.inkloom.document.TextureComposite.MULTIPLY,
            atLeastOnePixel = program.preset.stroke?.atLeastOnePixel == true,
            spacingRatio = program.spacingPolicy?.value?.coerceIn(.005f, 4f) ?: .16f,
            roundness = program.tip.aspect.coerceIn(.01f, 1f),
            rotationRadians = Math.toRadians(program.tip.rotationDegrees.toDouble()).toFloat(),
            followStrokeDirection = stampProgram?.followStrokeDirection == true,
            followStylusOrientation = stampProgram?.followStylusOrientation == true,
            randomRotationRadians = Math.toRadians((stampProgram?.randomRotationDegrees ?: 0f).toDouble()).toFloat(),
            renderSeed = program.renderSeed,
            particlesPerPlot = stampProgram?.particlesPerPlot ?: 1,
            particlesPerPlotJitter = stampProgram?.particlesPerPlotJitter ?: 0f,
            horizontalRoundnessJitter = stampProgram?.horizontalRoundnessJitter ?: 0f,
            verticalRoundnessJitter = stampProgram?.verticalRoundnessJitter ?: 0f,
            directionRotationFactor = stampProgram?.directionRotationFactor ?: 0f,
            strokeRotationJitterRadians = Math.toRadians((stampProgram?.strokeRotationJitterDegrees ?: 0f).toDouble()).toFloat(),
            sizePressure = responses.size,
            sizeTilt = responses.sizeTilt,
            blend = request.blend,
            transferMode = stampProgram?.transferMode ?: DabTransferMode.UNIFORM_GLAZE,
            opacityPressure = responses.opacity,
            flowPressure = responses.flow,
        )
        return BrushPaint(WetPaintOp(request.surface, wet, request.selection, request.sampleTransforms, request.clip),
            maximumRadius(program, request.diameterPixels, request.surface.logicalWidth.toFloat()), "wet")
    }

    private fun dry(request: BrushPaintRequest): BrushPaint {
        val program = request.program
        val responses = BrushResponses(program, request.widthFromSamples)
        val pencilGrain = if (program.identity.family == app.inkloom.brushpresetv5.BrushFamily.PENCIL) {
            (program.grainSampler?.strength ?: program.tip.hardness).coerceIn(0f, 1f) * .4f
        } else 0f
        val dry = DryInkDefinition(
            diameterPixels = request.diameterPixels,
            colorArgb = request.inkColor,
            opacity = (request.opacity * ribbonDensity(program)).coerceIn(0f, 1f),
            minimumPressureScale = if (program.pressure.widthEnabled) program.pressure.widthMinimum.coerceIn(0f, 1f) else 1f,
            opacityPressureMinimum = if (program.pressure.depositionEnabled) program.pressure.depositionMinimum.coerceIn(0f, 1f) else 1f,
            flowPressureMinimum = if (program.pressure.flowEnabled) program.pressure.flowMinimum.coerceIn(0f, 1f) else 1f,
            hardness = program.tip.hardness.coerceIn(0f, 1f),
            antiAlias = request.antiAlias,
            atLeastOnePixel = program.preset.stroke?.atLeastOnePixel == true,
            pencilGrain = pencilGrain,
            grainSeed = program.renderSeed,
            sizePressure = responses.size,
            sizeTilt = responses.sizeTilt,
            opacityPressure = responses.opacity,
            flowPressure = responses.flow,
            blend = request.blend,
        )
        return BrushPaint(DryInkPaintOp(request.surface, dry, request.selection, request.sampleTransforms, request.clip),
            maximumRadius(program, request.diameterPixels, request.surface.logicalWidth.toFloat()), "dry")
    }

    companion object {
        /**
         * Adjust brush density by gap: dabs closer than Normal's spacing lay less each, so the
         * built-up stroke keeps about the density it has at Normal.
         */
        fun gapAdjustedFlow(program: CompiledBrushProgramV5): Float {
            val flow = program.deposition.flow.coerceIn(0f, 1f)
            val spacing = program.spacingPolicy?.value ?: return flow
            val normal = app.inkloom.document.BrushGap.normalSpacing(program.preset.tip.hardness)
            if (program.preset.spacing?.adjustDensityByGap != true || spacing >= normal) return flow
            return (1f - Math.pow((1f - flow).toDouble(), (spacing / normal).toDouble()).toFloat()).coerceIn(0f, flow)
        }

        /** The usual round-pen gap, for a ribbon brush that stores none. */
        private const val ROUND_PEN_GAP = .1f

        /**
         * A continuous ribbon's density: a round tip is laid every gap, each at Brush density, and
         * those tips build up within the stroke, so the middle of the line reaches
         * 1 − (1 − density)^(1 / gap) of the stroke's opacity.
         */
        fun ribbonDensity(program: CompiledBrushProgramV5): Float {
            val flow = program.deposition.flow.coerceIn(0f, 1f)
            if (flow >= 1f) return 1f
            val gap = (program.spacingPolicy?.value ?: ROUND_PEN_GAP).coerceIn(.01f, 2f)
            return (1f - Math.pow((1f - flow).toDouble(), (1f / gap).toDouble()).toFloat()).coerceIn(flow, 1f)
        }

        private val STAMP_BACKENDS = setOf(RenderBackend.ASSET_STAMP, RenderBackend.PROCEDURAL_STAMP)

        /** The one tip request for a program: warm-up, strokes and the hover cursor share a cache entry. */
        fun tipRequest(program: CompiledBrushProgramV5, path: String) = BrushTipMaskRequest(
            path,
            program.tip.hardness.coerceIn(0f, 1f),
            alphaThresholdEnabled = program.tip.tipTexture?.alphaThreshold != null,
            alphaThreshold = program.tip.tipTexture?.alphaThreshold ?: 0f,
            subColorFromWhite = program.preset.tipTexture?.subColorFromWhite == true,
        )
    }
}

/** A program's pressure and tilt responses; size responses are constant when the samples carry the width. */
internal class BrushResponses(program: CompiledBrushProgramV5, widthFromSamples: Boolean) {
    val size: PressureResponse = if (widthFromSamples) PressureResponse.CONSTANT
        else PressureResponse(program.pressure.widthEnabled, program.pressure.widthMinimum, program.pressure.widthCurve.map { it.x to it.y })
    val sizeTilt: TiltResponse = if (widthFromSamples) TiltResponse.CONSTANT
        else TiltResponse(program.tilt.widthEnabled, program.tilt.widthMinimum, program.tilt.widthStart, program.tilt.widthCurve.map { it.x to it.y },
            program.tilt.sizeMaximum)
    val opacity = PressureResponse(program.pressure.depositionEnabled, program.pressure.depositionMinimum,
        program.pressure.depositionCurve.map { it.x to it.y })
    val flow = PressureResponse(program.pressure.flowEnabled, program.pressure.flowMinimum, program.pressure.flowCurve.map { it.x to it.y })
}

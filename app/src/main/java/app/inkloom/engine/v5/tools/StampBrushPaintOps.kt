package app.inkloom.engine.v5.tools

import android.graphics.Color
import app.inkloom.brushpresetv5.DabTransferMode
import app.inkloom.brushpresetv5.DualBrushSettings
import app.inkloom.brushpresetv5.DualCompositeMode
import app.inkloom.brushpresetv5.ProceduralTipKind
import app.inkloom.brushpresetv5.RenderBackend
import app.inkloom.brushpresetv5.TipOrder
import app.inkloom.document.SprayGeometry
import app.inkloom.engine.v5.material.BrushTipMaskRequest
import app.inkloom.engine.v5.material.DocumentPaperGrain
import app.inkloom.engine.v5.raster.ColorJitterAmounts
import app.inkloom.engine.v5.raster.DualBrushCompositeDefinition
import app.inkloom.engine.v5.raster.DualBrushCompositeMode
import app.inkloom.engine.v5.raster.PaintOpKind
import app.inkloom.engine.v5.raster.StampBrushDefinition
import app.inkloom.engine.v5.raster.StampPaintOp
import app.inkloom.engine.v5.raster.perStroke

/** Stamp brushes (imported and procedural tips, decoration, spray) and their dual brush stream. */
internal class StampBrushPaintOps(private val ops: BrushProgramPaintOps) {
    fun build(request: BrushPaintRequest): BrushPaint? {
        val program = request.program
        val diameter = request.diameterPixels
        val surfaceWidth = request.surface.logicalWidth.toFloat()
        val responses = BrushResponses(program, request.widthFromSamples)
        val stampProgram = program.stamp
        val sprayProgram = stampProgram?.spray
        val tips = ops.programTips(program) ?: return null
        val (grain, grainOffset) = ops.textureGrain(program.textureGrain, program.renderSeed)
        val particleDiameter = ops.particleDiameter(diameter, sprayProgram, surfaceWidth)
        val shapePattern = ops.edgePattern(program)
        val stamp = StampBrushDefinition(
            kind = if (request.erase) PaintOpKind.ERASER else when (program.backend) {
                RenderBackend.AIRBRUSH -> PaintOpKind.AIRBRUSH
                RenderBackend.ASSET_STAMP -> PaintOpKind.DECORATION
                RenderBackend.PROCEDURAL_STAMP ->
                    if (program.tip.tipTexture?.proceduralKind == ProceduralTipKind.BRISTLE) PaintOpKind.DRY_BRUSH else PaintOpKind.PENCIL
                // Asset tips always use the stamp executor even when the semantic family
                // is Ink or Wet; DRY_INK is a continuous depositor and is not a stamp kind.
                else -> PaintOpKind.PENCIL
            },
            diameterPixels = particleDiameter.coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS),
            spacingReferencePixels = diameter,
            colorArgb = request.inkColor,
            // The master opacity initialized from the preset; multiplying the preset value again
            // would square the authored opacity and make pigment appear only after repeated dabs.
            opacity = request.opacity.coerceIn(0f, 1f),
            flow = BrushProgramPaintOps.gapAdjustedFlow(program),
            spacingRatio = program.spacingPolicy?.value?.coerceIn(.01f, 2f) ?: .12f,
            tips = tips,
            paperGrain = program.grainSampler?.let { paper ->
                DocumentPaperGrain(paper.scale, paper.density, paper.strength, program.renderSeed,
                    program.tilt.grainEnabled, program.tilt.grainStart, program.tilt.grainMaximum)
            },
            grain = grain,
            grainDensity = program.textureGrain?.density ?: 0f,
            grainLightPressure = app.inkloom.brushpresetv5.BrushMaterials.lightPressure(program.preset),
            grainScalePercent = program.textureGrain?.scale ?: 100f,
            grainMovement = program.textureGrain?.movement ?: 0f,
            grainZoom = program.textureGrain?.zoom ?: 0f,
            grainRotationRadians = Math.toRadians((program.textureGrain?.rotationDegrees ?: 0f).toDouble()).toFloat(),
            grainPhaseX = grainOffset.x,
            grainPhaseY = grainOffset.y,
            grainOffsetJitter = program.textureGrain?.offsetJitter == true,
            grainMode = program.textureGrain?.mode ?: app.inkloom.document.TextureComposite.MULTIPLY,
            grainPerPlot = program.textureGrain?.perPlot != false,
            edgePattern = shapePattern.image,
            edgePatternStrength = shapePattern.strength,
            edgePatternWavelength = shapePattern.wavelength,
            antiAlias = request.antiAlias,
            flipHorizontal = program.preset.tipTexture?.flipHorizontal ?: app.inkloom.brushpresetv5.TipFlip.OFF,
            flipVertical = program.preset.tipTexture?.flipVertical ?: app.inkloom.brushpresetv5.TipFlip.OFF,
            darkenTips = program.preset.tipTexture?.darken == true,
            sizePressure = responses.size,
            sizeTilt = responses.sizeTilt,
            atLeastOnePixel = program.preset.stroke?.atLeastOnePixel == true,
            particleSizePressure = sprayProgram?.takeIf { it.particleSizePressureEnabled }
                ?.let { app.inkloom.engine.v5.material.PressureResponse(true, it.particleSizePressureMinimum.coerceIn(0f, 1f)) }
                ?: app.inkloom.engine.v5.material.PressureResponse.CONSTANT,
            particleDensityPressure = sprayProgram?.takeIf { it.densityPressureEnabled }
                ?.let { app.inkloom.engine.v5.material.PressureResponse(true, it.densityPressureMinimum.coerceIn(0f, 1f)) }
                ?: app.inkloom.engine.v5.material.PressureResponse.CONSTANT,
            opacityPressure = responses.opacity,
            flowPressure = responses.flow,
            roundness = program.tip.aspect.coerceIn(.01f, 1f),
            rotationRadians = Math.toRadians((program.tip.rotationDegrees + (sprayProgram?.particleRotationDegrees ?: 0f)).toDouble()).toFloat(),
            followStrokeDirection = stampProgram?.followStrokeDirection == true || sprayProgram?.followStrokeDirection == true,
            particlesTowardCenter = sprayProgram?.particlesTowardCenter == true,
            thicknessVertical = program.preset.tip.thicknessVertical,
            particlesShareRotation = sprayProgram?.particlesShareDirection == true,
            followStylusOrientation = stampProgram?.followStylusOrientation == true || sprayProgram?.followStylusOrientation == true,
            renderSeed = program.renderSeed,
            particlesPerPlot = sprayProgram?.let { SprayGeometry.particlesPerPlot(it.density) } ?: stampProgram?.particlesPerPlot ?: 1,
            scatterRadiusPixels = ops.scatterRadius(diameter, sprayProgram),
            scatterBias = (sprayProgram?.bias?.div(100f) ?: 0f).coerceIn(-1f, 1f),
            randomRotationRadians = Math.toRadians(
                ((stampProgram?.randomRotationDegrees ?: 0f) + (sprayProgram?.randomRotationDegrees ?: 0f)).toDouble(),
            ).toFloat(),
            repeatStationarySamples = stampProgram?.continuousPlot == true,
            transferMode = stampProgram?.transferMode ?: DabTransferMode.UNIFORM_GLAZE,
            lateralPathJitterPixels = diameter * (stampProgram?.lateralPathJitter ?: 0f),
            longitudinalPathJitterPixels = diameter * (stampProgram?.longitudinalPathJitter ?: 0f),
            horizontalRoundnessJitter = stampProgram?.horizontalRoundnessJitter ?: 0f,
            verticalRoundnessJitter = stampProgram?.verticalRoundnessJitter ?: 0f,
            directionRotationFactor = stampProgram?.directionRotationFactor ?: 0f,
            strokeRotationJitterRadians = Math.toRadians((stampProgram?.strokeRotationJitterDegrees ?: 0f).toDouble()).toFloat(),
            particlesPerPlotJitter = stampProgram?.particlesPerPlotJitter ?: 0f,
            blend = request.blend,
            tipOrder = stampProgram?.tipOrder ?: TipOrder.RANDOM,
            ribbon = stampProgram?.ribbon == true,
            hueJitterDegrees = stampProgram?.colorJitter?.hueDegrees ?: 0f,
            saturationJitter = stampProgram?.colorJitter?.saturation ?: 0f,
            valueJitter = stampProgram?.colorJitter?.value ?: 0f,
            subColorArgb = request.subColorArgb,
            subColorJitter = stampProgram?.colorJitter?.subColorMix ?: 0f,
            strokeColorJitter = stampProgram?.colorJitter?.perStroke() ?: ColorJitterAmounts.NONE,
            colorJitterTarget = stampProgram?.colorJitter?.target ?: 0,
        )
        val secondary = program.dual?.let { dual -> listOf(dual(request, dual, responses) ?: return null) }.orEmpty()
        val paintOp = StampPaintOp(request.surface, stamp, request.selection, secondary, request.sampleTransforms,
            program.dual?.let { DualBrushCompositeDefinition(compositeMode(it.compositeMode)) }, request.clip)
        return BrushPaint(paintOp, ops.maximumRadius(program, diameter, surfaceWidth), "stamp")
    }

    /** The dual brush stream; null when one of its tips cannot be resolved. */
    private fun dual(request: BrushPaintRequest, dual: DualBrushSettings, responses: BrushResponses): StampBrushDefinition? {
        val program = request.program
        val stampProgram = program.stamp
        val masks = dual.tipAssetPaths.map { path -> ops.tip(BrushTipMaskRequest(path, dual.hardness.coerceIn(0f, 1f))) ?: return null }
        val (grain, grainOffset) = ops.textureGrain(dual.textureGrain, program.renderSeed xor 0x4D2A61C7)
        val dualDiameter = (request.diameterPixels * dual.sizeScale).coerceIn(.1f, app.inkloom.document.BrushSizeLimits.MAX_DAB_PIXELS)
        val dualSpray = dual.spray
        return StampBrushDefinition(
            kind = if (request.erase) PaintOpKind.ERASER else if (dualSpray != null) PaintOpKind.AIRBRUSH else PaintOpKind.DECORATION,
            diameterPixels = ops.particleDiameter(dualDiameter, dualSpray, request.surface.logicalWidth.toFloat()),
            spacingReferencePixels = dualDiameter,
            colorArgb = if (request.erase) Color.TRANSPARENT else request.colorArgb,
            opacity = request.opacity.coerceIn(0f, 1f),
            flow = dual.flow,
            spacingRatio = dual.spacing.value.coerceIn(.01f, 2f),
            tips = masks,
            grain = grain,
            grainDensity = dual.textureGrain?.density ?: 0f,
            grainScalePercent = dual.textureGrain?.scale ?: 100f,
            grainMovement = dual.textureGrain?.movement ?: 0f,
            grainZoom = dual.textureGrain?.zoom ?: 0f,
            grainRotationRadians = Math.toRadians((dual.textureGrain?.rotationDegrees ?: 0f).toDouble()).toFloat(),
            grainPhaseX = grainOffset.x,
            grainPhaseY = grainOffset.y,
            grainOffsetJitter = dual.textureGrain?.offsetJitter == true,
            grainMode = dual.textureGrain?.mode ?: app.inkloom.document.TextureComposite.MULTIPLY,
            grainPerPlot = dual.textureGrain?.perPlot != false,
            sizePressure = responses.size,
            sizeTilt = responses.sizeTilt,
            roundness = dual.aspect,
            rotationRadians = Math.toRadians(dual.rotationDegrees.toDouble()).toFloat(),
            followStrokeDirection = dual.followStrokeDirection || dualSpray?.followStrokeDirection == true,
            followStylusOrientation = dual.followStylusOrientation || dualSpray?.followStylusOrientation == true,
            renderSeed = program.renderSeed xor 0x35A71C9E,
            particlesPerPlot = dualSpray?.let { SprayGeometry.particlesPerPlot(it.density) } ?: 1,
            scatterRadiusPixels = ops.scatterRadius(dualDiameter, dualSpray),
            scatterBias = (dualSpray?.bias?.div(100f) ?: 0f).coerceIn(-1f, 1f),
            randomRotationRadians = Math.toRadians((dual.randomRotationDegrees + (dualSpray?.randomRotationDegrees ?: 0f)).toDouble()).toFloat(),
            repeatStationarySamples = stampProgram?.continuousPlot == true,
            blend = request.blend,
            flipHorizontal = dual.flipHorizontal,
            flipVertical = dual.flipVertical,
            darkenTips = dual.darken,
            tipOrder = dual.tipOrder,
            particlesTowardCenter = dualSpray?.particlesTowardCenter == true,
            particlesShareRotation = dualSpray?.particlesShareDirection == true,
        )
    }

    private fun compositeMode(mode: DualCompositeMode): DualBrushCompositeMode = when (mode) {
        DualCompositeMode.NORMAL -> DualBrushCompositeMode.NORMAL
        DualCompositeMode.MULTIPLY -> DualBrushCompositeMode.MULTIPLY
        DualCompositeMode.ADD_GLOW -> DualBrushCompositeMode.ADD_GLOW
        DualCompositeMode.SUBTRACT -> DualBrushCompositeMode.SUBTRACT
        DualCompositeMode.DARKEN -> DualBrushCompositeMode.DARKEN
        DualCompositeMode.LIGHTEN -> DualBrushCompositeMode.LIGHTEN
        DualCompositeMode.SCREEN -> DualBrushCompositeMode.SCREEN
        DualCompositeMode.OVERLAY -> DualBrushCompositeMode.OVERLAY
        DualCompositeMode.COLOR_DODGE -> DualBrushCompositeMode.COLOR_DODGE
        DualCompositeMode.COLOR_BURN -> DualBrushCompositeMode.COLOR_BURN
        DualCompositeMode.LINEAR_BURN -> DualBrushCompositeMode.LINEAR_BURN
        DualCompositeMode.HARD_MIX -> DualBrushCompositeMode.HARD_MIX
        DualCompositeMode.HEIGHT_LINEAR -> DualBrushCompositeMode.HEIGHT_LINEAR
    }
}

package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint

/**
 * Immutable, stroke-scoped compile of a [BrushPresetV5]. A stroke is drawn from exactly one
 * compiled snapshot; later edits to the (mutable) editor preset never change an active stroke.
 *
 * The compiled program carries the user-facing semantics resolved to renderer-ready values:
 * tip reference, deposition constants, spacing policy, resolved dynamics curves, grain sampler
 * config, stroke shaping, and the resolved execution [backend]. It does not expose renderer
 * implementation objects.
 */
class CompiledBrushProgramV5 private constructor(
    val preset: BrushPresetV5,
    val output: BrushOutput,
    val capabilities: Set<BrushCapability>,
    val backend: RenderBackend,
    val tip: CompiledTip,
    val deposition: CompiledDeposition,
    val spacingPolicy: CompiledSpacing?,
    val pressure: CompiledPressure,
    val tilt: CompiledTilt,
    val grainSampler: CompiledGrainSampler?,
    val textureGrain: TextureGrainSettings?,
    val strokeShaping: CompiledStrokeShaping,
    val motion: CompiledMotion,
    val stamp: StampSettings?,
    val wetMix: WetMixSettings?,
    val dual: DualBrushSettings?,
) {
    /** The preset a stroke was compiled from (identity only; not editable mid-stroke). */
    val identity: PresetIdentity get() = preset.identity

    /** Renderer-recognized brush id (rendering identity, decoupled from the preset id). */
    val renderBrushId: String get() = preset.identity.renderBrushId

    /** Deterministic stochastic seed for this preset's texture/scatter behavior. */
    val renderSeed: Int get() = preset.renderSeed

    data class CompiledTip(
        val size: Float,
        val aspect: Float,
        val rotationDegrees: Float,
        val hardness: Float,
        val tipTexture: CompiledTipTexture?,
    )

    data class CompiledTipTexture(
        val procedural: Boolean,
        val proceduralKind: ProceduralTipKind,
        val assetPath: String?,
        val assetPaths: List<String>,
        val toothStrength: Float,
        val alphaThreshold: Float?,
    )

    data class CompiledDeposition(val opacity: Float, val flow: Float, val buildup: Float)

    data class CompiledSpacing(val mode: SpacingMode, val value: Float)

    data class CompiledPressure(
        val widthEnabled: Boolean,
        val widthMinimum: Float,
        val widthCurve: List<BrushCurvePoint>,
        val depositionEnabled: Boolean,
        val depositionMinimum: Float,
        val depositionCurve: List<BrushCurvePoint>,
        val flowEnabled: Boolean,
        val flowMinimum: Float,
        val flowCurve: List<BrushCurvePoint>,
    )

    data class CompiledTilt(
        val widthEnabled: Boolean,
        val widthMinimum: Float,
        val widthStart: Float,
        val widthCurve: List<BrushCurvePoint>,
        val widthMaximum: Float,
        val sizeMaximum: Float = 1f,
        val grainEnabled: Boolean,
        val grainStart: Float,
        val grainMaximum: Float,
    )

    data class CompiledGrainSampler(
        val scale: Float,
        val density: Float,
        val strength: Float,
        /** V5 paper grain is always document-anchored (distinct from tip texture). */
        val coordinateSpace: GrainCoordinateSpace = GrainCoordinateSpace.DOCUMENT,
    )

    enum class GrainCoordinateSpace { DOCUMENT }

    data class CompiledStrokeShaping(
        val smoothing: Float,
        val taperStartEnabled: Boolean,
        val taperStartLength: Float,
        val taperEndEnabled: Boolean,
        val taperEndLength: Float,
        val postCorrection: Float,
        val taperMode: TaperLengthMode = TaperLengthMode.LENGTH,
        val taperStartMinimum: Float = 0f,
        val taperEndMinimum: Float = 0f,
        val taperOpacity: Float = 0f,
        val postCorrectionSharpAngles: Boolean = false,
        val postCorrectionBezier: Boolean = false,
        val smoothingBySpeed: app.inkloom.brushpresetv5.SpeedStabilizationMode? = null,
    )

    /** One speed or direction response; disabled channels evaluate to 1. */
    data class CompiledResponse(val enabled: Boolean, val minimum: Float, val curve: List<BrushCurvePoint>) {
        companion object { val OFF = CompiledResponse(false, 1f, emptyList()) }
    }

    /** Size and opacity response to pen speed and stroke direction. */
    data class CompiledMotion(
        val speedScale: Float,
        val speedSize: CompiledResponse,
        val speedOpacity: CompiledResponse,
        val directionSize: CompiledResponse,
        val directionOpacity: CompiledResponse,
    ) {
        val isActive: Boolean get() = speedSize.enabled || speedOpacity.enabled || directionSize.enabled || directionOpacity.enabled

        companion object {
            val OFF = CompiledMotion(1f, CompiledResponse.OFF, CompiledResponse.OFF, CompiledResponse.OFF, CompiledResponse.OFF)
        }
    }

    companion object {
        /** Compiles only V5 semantics. There is intentionally no InkStroke/legacy renderer exit. */
        fun compile(preset: BrushPresetV5): CompiledBrushProgramV5 {
            require(preset.schemaVersion == 5) { "Unsupported brush preset schema ${preset.schemaVersion}" }
            require(preset.identity.id.isNotBlank() && preset.identity.renderBrushId.isNotBlank()) {
                "A V5 preset needs stable library and render identities"
            }
            require(preset.tip.size.isFinite() && preset.tip.size > 0f) { "Brush size must be finite and positive" }
            require(preset.tip.aspect.isFinite() && preset.tip.aspect > 0f) { "Tip aspect must be finite and positive" }
            preset.stamp?.let { stamp ->
                require(stamp.randomRotationDegrees.isFinite() && stamp.randomRotationDegrees >= 0f)
                require(stamp.particlesPerPlot in 1..32)
                require(stamp.lateralPathJitter.isFinite() && stamp.lateralPathJitter in 0f..4f)
                require(stamp.longitudinalPathJitter.isFinite() && stamp.longitudinalPathJitter in 0f..4f)
                require(stamp.horizontalRoundnessJitter.isFinite() && stamp.horizontalRoundnessJitter in 0f..1f)
                require(stamp.verticalRoundnessJitter.isFinite() && stamp.verticalRoundnessJitter in 0f..1f)
                require(stamp.directionRotationFactor.isFinite() && stamp.directionRotationFactor in -1f..1f)
                require(stamp.strokeRotationJitterDegrees.isFinite() && stamp.strokeRotationJitterDegrees in 0f..180f)
                require(stamp.particlesPerPlotJitter.isFinite() && stamp.particlesPerPlotJitter in 0f..1f)
                stamp.spray?.let(::requireValidSpray)
            }
            preset.tipTexture?.alphaThreshold?.let { threshold ->
                require(threshold.isFinite() && threshold in 0f..1f)
            }
            preset.paperGrain?.let { paper ->
                require(paper.scale.isFinite() && paper.scale > 0f) { "Paper grain scale must be finite and positive" }
                require(paper.density.isFinite() && paper.density in 0f..1f) { "Paper grain density must be within 0..1" }
                require(paper.strength.isFinite() && paper.strength in 0f..1f) { "Paper grain strength must be within 0..1" }
                require(preset.dynamics.tilt.grainStart.isFinite() && preset.dynamics.tilt.grainStart in 0f..1f) {
                    "Paper grain tilt start must be within 0..1"
                }
                require(preset.dynamics.tilt.grainMaximum.isFinite() && preset.dynamics.tilt.grainMaximum >= 0f) {
                    "Paper grain tilt maximum must be finite and nonnegative"
                }
            }
            preset.textureGrain?.let(::requireValidTextureGrain)
            preset.shape?.let(BrushMaterials::requireValid)
            preset.texture?.let(BrushMaterials::requireValid)
            preset.stroke?.let(::requireValidStroke)
            preset.dynamics.velocity?.let { velocity ->
                require(velocity.scale.isFinite() && velocity.scale in 0f..10f) { "Speed scale must be within 0..10" }
                require(velocity.minimum.isFinite() && velocity.opacityMinimum.isFinite())
            }
            preset.dynamics.direction?.let { direction ->
                require(direction.minimum.isFinite() && direction.opacityMinimum.isFinite())
            }
            preset.dual?.let { dual ->
                require(dual.tipAssetPaths.isNotEmpty() && dual.tipAssetPaths.none(String::isBlank))
                require(dual.sizeScale.isFinite() && dual.sizeScale in .01f..8f)
                require(dual.flow.isFinite() && dual.flow in 0f..1f)
                require(dual.hardness.isFinite() && dual.hardness in 0f..1f)
                require(dual.aspect.isFinite() && dual.aspect in .01f..1f)
                require(dual.randomRotationDegrees.isFinite() && dual.randomRotationDegrees >= 0f)
                require(dual.spacing.value.isFinite() && dual.spacing.value in .005f..4f)
                dual.textureGrain?.let(::requireValidTextureGrain)
                dual.spray?.let(::requireValidSpray)
            }
            val family = preset.identity.family
            val capabilities = BrushCapabilities.of(family)
            val importedTipPaths = preset.tipTexture?.let { texture ->
                texture.assetPaths.ifEmpty { listOfNotNull(texture.assetPath) }
            }.orEmpty().distinct()
            val hasImportedTip = importedTipPaths.isNotEmpty()
            val hasProceduralTip = preset.tipTexture?.procedural == true
            // A pen line has no tip to shape or texture: with either set it is stamped with its round tip.
            val stampsForMaterials = family == BrushFamily.INK && (preset.shape != null || preset.texture != null)
            return CompiledBrushProgramV5(
                preset = preset,
                output = preset.output,
                capabilities = capabilities,
                backend = BrushCapabilities.backend(family, hasImportedTip, hasProceduralTip || stampsForMaterials),
                tip = CompiledTip(
                    size = preset.tip.size,
                    aspect = preset.tip.aspect,
                    rotationDegrees = preset.tip.rotationDegrees,
                    hardness = preset.tip.hardness,
                    tipTexture = preset.tipTexture?.let {
                        CompiledTipTexture(
                            procedural = it.procedural,
                            proceduralKind = it.proceduralKind,
                            assetPath = importedTipPaths.firstOrNull(),
                            assetPaths = importedTipPaths,
                            toothStrength = it.toothStrength,
                            alphaThreshold = it.alphaThreshold,
                        )
                    },
                ),
                deposition = CompiledDeposition(preset.deposition.opacity, preset.deposition.flow, preset.deposition.buildup),
                // Wide, Normal and Narrow gaps set the spacing themselves.
                spacingPolicy = preset.spacing?.let { CompiledSpacing(it.mode, if (it.gap == app.inkloom.document.BrushGap.FIXED) it.value
                    else app.inkloom.document.BrushGap.ratio(it.gap, it.value, preset.tip.hardness)) },
                pressure = CompiledPressure(
                    widthEnabled = preset.dynamics.pressure.widthEnabled,
                    widthMinimum = preset.dynamics.pressure.widthMinimum,
                    widthCurve = preset.dynamics.pressure.widthCurve.toList(),
                    depositionEnabled = preset.dynamics.pressure.depositionEnabled,
                    depositionMinimum = preset.dynamics.pressure.depositionMinimum,
                    depositionCurve = preset.dynamics.pressure.depositionCurve.toList(),
                    flowEnabled = preset.dynamics.pressure.flowEnabled,
                    flowMinimum = preset.dynamics.pressure.flowMinimum,
                    flowCurve = preset.dynamics.pressure.flowCurve.toList(),
                ),
                tilt = CompiledTilt(
                    widthEnabled = preset.dynamics.tilt.widthEnabled,
                    widthMinimum = preset.dynamics.tilt.widthMinimum,
                    widthStart = preset.dynamics.tilt.widthStart,
                    widthCurve = preset.dynamics.tilt.widthCurve.toList(),
                    widthMaximum = preset.dynamics.tilt.widthMaximum,
                    sizeMaximum = preset.dynamics.tilt.sizeMaximum,
                    grainEnabled = preset.dynamics.tilt.grainEnabled,
                    grainStart = preset.dynamics.tilt.grainStart,
                    grainMaximum = preset.dynamics.tilt.grainMaximum,
                ),
                grainSampler = preset.paperGrain?.let {
                    CompiledGrainSampler(it.scale, it.density, it.strength)
                },
                textureGrain = preset.texture?.let(BrushMaterials::textureGrain) ?: preset.textureGrain,
                strokeShaping = CompiledStrokeShaping(
                    smoothing = preset.stroke?.smoothing ?: 0f,
                    taperStartEnabled = preset.stroke?.taperStartEnabled ?: false,
                    taperStartLength = preset.stroke?.taperStartLength ?: .2f,
                    taperEndEnabled = preset.stroke?.taperEndEnabled ?: false,
                    taperEndLength = preset.stroke?.taperEndLength ?: .2f,
                    postCorrection = preset.stroke?.takeIf { it.postCorrectionEnabled }?.postCorrection ?: 0f,
                    postCorrectionBezier = preset.stroke?.postCorrectionBezier ?: false,
                    taperMode = preset.stroke?.taperMode ?: TaperLengthMode.LENGTH,
                    taperStartMinimum = preset.stroke?.taperStartMinimum ?: 0f,
                    taperEndMinimum = preset.stroke?.taperEndMinimum ?: 0f,
                    taperOpacity = preset.stroke?.taperOpacity ?: 0f,
                    postCorrectionSharpAngles = preset.stroke?.postCorrectionSharpAngles ?: false,
                    // Increase stabilization when drawing slowly has no effect at Stabilization 30 or more.
                    smoothingBySpeed = preset.stroke?.takeIf { it.smoothingBySpeed }?.let { stroke ->
                        stroke.smoothingSpeedMode.takeUnless { it == SpeedStabilizationMode.MORE_WHEN_SLOW && stroke.smoothing >= .3f } },
                ),
                motion = compileMotion(preset.dynamics),
                stamp = preset.stamp,
                wetMix = preset.wetMix,
                dual = preset.dual?.takeIf { it.enabled },
            )
        }

        private fun compileMotion(dynamics: DynamicsSettings): CompiledMotion {
            val velocity = dynamics.velocity
            val direction = dynamics.direction
            fun response(enabled: Boolean?, minimum: Float?, curve: List<BrushCurvePoint>?) =
                if (enabled == true) CompiledResponse(true, (minimum ?: 0f).coerceIn(0f, 1f), curve.orEmpty().toList())
                else CompiledResponse.OFF
            return CompiledMotion(
                speedScale = velocity?.scale ?: 1f,
                speedSize = response(velocity?.enabled, velocity?.minimum, velocity?.curve),
                speedOpacity = response(velocity?.opacityEnabled, velocity?.opacityMinimum, velocity?.opacityCurve),
                directionSize = response(direction?.enabled, direction?.minimum, direction?.curve),
                directionOpacity = response(direction?.opacityEnabled, direction?.opacityMinimum, direction?.opacityCurve),
            )
        }

        private fun requireValidStroke(stroke: StrokeSettings) {
            require(stroke.taperStartLength.isFinite() && stroke.taperStartLength >= 0f) { "Taper length must be finite" }
            require(stroke.taperEndLength.isFinite() && stroke.taperEndLength >= 0f) { "Taper length must be finite" }
            require(stroke.taperStartMinimum.isFinite() && stroke.taperStartMinimum in 0f..1f) { "Taper minimum must be within 0..1" }
            require(stroke.taperEndMinimum.isFinite() && stroke.taperEndMinimum in 0f..1f) { "Taper minimum must be within 0..1" }
            require(stroke.taperOpacity.isFinite() && stroke.taperOpacity in 0f..1f) { "Taper opacity must be within 0..1" }
            require(stroke.postCorrection.isFinite() && stroke.postCorrection in 0f..1f) { "Post correction must be within 0..1" }
        }

        private fun requireValidTextureGrain(grain: TextureGrainSettings) {
            require(grain.assetPath.isNotBlank())
            require(grain.density.isFinite() && grain.density in 0f..1f)
            require(grain.scale.isFinite() && grain.scale in 1f..4000f)
            require(grain.movement.isFinite() && grain.movement in 0f..1f)
            require(grain.zoom.isFinite() && grain.zoom in 0f..1f)
            require(grain.rotationDegrees.isFinite())
        }

        private fun requireValidSpray(spray: SpraySettings) {
            require(spray.particleSize.isFinite() && spray.particleSize > 0f)
            require(spray.density.isFinite() && spray.density > 0f)
            require(spray.bias.isFinite() && spray.bias in -100f..100f)
            require(spray.spread.isFinite() && spray.spread >= 0f)
        }
    }
}

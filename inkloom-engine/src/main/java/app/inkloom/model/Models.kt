@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package app.inkloom.model

import app.inkloom.document.BrushCurvePoint
import app.inkloom.document.BrushColorDynamics
import app.inkloom.document.BrushParameterDynamics
import app.inkloom.document.ProcreateColorDynamics
import app.inkloom.document.ProcreateFiltering
import app.inkloom.document.ProcreateRenderingMode
import app.inkloom.document.ProcreateBrushBlend
import app.inkloom.document.ProcreateWetMix
import app.inkloom.document.ProcreateTaper
import app.inkloom.document.BrushSecondaryDynamics
import app.inkloom.document.BrushTaperMode
import app.inkloom.document.TextureComposite
import app.inkloom.document.BrushAntiAlias
import app.inkloom.document.BrushGap
import app.inkloom.document.ColorMixMode
import app.inkloom.document.PigmentMixingMode
import app.inkloom.document.BrightnessCorrection
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
enum class BrushFormat(val label: String) {
    SYSTEM("System"), INKLOOM("Inkloom"), ABR("ABR"), SUT("CSP / SUT"), PROCREATE("Procreate"), IMAGE("Image tip"), UNKNOWN("Unknown")
}

@Serializable
enum class Compatibility(val label: String) {
    COMPLETE("Complete conversion"), HIGH("Highly compatible"), BASIC("Basic conversion"), EXTRACTED("Tip extracted"), FAILED("Unsupported")
}

@Serializable
enum class SemanticFidelity { EXACT, APPROXIMATE, UNSUPPORTED }

/** Terminal production disposition for one parsed source-semantic family. */
@Serializable
enum class SemanticExecutionDisposition {
    SUPPORTED_AND_EXECUTED,
    UNSUPPORTED_WITH_EXPLICIT_REASON,
    PRESERVED_SOURCE_ONLY,
}

@Serializable
data class ImportedBrushGrain(
    val previewPath: String? = null,
    val density: Float = 0f,
    val densityMinimum: Float = 0f,
    val densityDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val scale: Float = 100f,
    val movement: Float = 0f,
    val zoom: Float = 0f,
    val rotationDegrees: Float = 0f,
    val strokeRotation: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val reversed: Boolean = false,
    val emphasized: Boolean = false,
    val offsetJitter: Boolean = false,
    val compositeMode: Int = TextureComposite.MULTIPLY,
    val applyPerPlot: Boolean = true,
    val filteringMode: Int = ProcreateFiltering.NONE,
    /** External source-library references named by a preset but absent from its container. These
     * stay in the existing nested resource descriptor so ImportedBrush remains below the JVM
     * method-parameter limit. */
    val sourceTipReference: String? = null,
    val sourceGrainReference: String? = null,
    val dualSourceTipReference: String? = null,
    val dualSourceGrainReference: String? = null,
)

/** Graphite runtime semantics, separate from the brush-tip texture. */
@Serializable
data class ImportedBrushGraphite(
    val tiltWidth: Float = 0f,
    val tiltWidthStart: Float = 0f,
    val tiltGrain: Float = 0f,
    val tiltGrainStart: Float = 0f,
    val paperGrainEnabled: Boolean = false,
    val paperGrainScale: Float = 100f,
    val paperGrainDensity: Float = .5f,
    /** Independent amplitude of the document-space paper tooth. */
    val paperGrainStrength: Float = 1f,
)

/** A durable, user-auditable source-semantic mapping recorded during V5 import. */
@Serializable
data class BrushSemanticMapping(
    val sourceSemantic: String,
    val targetRuntime: String,
    val fidelity: SemanticFidelity,
    val note: String = "",
    val executionDisposition: SemanticExecutionDisposition =
        SemanticExecutionDisposition.PRESERVED_SOURCE_ONLY,
)

@Serializable
data class ImportedBrush(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val format: BrushFormat,
    val compatibility: Compatibility,
    val sizeBytes: Long,
    val report: List<String>,
    val sourcePath: String? = null,
    val sha256: String? = null,
    val tipPreviewPath: String? = null,
    val tipPreviewPaths: List<String> = emptyList(),
    val dualTipPreviewPaths: List<String> = emptyList(),
    val dualGrain: ImportedBrushGrain = ImportedBrushGrain(),
    val grainPreviewPath: String? = null,
    val grainDensity: Float = 0f,
    /** Absolute Procreate Grain > Depth Minimum, applied after all depth dynamics. */
    val grainDensityMinimum: Float = 0f,
    val grainDensityDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val grainScale: Float = 100f,
    /** Procreate Grain > Movement. 0 drags with the tip; 1 rolls like Texturized grain. */
    val grainMovement: Float = 0f,
    /** Procreate Grain > Zoom. 0 follows brush size; 1 is Cropped at a fixed texture size. */
    val grainZoom: Float = 0f,
    val grainRotationDegrees: Float = 0f,
    /** Procreate Moving Grain rotation: -1 inverse, 0 fixed, +1 follows stroke. */
    val grainStrokeRotation: Float = 0f,
    val grainBrightness: Float = 0f,
    val grainContrast: Float = 0f,
    val grainReversed: Boolean = false,
    val grainEmphasized: Boolean = false,
    val grainOffsetJitter: Boolean = false,
    val grainCompositeMode: Int = TextureComposite.MULTIPLY,
    /** CSP Texture > Apply by each plot. False textures the combined stroke once. */
    val grainApplyPerPlot: Boolean = true,
    val grainFilteringMode: Int = ProcreateFiltering.NONE,
    val procreateRenderingMode: ProcreateRenderingMode = ProcreateRenderingMode.UNIFORM_GLAZE,
    /** Brush blending mode as stored by the source: Procreate `CGBlendMode`, or CSP Variant.CompositeMode for SUT. */
    val procreateBrushBlendMode: Int = ProcreateBrushBlend.NORMAL,
    val procreateBurntEdgeBlendMode: Int = ProcreateBrushBlend.MULTIPLY,
    val procreateLuminanceBlending: Boolean = false,
    val alphaThresholdEnabled: Boolean = false,
    val alphaThreshold: Float = 0f,
    val defaultSize: Float = 8f,
    /** CSP Brush size > Specify by size on screen (`BrushSizeSyncViewScale`). */
    val sizeSyncViewScale: Boolean = false,
    /** Procreate StreamLine > Amount. Independent from CSP stabilization. */
    val streamLine: Float = 0f,
    /** Procreate StreamLine > Pressure. Smooths pressure onset separately from path input. */
    val streamLinePressure: Float = 0f,
    /** Procreate Stabilization > Amount (moving-average path correction). */
    val procreateStabilization: Float = 0f,
    /** Procreate Motion Filtering > Amount. */
    val motionFiltering: Float = 0f,
    /** Procreate Motion Filtering > Expression. */
    val motionFilteringExpression: Float = 0f,
    /** Procreate Apple Pencil > Tilt > Gradation. */
    val tiltGradation: Float = 0f,
    val tiltGradationStart: Float = 0f,
    /** Procreate Apple Pencil > Tilt > Bleed. */
    val tiltBleed: Float = 0f,
    val tiltBleedStart: Float = 0f,
    /** Keeps grain wavelength fixed while tilt increases the brush diameter. */
    val tiltSizeCompression: Boolean = false,
    /** Graphite runtime semantics (tilt->width, tilt->grain, procedural paper
     * grain). Kept as a nested struct so the ImportedBrush constructor stays under the JVM
     * 255-argument method-signature limit. */
    val graphite: ImportedBrushGraphite = ImportedBrushGraphite(),
    /** CSP Correction > Stabilization. */
    val stabilization: Float = 0f,
    val stabilizationBySpeed: Boolean = false,
    val stabilizationBySpeedMode: Int = 1,
    /** CSP Correction > Post correction. Keep the enable bit separate because SUT files retain
     * stale non-zero amounts while the feature is switched off. */
    val postCorrectionEnabled: Boolean = false,
    val postCorrection: Float = 0f,
    val postCorrectionAdjustBySpeed: Boolean = false,
    val postCorrectionAdjustByScale: Boolean = true,
    /** True selects CSP's quadratic-Bezier post-correction profile; false uses its spline profile. */
    val postCorrectionBezier: Boolean = false,
    /** CSP Correction > Sharp angles. */
    val correctionSharpAngles: Boolean = false,
    val spacing: Float = .12f,
    /** Procreate Stroke Path > Fall Off. Zero disables distance-based opacity decay. */
    val strokeFalloff: Float = 0f,
    /** Procreate Stroke Path jitter perpendicular to the path. */
    val strokePathJitter: Float = 0f,
    /** Procreate's independent along-path jitter. */
    val strokePathLongitudinalJitter: Float = 0f,
    val spacingMode: Int = BrushGap.FIXED,
    val flow: Float = 1f,
    val hardness: Float = 1f,
    val antiAliasMode: Int = BrushAntiAlias.MEDIUM,
    val blur: Float = 0f,
    val blurUnit: Int = 0,
    val blurLinkedToSize: Boolean = false,
    val thickness: Float = 1f,
    val thicknessVertical: Boolean = false,
    val shapeRoundnessHorizontalJitter: Float = 0f,
    val shapeRoundnessVerticalJitter: Float = 0f,
    val rotationDegrees: Float = 0f,
    /** Procreate Shape > Touch Properties > Rotation, -1 inverse to +1 follow stroke. */
    val shapeTouchRotation: Float = 0f,
    val shapeOrientToScreen: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val followStrokeDirection: Boolean = false,
    val randomRotationDegrees: Float = 0f,
    val strokeRotationJitterDegrees: Float = 0f,
    val stampCount: Int = 1,
    val stampCountJitter: Float = 0f,
    val continuousPlot: Boolean = false,
    val colorJitterHueDegrees: Float = 0f,
    val colorJitterSaturation: Float = 0f,
    val colorJitterValue: Float = 0f,
    val colorJitterTarget: Int = 0,
    val colorJitterPerTipEnabled: Boolean = true,
    val colorJitterHueDynamics: BrushColorDynamics = BrushColorDynamics(),
    val colorJitterSaturationDynamics: BrushColorDynamics = BrushColorDynamics(),
    val colorJitterValueDynamics: BrushColorDynamics = BrushColorDynamics(),
    val colorJitterSubColorMix: Float = 0f,
    val colorJitterSubColorMixDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val colorJitterPerStrokeEnabled: Boolean = false,
    val colorJitterStrokeHueDegrees: Float = 0f,
    val colorJitterStrokeSaturation: Float = 0f,
    val colorJitterStrokeValue: Float = 0f,
    val colorJitterStrokeSubColorMix: Float = 0f,
    val procreateColorDynamics: ProcreateColorDynamics = ProcreateColorDynamics(),
    val procreateWetMix: ProcreateWetMix = ProcreateWetMix(),
    val procreateTaper: ProcreateTaper = ProcreateTaper(),
    val watercolor: Boolean = false,
    @kotlinx.serialization.json.JsonNames(app.inkloom.document.LegacyKeys.COLOR_MIX_MODE) val colorMixMode: Int = ColorMixMode.BLEND,
    val colorMix: Float = 0f,
    val colorMixPressureEnabled: Boolean = false,
    val colorMixPressureMinimum: Float = 0f,
    val colorMixPressureCurve: List<BrushCurvePoint> = emptyList(),
    val colorMixSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val paintMix: Float = 0f,
    val paintMixPressureEnabled: Boolean = false,
    val paintMixPressureMinimum: Float = 0f,
    val paintMixPressureCurve: List<BrushCurvePoint> = emptyList(),
    val paintMixSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val colorStretch: Float = 0f,
    @kotlinx.serialization.json.JsonNames(app.inkloom.document.LegacyKeys.PIGMENT_MIXING_MODE) val pigmentMixingMode: Int = PigmentMixingMode.STANDARD,
    @kotlinx.serialization.json.JsonNames(app.inkloom.document.LegacyKeys.BRIGHTNESS_CORRECTION) val brightnessCorrection: Int = BrightnessCorrection.NEUTRAL,
    val colorMixBlur: Float = 0f,
    val colorMixBlurUnit: Int = 0,
    val colorMixBlurAutomatic: Boolean = true,
    val colorMixBlurDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val spray: Boolean = false,
    val sprayParticleSize: Float = 100f,
    val sprayParticleSizeUnit: Int = 0,
    val sprayParticleSizeSyncBrushSize: Boolean = true,
    val sprayParticleSizePressureEnabled: Boolean = false,
    val sprayParticleSizePressureMinimum: Float = 0f,
    val sprayParticleSizePressureCurve: List<BrushCurvePoint> = emptyList(),
    val sprayParticleSizeSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val sprayDensity: Float = 1f,
    val sprayDensityPressureEnabled: Boolean = false,
    val sprayDensityPressureMinimum: Float = 0f,
    val sprayDensityPressureCurve: List<BrushCurvePoint> = emptyList(),
    val sprayDensitySecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val sprayBias: Float = 0f,
    val spraySpread: Float = 1f,
    val sprayParticleRotationDegrees: Float = 0f,
    val sprayParticleFollowStylusOrientation: Boolean = false,
    val sprayParticleFollowStrokeDirection: Boolean = false,
    val sprayParticleRandomRotationDegrees: Float = 0f,
    val ribbon: Boolean = false,
    val tipSequenceMode: Int = 0,
    val tipFlipHorizontalMode: Int = 0,
    val tipFlipVerticalMode: Int = 0,
    val blendTipsWithDarken: Boolean = false,
    val dualBrush: Boolean = false,
    val dualSizeScale: Float = 1f,
    val dualSizeDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualSpacing: Float = .12f,
    val dualSpacingMode: Int = BrushGap.FIXED,
    val dualSpacingDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualFlow: Float = 1f,
    val dualFlowDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualHardness: Float = 1f,
    val dualAntiAliasMode: Int = BrushAntiAlias.MEDIUM,
    val dualThickness: Float = 1f,
    val dualShapeRoundnessHorizontalJitter: Float = 0f,
    val dualShapeRoundnessVerticalJitter: Float = 0f,
    val dualThicknessDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualThicknessVertical: Boolean = false,
    val dualRotationDegrees: Float = 0f,
    val dualShapeTouchRotation: Float = 0f,
    val dualShapeOrientToScreen: Boolean = false,
    val dualFollowStylusOrientation: Boolean = false,
    val dualFollowStrokeDirection: Boolean = false,
    val dualRandomRotationDegrees: Float = 0f,
    val dualStrokeRotationJitterDegrees: Float = 0f,
    val dualStampCount: Int = 1,
    val dualStampCountJitter: Float = 0f,
    val dualStrokePathJitter: Float = 0f,
    val dualStrokePathLongitudinalJitter: Float = 0f,
    val dualRibbon: Boolean = false,
    val dualSpray: Boolean = false,
    val dualSprayParticleSize: Float = 100f,
    val dualSprayParticleSizeUnit: Int = 0,
    val dualSprayParticleSizeSyncBrushSize: Boolean = true,
    val dualSprayParticleSizeDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualSprayDensity: Float = 1f,
    val dualSprayDensityDynamics: BrushParameterDynamics = BrushParameterDynamics(),
    val dualSprayBias: Float = 0f,
    val dualSpraySpread: Float = 1f,
    val dualSprayParticleRotationDegrees: Float = 0f,
    val dualSprayParticleFollowStylusOrientation: Boolean = false,
    val dualSprayParticleFollowStrokeDirection: Boolean = false,
    val dualSprayParticleRandomRotationDegrees: Float = 0f,
    val dualTipSequenceMode: Int = 0,
    val dualTipFlipHorizontalMode: Int = 0,
    val dualTipFlipVerticalMode: Int = 0,
    val dualBlendTipsWithDarken: Boolean = false,
    val dualCompositeMode: Int = 0,
    val dualApplyRgb: Boolean = false,
    val taperMode: BrushTaperMode = BrushTaperMode.PERCENTAGE,
    val taperStartEnabled: Boolean = false,
    val taperStartLength: Float = .2f,
    val taperStartLengthUnit: Int = 0,
    val taperStartMinimum: Float = .3f,
    val taperEndEnabled: Boolean = false,
    val taperEndLength: Float = .2f,
    val taperEndLengthUnit: Int = 0,
    val taperEndMinimum: Float = .3f,
    val waterEdgeEnabled: Boolean = false,
    val waterEdgeRadius: Float = 3f,
    val waterEdgeRadiusUnit: Int = 0,
    val waterEdgeOpacity: Float = .2f,
    val waterEdgeDarkness: Float = 0f,
    val waterEdgeBlur: Float = 0f,
    val waterEdgeBlurUnit: Int = 0,
    val favorite: Boolean = false,
    val hidden: Boolean = false,
    val toolBinding: BrushToolBinding = BrushToolBinding(),
    val groupName: String = "",
    val tags: List<String> = emptyList(),
    val lastUsedAt: Long = 0L,
    val sortOrder: Int = 0,
    val defaultOpacity: Float = 1f,
    val sizePressureEnabled: Boolean = true,
    val sizePressureMinimum: Float = .35f,
    val sizePressureCurve: List<BrushCurvePoint> = emptyList(),
    val sizeSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val opacityPressureEnabled: Boolean = false,
    val opacityPressureMinimum: Float = 0f,
    val opacityPressureCurve: List<BrushCurvePoint> = emptyList(),
    val opacitySecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val flowPressureEnabled: Boolean = false,
    val flowPressureMinimum: Float = 0f,
    val flowPressureCurve: List<BrushCurvePoint> = emptyList(),
    val flowSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val spacingPressureEnabled: Boolean = false,
    val spacingPressureMinimum: Float = 0f,
    val spacingPressureCurve: List<BrushCurvePoint> = emptyList(),
    val spacingSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val thicknessPressureEnabled: Boolean = false,
    val thicknessPressureMinimum: Float = 0f,
    val thicknessPressureCurve: List<BrushCurvePoint> = emptyList(),
    val thicknessSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val blurPressureEnabled: Boolean = false,
    val blurPressureMinimum: Float = 0f,
    val blurPressureCurve: List<BrushCurvePoint> = emptyList(),
    val blurSecondaryDynamics: BrushSecondaryDynamics = BrushSecondaryDynamics(),
    val parserVersion: Int = 0,
    val semanticMappings: List<BrushSemanticMapping> = emptyList(),
    /** User/library identity is [id]; renderer routing identity is kept separate for duplicated presets. */
    val renderBrushId: String? = null,
    /** Stable preset-scoped seed used by stochastic brush programs. */
    val renderSeed: Int? = null,
    /** Factory lineage for Reset; null for imported/from-scratch brushes. */
    val derivedFromFactoryId: String? = null,
    /** Canonical Brush Preset Format V5 payload. Production V5 never derives this at contact time. */
    val v5PresetJson: String? = null,
) {
    val dualGrainPreviewPath get() = dualGrain.previewPath
    val dualGrainDensity get() = dualGrain.density
    val dualGrainDensityMinimum get() = dualGrain.densityMinimum
    val dualGrainDensityDynamics get() = dualGrain.densityDynamics
    val dualGrainScale get() = dualGrain.scale
    val dualGrainMovement get() = dualGrain.movement
    val dualGrainZoom get() = dualGrain.zoom
    val dualGrainRotationDegrees get() = dualGrain.rotationDegrees
    val dualGrainStrokeRotation get() = dualGrain.strokeRotation
    val dualGrainBrightness get() = dualGrain.brightness
    val dualGrainContrast get() = dualGrain.contrast
    val dualGrainReversed get() = dualGrain.reversed
    val dualGrainEmphasized get() = dualGrain.emphasized
    val dualGrainOffsetJitter get() = dualGrain.offsetJitter
    val dualGrainCompositeMode get() = dualGrain.compositeMode
    val dualGrainApplyPerPlot get() = dualGrain.applyPerPlot
    val dualGrainFilteringMode get() = dualGrain.filteringMode
    val graphiteTiltWidth get() = graphite.tiltWidth
    val graphiteTiltWidthStart get() = graphite.tiltWidthStart
    val graphiteTiltGrain get() = graphite.tiltGrain
    val graphiteTiltGrainStart get() = graphite.tiltGrainStart
    val proceduralPaperGrainEnabled get() = graphite.paperGrainEnabled
    val proceduralPaperGrainScale get() = graphite.paperGrainScale
    val proceduralPaperGrainDensity get() = graphite.paperGrainDensity
    val proceduralPaperGrainStrength get() = graphite.paperGrainStrength
}

enum class EditorTool { PEN, HIGHLIGHTER, ERASER, EYEDROPPER, SELECT, SHAPE, TEXT, NOTE, LINK, IMAGE, LASER, FILL, GRADIENT, SMUDGE, LIQUIFY, CORRECT_LINE, RULER, FRAME }

/** LINES is the symmetry ruler: any line count, mirrored or turned only (counts live with the guide). */
enum class SymmetryMode { NONE, HORIZONTAL, VERTICAL, QUADRANT, RADIAL_4, RADIAL_6, RADIAL_8, LINES }

@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Versioned, user-facing brush preset schema (schemaVersion = 5).
 *
 * Design rules:
 *  1. A preset describes user-configurable brush semantics only — never renderer internals
 *     (no ribbon vertices, tile surfaces, footprint shaders, engine helper names).
 *  2. Capability-gated sub-structures: each block is non-null only when the engine family makes
 *     it meaningful, so no preset carries a bag of permanently-inactive fields.
 *  3. `tipTexture` and `paperGrain` are distinct concepts.
 *  4. `pressure -> deposition`, `tilt -> width`, `tilt -> grain` are distinct dynamics channels.
 *
 * Immutable by construction; a stroke consumes a compiled snapshot, never a mutable editor copy.
 */
@Serializable
data class BrushPresetV5(
    val schemaVersion: Int = 5,
    val identity: PresetIdentity,
    /**
     * Deterministic seed for the brush's stochastic behavior (tip rotation, scatter, texture
     * variation). Independent of [PresetIdentity.id]: Duplicate / Save As keep this exact seed so
     * identical settings produce identical raster output; only an explicit "randomize texture"
     * operation replaces it.
     */
    val renderSeed: Int,
    /** Paint deposits the foreground colour; erase removes destination alpha with the same tip. */
    val output: BrushOutput = BrushOutput.PAINT,
    val tip: TipSettings,
    val deposition: DepositionSettings,
    /** Present for stamped families that expose spacing. */
    val spacing: SpacingSettings? = null,
    val dynamics: DynamicsSettings,
    /** Present only for families that support document-space paper grain. */
    val paperGrain: PaperGrainSettings? = null,
    /** Imported document/tip texture sampled by stamp programs. */
    val textureGrain: TextureGrainSettings? = null,
    /** Present only for families that support tip texture. */
    val tipTexture: TipTextureSettings? = null,
    /** Present only for families that support taper / smoothing. */
    val stroke: StrokeSettings? = null,
    /** Raster stamp emission semantics; null selects the family's continuous depositor. */
    val stamp: StampSettings? = null,
    /** Pigment pickup/deposition semantics for wet families. */
    val wetMix: WetMixSettings? = null,
    /** Optional second independently-authored stamp stream. */
    val dual: DualBrushSettings? = null,
    /** Watercolor edge; null draws no edge. */
    val watercolorEdge: WatercolorEdgeSettings? = null,
    /** Erase category for erasers; null erases the editing layer only. */
    val erase: EraseSettings? = null,
    /** Anti-overflow for painting brushes; null paints across reference lines. */
    val antiOverflow: AntiOverflowSettings? = null,
    /** Reserved for family-specific knobs that are not part of the common contract. */
    val engineOptions: EngineOptions = EngineOptions(),
    /**
     * Shape: an image that roughens the tip, from none at strength 0 to the full image at 1.
     * Null keeps the tip as it is; absent from presets saved before it, which stay byte for byte.
     */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val shape: BrushMaterialSettings? = null,
    /**
     * Texture: a paper image that lies on the page and takes paint out of the stroke where the paper
     * is low. It takes the place of [textureGrain] while set; null leaves the brush's own texture.
     */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val texture: BrushMaterialSettings? = null,
    /** Set for a brush that smudges or blurs; it lays paint only when [BlendBrushSettings.coloringEnabled]. */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val blend: BlendBrushSettings? = null,
)

/** A smudge or blur brush's own settings. Its density is the preset's opacity. */
@Serializable
data class BlendBrushSettings(
    /** Softens the paint in place instead of dragging it along. */
    val blurs: Boolean = false,
    /** Smudge: the brush also lays down its own colour. */
    val coloringEnabled: Boolean = false,
    val coloring: Float = .2f,
    /** Smudge: below this pen pressure the brush only drags and lays no colour. */
    val smudgeOnlyPressure: Float = .9f,
    /** Blur: how far one pass spreads the paint, as a share of the brush's radius. */
    val blurWidth: Float = MAX_BLUR_WIDTH,
) {
    companion object { const val MAX_BLUR_WIDTH = .5f }
}

/**
 * A shape or texture picked from the brush settings: one of Inkloom's own ([BrushMaterials.BUILT_IN]
 * followed by its id) or an image the user added (its file path), with its strength and scale.
 */
@Serializable
data class BrushMaterialSettings(
    val source: String,
    /** 0 leaves the brush as it is; 1 applies the image in full. */
    val strength: Float = .5f,
    /** The image's size: 1 as drawn, .25 to 4 times. */
    val scale: Float = 1f,
    /**
     * Texture only: pen pressure sets how much paper shows. A light touch shows more paper, up to
     * [pressureAmount] of the way from [strength] to full at the lightest; a firm one keeps [strength].
     */
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val pressureEnabled: Boolean = false,
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val pressureAmount: Float = DEFAULT_PRESSURE_AMOUNT,
) {
    companion object {
        const val DEFAULT_PRESSURE_AMOUNT = .5f
    }

    val builtIn: String? get() = source.takeIf { it.startsWith(BrushMaterials.BUILT_IN) }?.removePrefix(BrushMaterials.BUILT_IN)
    /** The user's image file, for packages and backups; null for a built-in one. */
    val assetPath: String? get() = source.takeUnless { it.startsWith(BrushMaterials.BUILT_IN) }
}

/** What the shape and texture settings mean to the compiler and the brush files. */
object BrushMaterials {
    const val BUILT_IN = "builtin:"
    const val MIN_SCALE = .25f
    const val MAX_SCALE = 4f
    /** A built-in texture's tile, in page pixels at scale 1. */
    const val TEXTURE_TILE_PIXELS = 256f

    fun requireValid(material: BrushMaterialSettings) {
        require(material.source.isNotBlank()) { "A shape or texture needs an image" }
        require(material.strength.isFinite() && material.strength in 0f..1f) { "Shape and texture strength must be within 0..1" }
        require(material.scale.isFinite() && material.scale in MIN_SCALE..MAX_SCALE) { "Shape and texture scale must be within .25..4" }
        require(material.pressureAmount.isFinite() && material.pressureAmount in 0f..1f) { "Texture pressure must be within 0..1" }
    }

    /** How much more paper the lightest touch shows (the engines' light-pressure amount); 0 without pressure. */
    fun lightPressure(preset: BrushPresetV5): Float =
        preset.texture?.takeIf { it.pressureEnabled && it.strength < 1f }?.pressureAmount?.coerceIn(0f, 1f) ?: 0f

    /** [density] at [pressure] with the light-pressure [amount]: firm keeps it, lighter moves it toward full. */
    fun pressedDensity(density: Float, amount: Float, pressure: Float): Float =
        if (amount <= 0f) density else (density + (1f - density) * amount * (1f - pressure.coerceIn(0f, 1f))).coerceIn(0f, 1f)

    /**
     * The texture as the stamp and wet engines take it: on the page, the same size at every brush
     * size, and laid on the stroke once as the most paint each spot may take, so going over a spot
     * again does not fill the paper's low parts.
     */
    fun textureGrain(texture: BrushMaterialSettings): TextureGrainSettings = TextureGrainSettings(
        assetPath = texture.source,
        density = texture.strength.coerceIn(0f, 1f),
        scale = (TEXTURE_TILE_PIXELS * texture.scale.coerceIn(MIN_SCALE, MAX_SCALE)).coerceIn(1f, 4000f),
        movement = 1f,
        zoom = 1f,
        perPlot = false,
    )

    /** The user images a preset's shape and texture use, for packages and backups. */
    fun assetPaths(preset: BrushPresetV5): List<String> = listOfNotNull(preset.shape?.assetPath, preset.texture?.assetPath)

    /** The user images in an encoded preset; none when it has none or cannot be read. */
    fun assetPaths(encoded: String?): List<String> = BrushPresetV5Codec.decodeOrNull(encoded)?.let(::assetPaths).orEmpty()

    /**
     * [encoded] with its shape's and texture's user images moved by [move] (a backup's own names, and
     * back); unchanged, byte for byte, when it has none.
     */
    fun remappedEncoded(encoded: String?, move: (String) -> String?): String? {
        val preset = BrushPresetV5Codec.decodeOrNull(encoded) ?: return encoded
        if (assetPaths(preset).isEmpty()) return encoded
        return BrushPresetV5Codec.encode(remapped(preset) { path -> requireNotNull(move(path)) { "A brush's shape or texture image is missing" } })
    }

    /** [preset] with its shape's and texture's user images moved by [move]. */
    fun remapped(preset: BrushPresetV5, move: (String) -> String): BrushPresetV5 = preset.copy(
        shape = preset.shape?.let { it.assetPath?.let { path -> it.copy(source = move(path)) } ?: it },
        texture = preset.texture?.let { it.assetPath?.let { path -> it.copy(source = move(path)) } ?: it },
    )
}

@Serializable
enum class BrushOutput { PAINT, ERASE }

@Serializable
data class PresetIdentity(
    val id: String,
    val name: String,
    val version: Int = 1,
    val family: BrushFamily,
    /**
     * The brush id the render engine recognizes (e.g. "system-hb-pencil", "system-pen"). Kept
     * separate from [id] so a duplicated / renamed user preset still renders through the same
     * procedural tip and ribbon path it was created from, without identity changes leaking into
     * rendering.
     */
    val renderBrushId: String,
)

@Serializable
data class TipSettings(
    /** Normalized footprint diameter at reference width. */
    val size: Float = 5f,
    /** Aspect (width/height) of the footprint; 1 = round. */
    val aspect: Float = 1f,
    /** Rotation in degrees (fixed stamp rotation; independent of stroke-follow). */
    val rotationDegrees: Float = 0f,
    /** 0 (soft) .. 1 (hard) edge. */
    val hardness: Float = 1f,
    /** Direction of thickness: true thins the tip's height, false its width. */
    val thicknessVertical: Boolean = true,
    /** Specify by size on screen; null keeps the brush record's own setting. */
    val sizeOnScreen: Boolean? = null,
)

@Serializable
data class DepositionSettings(
    val opacity: Float = 1f,
    val flow: Float = 1f,
    /** How much pigment builds up on repeated passes (buildup). */
    val buildup: Float = 0f,
    /** How the finished stroke is composited onto its layer. */
    val blendMode: BrushBlendMode = BrushBlendMode.NORMAL,
)

@Serializable
data class SpacingSettings(
    /** FIXED or RELATIVE (fraction of diameter). */
    val mode: SpacingMode = SpacingMode.RELATIVE,
    /** Fraction of diameter (RELATIVE) or absolute value (FIXED). */
    val value: Float = .12f,
    /** Gap: Fixed, Wide, Normal or Narrow (BrushGap codes); the last three set the spacing themselves. */
    val gap: Int = app.inkloom.document.BrushGap.FIXED,
    /** Adjust brush density by gap: tighter spacing lays thinner dabs, so the stroke keeps its density. */
    val adjustDensityByGap: Boolean = false,
)

@Serializable
enum class SpacingMode { FIXED, RELATIVE }

@Serializable
data class DynamicsSettings(
    val pressure: PressureMappings,
    val tilt: TiltMappings,
    val velocity: VelocityMappings? = null,
    val direction: DirectionMappings? = null,
    /** Random input for size, opacity and density. */
    val random: RandomMappings? = null,
    /** Dynamics on Thickness, Gap (Fixed only), Texture density and Color jitter; null is none. */
    val thickness: InputDynamics? = null,
    val gap: InputDynamics? = null,
    val textureDensity: InputDynamics? = null,
    /** Spray particle size and density: Tilt, Speed and Random (their pressure is in [SpraySettings]). */
    val particleSize: InputDynamics? = null,
    val particleDensity: InputDynamics? = null,
    val hueJitter: InputDynamics? = null,
    val saturationJitter: InputDynamics? = null,
    val valueJitter: InputDynamics? = null,
    val subColorJitter: InputDynamics? = null,
)

/** One value's dynamics: each input on or off, and the value's minimum under it. */
@Serializable
data class InputDynamics(
    val pressureEnabled: Boolean = false,
    val pressureMinimum: Float = 0f,
    val tiltEnabled: Boolean = false,
    val tiltMinimum: Float = 0f,
    val speedEnabled: Boolean = false,
    val speedMinimum: Float = 0f,
    val randomEnabled: Boolean = false,
    val randomMinimum: Float = 0f,
    /** The pen pressure and tilt (upright to flat) graphs, and speed's from slow (0) to fast (1); empty is the increasing line. */
    val pressureCurve: List<BrushCurvePoint> = emptyList(),
    val tiltCurve: List<BrushCurvePoint> = emptyList(),
    val speedCurve: List<BrushCurvePoint> = emptyList(),
) {
    val active: Boolean get() = pressureEnabled || tiltEnabled || speedEnabled || randomEnabled
}

/** Random (a dynamics input): each sample takes a value between the minimum and full. */
@Serializable
data class RandomMappings(
    val sizeEnabled: Boolean = false,
    val sizeMinimum: Float = 0f,
    val opacityEnabled: Boolean = false,
    val opacityMinimum: Float = 0f,
    val flowEnabled: Boolean = false,
    val flowMinimum: Float = 0f,
)

/** Pressure -> width, pressure -> deposition (opacity) and pressure -> flow are distinct channels. */
@Serializable
data class PressureMappings(
    val widthEnabled: Boolean = true,
    val widthMinimum: Float = .35f,
    val widthCurve: List<BrushCurvePoint> = emptyList(),
    val depositionEnabled: Boolean = false,
    val depositionMinimum: Float = 0f,
    val depositionCurve: List<BrushCurvePoint> = emptyList(),
    val flowEnabled: Boolean = false,
    val flowMinimum: Float = 0f,
    val flowCurve: List<BrushCurvePoint> = emptyList(),
)

@Serializable
data class TiltMappings(
    /** Tilt widens the footprint perpendicular to the stroke (width/aspect). */
    val widthEnabled: Boolean = false,
    /** Footprint multiplier while the pen is upright. */
    val widthMinimum: Float = 1f,
    val widthStart: Float = 0f,
    val widthCurve: List<BrushCurvePoint> = emptyList(),
    /** Max extra width multiplier at full tilt (0..3). */
    val widthMaximum: Float = 0f,
    /** Tilt boosts document-space paper grain density. */
    val grainEnabled: Boolean = false,
    val grainStart: Float = 0f,
    /** Max grain-density multiplier at full tilt (0..2). */
    val grainMaximum: Float = 0f,
    /** Tilt (a dynamics input) for opacity and density: the minimum while upright, full when laid flat. */
    val opacityEnabled: Boolean = false,
    val opacityMinimum: Float = 0f,
    val flowEnabled: Boolean = false,
    val flowMinimum: Float = 0f,
    /** Tilt Maximum for size: the size when the tilt curve's output is full (1 keeps full size; G pen 1.5). */
    val sizeMaximum: Float = 1f,
    val opacityCurve: List<BrushCurvePoint> = emptyList(),
    val flowCurve: List<BrushCurvePoint> = emptyList(),
    /** A stroke whose pen reports no tilt (a finger, a mouse) keeps the values tilt would change, instead of reading as upright. */
    val neutralWithoutTilt: Boolean = false,
)

/** Pen speed -> size ([enabled], [minimum], [curve]) and -> opacity. [scale] multiplies the normalized speed. */
@Serializable
data class VelocityMappings(
    val enabled: Boolean = false,
    val minimum: Float = 0f,
    val scale: Float = 1f,
    val curve: List<BrushCurvePoint> = emptyList(),
    val opacityEnabled: Boolean = false,
    val opacityMinimum: Float = 0f,
    val opacityCurve: List<BrushCurvePoint> = emptyList(),
    /** Speed for density (flow). */
    val flowEnabled: Boolean = false,
    val flowMinimum: Float = 0f,
    val flowCurve: List<BrushCurvePoint> = emptyList(),
)

/** Stroke direction (0 = left to right, 1 = half a turn) -> size and -> opacity. */
@Serializable
data class DirectionMappings(
    val enabled: Boolean = false,
    val minimum: Float = 0f,
    val curve: List<BrushCurvePoint> = emptyList(),
    val opacityEnabled: Boolean = false,
    val opacityMinimum: Float = 0f,
    val opacityCurve: List<BrushCurvePoint> = emptyList(),
)

@Serializable
data class PaperGrainSettings(
    /** Document-anchored grain, separate from tip texture. */
    val scale: Float = 100f,
    val density: Float = .5f,
    /** 0..1 grain strength applied to deposition. */
    val strength: Float = 1f,
)

@Serializable
data class TextureGrainSettings(
    val assetPath: String,
    val density: Float = 0f,
    val scale: Float = 100f,
    val movement: Float = 0f,
    val zoom: Float = 0f,
    val rotationDegrees: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val reversed: Boolean = false,
    val emphasized: Boolean = false,
    val offsetJitter: Boolean = false,
    /** Texture mode, as .sut codes it (TextureComposite); Multiply by default. */
    @SerialName("textureMode")
    val mode: Int = app.inkloom.document.TextureComposite.MULTIPLY,
    /** Apply by each plot: on, every dab is textured; off, the texture lies on the stroke once. */
    val perPlot: Boolean = true,
    /**
     * The texture has a size of its own, as in .sut: [scale] is a share of its image's pixels, not of
     * the brush size, and [brightness] counts in 255 levels. Off for every other source.
     */
    val ownSize: Boolean = false,
    /** The mode as saved before the .sut codes; [BrushPresetV5Codec] reads it into [mode] and drops it on save. */
    @SerialName("mode")
    val legacyMode: Int? = null,
) {
    /** [mode] taken from [legacyMode] when this was saved under the old numbers. */
    fun migrated(): TextureGrainSettings =
        legacyMode?.let { copy(mode = app.inkloom.document.TextureComposite.fromLegacy(it)) } ?: this
}

@Serializable
data class TipTextureSettings(
    /** True = deterministic procedural tooth; false = imported tip asset. */
    val procedural: Boolean = true,
    /** Exact first-party procedural footprint. It is persisted and participates in compilation. */
    val proceduralKind: ProceduralTipKind = ProceduralTipKind.ROUND,
    /** Imported tip asset path (when procedural is false). */
    val assetPath: String? = null,
    /** Ordered multi-tip sequence. Empty uses [assetPath] for presets authored before this field. */
    val assetPaths: List<String> = emptyList(),
    /** Per-grade tooth strength for procedural graphite tips (0..1). */
    val toothStrength: Float = .8f,
    /** Null disables thresholding; otherwise source alpha is binarized at this normalized cutoff. */
    val alphaThreshold: Float? = null,
    /** Flip horizontal and Flip vertical for the tip. */
    val flipHorizontal: TipFlip = TipFlip.OFF,
    val flipVertical: TipFlip = TipFlip.OFF,
    /** Blend brush tips with Darken: overlapping dabs keep the darker one. */
    val darken: Boolean = false,
    /** A grey tip image: its black paints the main colour, its white the sub colour, greys in between. */
    val subColorFromWhite: Boolean = false,
)

/** A tip flip: never, on every dab, or on random dabs. */
@Serializable
enum class TipFlip {
    OFF, ON, RANDOM,
    /** Flip on reversed strokes: with Reverse, the tips on their way back are flipped. */
    REVERSED,
}

@Serializable
enum class ProceduralTipKind {
    ROUND,
    GRAPHITE,
    BRISTLE,
    /** Wax crayon and soft pastel: a lumpy rim and blotchy skips where the stick misses the tooth. */
    CHALK,
    /** Watercolour: thin in the middle, pigment pooled at a slightly ragged rim, so strokes dry with dark edges. */
    WATERCOLOR_RING,
    /** A soft triangle, for triangular watercolour dabs. */
    TRIANGLE,
    /** A soft square, for square watercolour and flat dabs. */
    SQUARE,
    // Decoration and nature tips (DecorationTips); the ribbon ones are tall and tile along the stroke.
    LACE, SCALLOP, HAIR, BARK, CHAIN, STITCH, PEARL, CLOUD, LEAF, GRASS, DENIM,
}

@Serializable
data class StrokeSettings(
    val motionFiltering: MotionFilteringSettings = MotionFilteringSettings(),
    val smoothing: Float = 0f,
    val taperStartEnabled: Boolean = false,
    /** Reference-page pixels (as tip size) in [TaperLengthMode.LENGTH], a share of the stroke in [TaperLengthMode.FRACTION]. */
    val taperStartLength: Float = .2f,
    val taperEndEnabled: Boolean = false,
    val taperEndLength: Float = .2f,
    /** Pen-up refit strength (0 = off). */
    val postCorrection: Float = 0f,
    val taperMode: TaperLengthMode = TaperLengthMode.LENGTH,
    /** Size at the very tip of a taper (0..1). */
    val taperStartMinimum: Float = 0f,
    val taperEndMinimum: Float = 0f,
    /** How far a taper also fades opacity (0 = size only, 1 = fully transparent tip). */
    val taperOpacity: Float = 0f,
    /** Sharpen corners: Post correction keeps corners instead of rounding them. */
    val postCorrectionSharpAngles: Boolean = false,
    /** Post correction switch (BrushUseRevision), apart from its level: off keeps the level but corrects nothing. */
    val postCorrectionEnabled: Boolean = true,
    /** Post correction > Bezier curve (BrushRevisionBezier): the corrected line is refitted as a smooth curve. */
    val postCorrectionBezier: Boolean = false,
    /** Stabilization eases off as the pen speeds up. */
    val smoothingBySpeed: Boolean = false,
    /** Starting and ending targets besides brush size, each with its own minimum. */
    val taperTargets: TaperTargets = TaperTargets(),
    /** Starting and ending by speed: slow strokes start and end less sharply. */
    val taperBySpeed: Boolean = false,
    /** At least 1 pixel: a dab never gets thinner than one pixel, so a tapered line does not vanish. */
    val atLeastOnePixel: Boolean = false,
    /** Stabilization mode while Adjust by speed is on. */
    val smoothingSpeedMode: SpeedStabilizationMode = SpeedStabilizationMode.LESS_WHEN_FAST,
    /** Post correction > Adjust by speed: faster strokes are corrected more. */
    val postCorrectionBySpeed: Boolean = false,
    /** Post correction > Adjust by scale: the correction follows the screen, so it is wider in the canvas when zoomed out. */
    val postCorrectionByScale: Boolean = false,
    /** Enable snapping for this sub tool: strokes follow rulers, special rulers and guides. */
    val snapping: Boolean = true,
    /** Vector magnet for this sub tool, and how far it reaches (0..1). */
    val vectorMagnet: Boolean = false,
    val vectorMagnetStrength: Float = .5f,
)

/** Stabilization mode: more stabilization when drawing slowly, or less when drawing quickly. */
@Serializable
enum class SpeedStabilizationMode { MORE_WHEN_SLOW, LESS_WHEN_FAST }

/**
 * What Starting and ending shapes (its targets). Brush size uses the start and end minimums of
 * [StrokeSettings]; the others take one minimum each, for both ends, as .sut stores them.
 */
@Serializable
data class TaperTargets(
    val size: Boolean = true,
    val opacity: Boolean = false,
    val opacityMinimum: Float = 0f,
    val density: Boolean = false,
    val densityMinimum: Float = 0f,
    val thickness: Boolean = false,
    val thicknessMinimum: Float = 0f,
    val gap: Boolean = false,
    val gapMinimum: Float = 0f,
    val particleSize: Boolean = false,
    val particleSizeMinimum: Float = 0f,
    val particleDensity: Boolean = false,
    val particleDensityMinimum: Float = 0f,
    val textureDensity: Boolean = false,
    val textureDensityMinimum: Float = 0f,
    /** The same seven targets for the dual brush, each with its own minimum; null is all off. */
    val dual: DualTaperTargets? = null,
)

/** Starting and ending targets of the dual brush: a minimum per target, null is off. */
@Serializable
data class DualTaperTargets(
    val size: Float? = null,
    val density: Float? = null,
    val gap: Float? = null,
    val thickness: Float? = null,
    val particleSize: Float? = null,
    val particleDensity: Float? = null,
    val textureDensity: Float? = null,
) {
    val any: Boolean get() = listOf(size, density, gap, thickness, particleSize, particleDensity, textureDensity).any { it != null }
}

/** How a taper length is measured. */
@Serializable
enum class TaperLengthMode {
    /** Reference-page pixels, like tip size; the start taper draws live. */
    LENGTH,
    /** A share of the finished stroke; both ends are drawn at pen-up. */
    FRACTION,
    /** Fade: from the start of the stroke the targets move toward their minimum over the end length, then hold. */
    FADE,
}

@Serializable
data class StampSettings(
    val followStrokeDirection: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val randomRotationDegrees: Float = 0f,
    val particlesPerPlot: Int = 1,
    val continuousPlot: Boolean = false,
    val spray: SpraySettings? = null,
    val transferMode: DabTransferMode = DabTransferMode.UNIFORM_GLAZE,
    val lateralPathJitter: Float = 0f,
    val longitudinalPathJitter: Float = 0f,
    val horizontalRoundnessJitter: Float = 0f,
    val verticalRoundnessJitter: Float = 0f,
    val directionRotationFactor: Float = 0f,
    val strokeRotationJitterDegrees: Float = 0f,
    val particlesPerPlotJitter: Float = 0f,
    /** Which of several tips each dab uses. */
    val tipOrder: TipOrder = TipOrder.RANDOM,
    /** Ribbon: tips are laid end to end along the stroke, their vertical axis following it, without gaps. */
    val ribbon: Boolean = false,
    /** Per-dab colour variation; null keeps every dab the brush colour. */
    val colorJitter: ColorJitterSettings? = null,
)

/**
 * How far each dab's colour may stray from the brush colour, and how far each stroke's colour may
 * stray before its dabs do (Randomize per stroke). Sub colour mixes are the most a colour may
 * move toward the sub colour.
 */
@Serializable
data class ColorJitterSettings(
    val hueDegrees: Float = 0f,
    val saturation: Float = 0f,
    val value: Float = 0f,
    val subColorMix: Float = 0f,
    val strokeHueDegrees: Float = 0f,
    val strokeSaturation: Float = 0f,
    val strokeValue: Float = 0f,
    val strokeSubColorMix: Float = 0f,
    /** Change target: 0 main and sub colour, 1 main colour, 2 sub colour. */
    val target: Int = 0,
) {
    init {
        require(hue(hueDegrees) && hue(strokeHueDegrees)) { "hue jitter must be 0..180" }
        require(listOf(saturation, value, subColorMix, strokeSaturation, strokeValue, strokeSubColorMix).all(::unit)) {
            "saturation, value and sub colour jitter must be 0..1"
        }
    }

    private fun hue(degrees: Float) = degrees.isFinite() && degrees in 0f..180f
    private fun unit(amount: Float) = amount.isFinite() && amount in 0f..1f
}

/** How a multi-tip brush walks through its tips. */
@Serializable
enum class TipOrder {
    RANDOM,
    /** 1, 2, 3, 1, 2, 3… */
    REPEAT,
    /** 1, 2, 3, 2, 1, 2… */
    PING_PONG,
    /** One tip, chosen per stroke. */
    PER_STROKE,
    /** Do not repeat: 1, 2, 3, then the last tip on. */
    DO_NOT_REPEAT,
    /** One time only: 1, 2, 3, then nothing more is drawn. */
    ONCE,
    /** One random cycle: every tip once in random order, then nothing more. */
    RANDOM_CYCLE;

    companion object {
        /** Repeat method (BrushPatternOrderType) in its manual's order: Repeat, Reverse, Do not repeat, Random, One time only, One random cycle. */
        fun fromSut(value: Int): TipOrder = when (value) {
            0 -> REPEAT
            1 -> PING_PONG
            2 -> DO_NOT_REPEAT
            4 -> ONCE
            5 -> RANDOM_CYCLE
            else -> RANDOM
        }
    }
}

/** Per-dab transfer behavior reconstructed from Procreate's archived rendering flags. */
@Serializable
enum class DabTransferMode {
    LIGHT_GLAZE,
    UNIFORM_GLAZE,
    INTENSE_GLAZE,
    HEAVY_GLAZE,
    UNIFORM_BLENDING,
    INTENSE_BLENDING,
}

@Serializable
data class SpraySettings(
    val particleSize: Float = 100f,
    /** 0 = relative percent of brush diameter; 1 = document-reference pixels. */
    val particleSizeUnit: Int = 0,
    val particleSizeTracksBrush: Boolean = true,
    val density: Float = 1f,
    val bias: Float = 0f,
    val spread: Float = 1f,
    val particleRotationDegrees: Float = 0f,
    val followStrokeDirection: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val randomRotationDegrees: Float = 0f,
    /** Direction of particle: Spray toward center points each particle at the spray's centre. */
    val particlesTowardCenter: Boolean = false,
    /** Direction of whole spray: every particle of a plot takes the brush tip's Angle (and shares its randomness). */
    val particlesShareDirection: Boolean = false,
    /** Pen pressure for particle size and particle density (dynamics on the spray settings). */
    val particleSizePressureEnabled: Boolean = false,
    val particleSizePressureMinimum: Float = 0f,
    val densityPressureEnabled: Boolean = false,
    val densityPressureMinimum: Float = 0f,
    /** Density is the number of particles a plot lays, as .sut keeps it, not a share of 100. */
    val densityIsCount: Boolean = false,
    val particleSizePressureCurve: List<BrushCurvePoint> = emptyList(),
    val densityPressureCurve: List<BrushCurvePoint> = emptyList(),
)

@Serializable
data class WetMixSettings(
    val dilution: Float = 0f,
    val charge: Float = 0f,
    val attack: Float = 0f,
    val pull: Float = 0f,
    /** Color mixing (ColorMixMode); null runs the Procreate four values above instead. */
    @kotlinx.serialization.json.JsonNames(app.inkloom.document.LegacyKeys.WET_MIX_MODE) val mixMode: Int? = null,
    val amountOfPaint: Float = 1f,
    val densityOfPaint: Float = 1f,
    val colorStretch: Float = 0f,
    val perceptual: Boolean = false,
    /** Perceptual mixing's Brightness correction, 1..5 (BrightnessCorrection). */
    val brightnessCorrection: Int = 3,
    /** Running color's Intensity of blur: Automatic, or [blurPixels]. */
    val blurAutomatic: Boolean = true,
    val blurPixels: Float = 5f,
    /** Pen pressure's minimum for Amount and Density of paint; null when pressure doesn't drive them. */
    val amountPressureMinimum: Float? = null,
    val densityPressureMinimum: Float? = null,
    val amountPressureCurve: List<BrushCurvePoint> = emptyList(),
    val densityPressureCurve: List<BrushCurvePoint> = emptyList(),
    /** Paint blend (ColorMixMode.PAINT_BLEND): Blending, Water and Persistence, 0..1 (PaintBlending). */
    val blending: Float = 0f,
    val water: Float = 0f,
    val persistence: Float = 0f,
    /** Paint blend: blending changes the colour but never thins the paint. */
    val keepOpacity: Boolean = false,
    /** Paint blend: pen pressure drives Blending, a light touch blending most. */
    val blendingByPressure: Boolean = false,
    /** Paint blend: how the carried colour joins the drawing colour (PaintMixMode). */
    val paintMode: Int = 0,
    /** Paint blend: with Water above 0, a lighter touch holds more water. */
    val waterByPressure: Boolean = false,
    /** Paint blend: below this pen pressure, 0..1, the brush only blurs and lays no colour of its own. */
    val blurPressure: Float = 0f,
    /** Paint blend: the paint tool it mixes like (PaintTool); null, as on brushes saved before it, mixes like watercolour. */
    val paintTool: Int? = null,
)

@Serializable
data class DualBrushSettings(
    val tipAssetPaths: List<String>,
    val sizeScale: Float = 1f,
    val spacing: SpacingSettings = SpacingSettings(),
    val flow: Float = 1f,
    val hardness: Float = 1f,
    val aspect: Float = 1f,
    val rotationDegrees: Float = 0f,
    val followStrokeDirection: Boolean = false,
    val followStylusOrientation: Boolean = false,
    val randomRotationDegrees: Float = 0f,
    /** The two brush-density streams are combined before a single deposit reaches the layer. */
    val compositeMode: DualCompositeMode = DualCompositeMode.NORMAL,
    val textureGrain: TextureGrainSettings? = null,
    val spray: SpraySettings? = null,
    /** Dual brush switch: off draws with the main tip alone and keeps these settings for when it is on again. */
    val enabled: Boolean = true,
    /** The dual tip's own Flip horizontal / vertical, Blend tips with Darken and Repeat method. */
    val flipHorizontal: TipFlip = TipFlip.OFF,
    val flipVertical: TipFlip = TipFlip.OFF,
    val darken: Boolean = false,
    val tipOrder: TipOrder = TipOrder.RANDOM,
)

@Serializable
enum class DualCompositeMode {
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

@Serializable
data class EngineOptions(
    /** Reserved for family-specific options; kept empty for the two reference families. */
    val values: Map<String, String> = emptyMap(),
)

@Serializable
data class MotionFilteringSettings(val amount: Float = 0f, val expression: Float = 0f,
    /** Stabilizer level (StabilizerLevel): 0 off, 1..15, or S-1..S-7 as 16..22. Global only, kept in the
     * app settings: never written into a brush. */
    @kotlinx.serialization.Transient val level: Int = 0) {
    init {
        require(amount.isFinite() && amount in 0f..1f && expression.isFinite() && expression in 0f..1f)
        require(level in app.inkloom.engine.v5.stroke.StabilizerLevel.OFF..app.inkloom.engine.v5.stroke.StabilizerLevel.SPEED_LAST)
    }
    /** Whether any of these settings changes the stroke. */
    val active: Boolean get() = amount > 0f || level > 0
}

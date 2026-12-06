package app.inkloom.ui

import android.graphics.Bitmap
import app.inkloom.brushpresetv5.*
import app.inkloom.document.BrushAntiAlias
import app.inkloom.document.TextureSampling
import app.inkloom.engine.v5.material.*
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Preview the actual shape/texture resource, independently from the full stroke drawing pad. */
internal sealed interface BrushSourcePreview {
    data class Shape(val request: BrushTipMaskRequest) : BrushSourcePreview
    data class Grain(val request: GrainMaskRequest) : BrushSourcePreview
    data class Procedural(val kind: ProceduralTipKind, val hardness: Float, val tooth: Float, val seed: Int) : BrushSourcePreview
    data class Paper(val settings: PaperGrainSettings, val seed: Int) : BrushSourcePreview
    /** A built-in original before it is copied into the brush, read the way the brush will read it. */
    data class BuiltIn(val source: BuiltInBrushSource) : BrushSourcePreview

    /** The image file this preview reads, if any. */
    val path: String? get() = when (this) {
        is Shape -> request.path
        is Grain -> request.path
        else -> null
    }

    fun mask(): BrushTipMask? = when (this) {
        is Shape -> AndroidBrushTipMaskDecoder.decode(request)
        is Grain -> AndroidBrushTipMaskDecoder.decodeGrain(request)
        is Procedural -> BrushTipMask.procedural(kind, 96, seed, tooth, hardness)
        is Paper -> {
            val paper = DocumentPaperGrain(settings.scale, settings.density, settings.strength, seed)
            BrushTipMask(128, 128, ByteArray(128 * 128) { index ->
                (paper.coverageAt(index % 128 + .5f, index / 128 + .5f, paper.strengthAt(0f)) * 255f + .5f).toInt().toByte()
            })
        }
        is BuiltIn -> builtInMask(source)
    }

    /** White ink whose alpha is the coverage, at the smallest prefiltered level that still covers [side] pixels. */
    fun render(side: Int = 256): Bitmap? {
        val mask = mask() ?: return null
        val level = mask.nativeLevel(mask.levelForOutput(side.toFloat(), side.toFloat()))
        val pixels = IntArray(level.coverage.size) { index ->
            ((level.coverage[index].toInt() and 255) shl 24) or 0x00ffffff
        }
        return Bitmap.createBitmap(pixels, level.width, level.height, Bitmap.Config.ARGB_8888)
    }
}

/** Coverage exactly as the brush decodes the stored copy: a tip's alpha with the default anti-aliasing, a grain's luminance. */
private fun builtInMask(source: BuiltInBrushSource): BrushTipMask {
    val image = BrushSourceImages.generate(source)
    val coverage = ByteArray(image.argb.size) { index ->
        val pixel = image.argb[index]
        if (!source.grain) (BrushAntiAlias.shapeCoverage((pixel ushr 24) / 255f, BrushAntiAlias.MEDIUM) * 255).toInt().coerceIn(0, 255).toByte() else {
            val luminance = ((pixel ushr 16 and 255) * .299f + (pixel ushr 8 and 255) * .587f + (pixel and 255) * .114f) / 255f
            val effective = TextureSampling.effectiveLuminance(luminance, (pixel ushr 24) / 255f)
            (TextureSampling.mask(effective, 0f, 0f, false, false) * 255f + .5f).toInt().coerceIn(0, 255).toByte()
        }
    }
    return BrushTipMask(image.width, image.height, coverage)
}

internal data class BrushSourceCard(val title: String, val source: BrushSourcePreview)

internal val BrushSourceRole.group: BrushOptionGroup get() = when (this) {
    BrushSourceRole.SHAPE -> BrushOptionGroup.TIP
    BrushSourceRole.GRAIN -> BrushOptionGroup.PAPER
    BrushSourceRole.SECONDARY_SHAPE -> BrushOptionGroup.DUAL_SHAPE
    BrushSourceRole.SECONDARY_GRAIN -> BrushOptionGroup.DUAL_GRAIN
}

internal val BrushSourceRole.grain: Boolean get() = this == BrushSourceRole.GRAIN || this == BrushSourceRole.SECONDARY_GRAIN

internal fun BrushSourceRole.localizedLabel(language: UiLanguage): String = group.localizedLabel(language)

/** The images (or generated tip) one role uses, in order, named by the role and their place in a sequence. */
internal fun brushSourceCards(preset: BrushPresetV5, role: BrushSourceRole, language: UiLanguage): List<BrushSourceCard> {
    val program = CompiledBrushProgramV5.compile(preset)
    fun grainSource(grain: TextureGrainSettings) = BrushSourcePreview.Grain(GrainMaskRequest(
        grain.assetPath, grain.brightness, grain.contrast, grain.reversed, grain.emphasized))
    val sources: List<BrushSourcePreview> = when (role) {
        BrushSourceRole.SHAPE -> {
            val texture = program.tip.tipTexture
            // The preset's own list: the compiled program may keep fewer tips than the brush stores.
            val paths = app.inkloom.brushpresetv5.BrushSourceEdits.tipPaths(preset)
            if (paths.isEmpty()) listOf(BrushSourcePreview.Procedural(
                texture?.proceduralKind ?: ProceduralTipKind.ROUND, program.tip.hardness.coerceIn(0f, 1f),
                texture?.toothStrength?.coerceIn(0f, 1f) ?: .8f, program.renderSeed))
            else paths.map { path -> BrushSourcePreview.Shape(BrushTipMaskRequest(path, program.tip.hardness.coerceIn(0f, 1f),
                alphaThresholdEnabled = texture?.alphaThreshold != null, alphaThreshold = texture?.alphaThreshold ?: 0f)) }
        }
        BrushSourceRole.SECONDARY_SHAPE -> program.dual?.let { dual ->
            dual.tipAssetPaths.map { BrushSourcePreview.Shape(BrushTipMaskRequest(it, dual.hardness.coerceIn(0f, 1f))) }
        }.orEmpty()
        BrushSourceRole.GRAIN -> listOfNotNull(preset.textureGrain?.let(::grainSource))
        BrushSourceRole.SECONDARY_GRAIN -> listOfNotNull(preset.dual?.textureGrain?.let(::grainSource))
    }
    val label = role.localizedLabel(language)
    return sources.mapIndexed { index, source -> BrushSourceCard(if (sources.size == 1) label else "$label ${index + 1}", source) }
}

/** The generated paper grain, which has no image to pick. */
internal fun paperGrainCard(preset: BrushPresetV5, language: UiLanguage): BrushSourceCard? = preset.paperGrain?.let {
    BrushSourceCard(language.text("Paper grain", "纸张颗粒"), BrushSourcePreview.Paper(it, CompiledBrushProgramV5.compile(preset).renderSeed))
}

/** Everything a category of the Brush Studio draws with. */
internal fun brushSourceCards(preset: BrushPresetV5, group: BrushOptionGroup, language: UiLanguage): List<BrushSourceCard> = when (group) {
    BrushOptionGroup.TIP -> brushSourceCards(preset, BrushSourceRole.SHAPE, language) + brushSourceCards(preset, BrushSourceRole.SECONDARY_SHAPE, language)
    BrushOptionGroup.PAPER -> brushSourceCards(preset, BrushSourceRole.GRAIN, language) + listOfNotNull(paperGrainCard(preset, language)) +
        brushSourceCards(preset, BrushSourceRole.SECONDARY_GRAIN, language)
    BrushOptionGroup.DUAL_SHAPE -> brushSourceCards(preset, BrushSourceRole.SECONDARY_SHAPE, language)
    BrushOptionGroup.DUAL_GRAIN -> brushSourceCards(preset, BrushSourceRole.SECONDARY_GRAIN, language)
    else -> emptyList()
}

internal fun ProceduralTipKind.localizedLabel(language: UiLanguage): String = when (this) {
    ProceduralTipKind.ROUND -> language.text("Round", "圆形")
    ProceduralTipKind.GRAPHITE -> language.text("Graphite", "石墨")
    ProceduralTipKind.BRISTLE -> language.text("Hair brush", "毛刷")
    ProceduralTipKind.CHALK -> language.text("Pastel", "色粉")
    ProceduralTipKind.WATERCOLOR_RING -> language.text("Wash", "水彩晕边")
    ProceduralTipKind.TRIANGLE -> language.text("Triangle", "三角")
    ProceduralTipKind.SQUARE -> language.text("Flat square", "方形")
    ProceduralTipKind.LACE -> language.text("Lace", "蕾丝")
    ProceduralTipKind.SCALLOP -> language.text("Scallop", "扇贝边")
    ProceduralTipKind.HAIR -> language.text("Hair", "发丝")
    ProceduralTipKind.BARK -> language.text("Bark", "树皮")
    ProceduralTipKind.CHAIN -> language.text("Chain", "链条")
    ProceduralTipKind.STITCH -> language.text("Stitch", "缝线")
    ProceduralTipKind.PEARL -> language.text("Pearl", "珍珠")
    ProceduralTipKind.CLOUD -> language.text("Cloud", "云朵")
    ProceduralTipKind.LEAF -> language.text("Leaf", "树叶")
    ProceduralTipKind.GRASS -> language.text("Grass", "草")
    ProceduralTipKind.DENIM -> language.text("Denim", "牛仔布")
}

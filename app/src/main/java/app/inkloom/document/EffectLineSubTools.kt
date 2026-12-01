package app.inkloom.document

/**
 * CSP's focus line and speed line sub tools as presets of the effect-line settings: each sets how
 * many lines there are, how they are spaced and how long and thick they are. Where the lines sit
 * and their colour stay as they were. The values are Inkloom's; the manual names the sub tools only.
 */
data class EffectLineSubTool(val key: String, val english: String, val chinese: String, val kind: EffectLineKind,
    val count: Int, val thickness: Float, val lengthJitter: Float, val gapDisarray: Float, val grouping: Int = 0,
    val unevenCount: Int = 0, val unevenHeight: Float = .3f, val extendLines: Boolean = true, val length: Float = .6f) {

    fun applied(lines: LayerGenerator.EffectLines): LayerGenerator.EffectLines = lines.copy(kind = kind, count = count, thickness = thickness,
        lengthJitter = lengthJitter, gapDisarray = gapDisarray, grouping = grouping, unevenCount = unevenCount, unevenHeight = unevenHeight,
        extendLines = extendLines, length = length)

    fun matches(lines: LayerGenerator.EffectLines): Boolean = applied(lines) == lines
}

object EffectLineSubTools {
    val all = listOf(
        EffectLineSubTool("scattered", "Scattered focus lines", "散布集中线", EffectLineKind.FOCUS, 90, 6f, .6f, 1f, grouping = 4),
        EffectLineSubTool("dense", "Dense focus lines", "密集集中线", EffectLineKind.FOCUS, 360, 3f, .3f, .5f),
        EffectLineSubTool("dark", "Dark focus lines", "暗集中线", EffectLineKind.FOCUS, 480, 9f, .15f, .3f),
        EffectLineSubTool("burst", "Burst", "爆发", EffectLineKind.FLASH, 60, 14f, .5f, .8f, unevenCount = 20, unevenHeight = .25f),
        EffectLineSubTool("brightness", "Brightness", "光亮", EffectLineKind.FLASH, 160, 4f, .7f, 1f),
        EffectLineSubTool("speedScattered", "Scattered speed lines", "散布流线", EffectLineKind.SPEED, 60, 5f, .6f, 1f, grouping = 3),
        EffectLineSubTool("speedDense", "Dense speed lines", "密集流线", EffectLineKind.SPEED, 240, 2.5f, .3f, .6f),
    )

    fun forKind(kind: EffectLineKind): List<EffectLineSubTool> = all.filter { it.kind == kind }
}

package app.inkloom.ui

import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/**
 * The reference app's three ways the bucket and the magic wand take an area: the transparent area
 * enclosed by lines (its default), the connected area within the colour difference, or every
 * pixel within it.
 */
internal enum class RegionSampling { ENCLOSED_TRANSPARENT, COLOR_RANGE, ALL_COLORS;
    companion object {
        fun of(enclosed: Boolean, connected: Boolean): RegionSampling =
            if (enclosed) ENCLOSED_TRANSPARENT else if (connected) COLOR_RANGE else ALL_COLORS
    }
}

/** What the bucket's or the wand's sampling rows show and change. */
internal class RegionSamplingState(
    val sampling: RegionSampling,
    /** 0..255: the most opaque pixel the enclosed area takes. */
    val transparencyTolerance: Int,
    /** 0..1 of 255: the colour difference. */
    val colorTolerance: Float,
    val leakPreventionPixels: Float,
    val reference: ReferenceTarget,
    val antiAlias: Boolean,
)

/** Row ids; [tolerance] is the shown mode's tolerance, transparency or colour difference, so a pinned tolerance follows the mode. */
internal class RegionSamplingIds(val tolerance: String, val leak: String, val prefix: String)

/**
 * The sampling rows in the reference app's order: mode, its tolerance, leak prevention (closing
 * gaps in the lines; not for every pixel), where to sample, anti-aliasing. One definition for the
 * bucket and the magic wand in every painting editor.
 */
internal fun regionSamplingSettings(
    state: RegionSamplingState,
    ids: RegionSamplingIds,
    language: UiLanguage,
    onSampling: (RegionSampling) -> Unit,
    onTransparencyTolerance: (Int) -> Unit,
    onColorTolerance: (Float) -> Unit,
    onLeakPrevention: (Float) -> Unit,
    onReference: (ReferenceTarget) -> Unit,
    onAntiAlias: (Boolean) -> Unit,
): List<ToolSetting> {
    val modes = RegionSampling.entries
    val rows = mutableListOf(choiceSetting("${ids.prefix}.sampling", language.text("Sampling mode", "选区取样模式"), modes.map { regionSamplingLabel(it, language) },
        modes.indexOf(state.sampling)) { onSampling(modes[it]) })
    rows += if (state.sampling == RegionSampling.ENCLOSED_TRANSPARENT)
        barSetting(ids.tolerance, language.text("Transparency tolerance", "透明容差范围"),
            ToolSettingValue(state.transparencyTolerance.toFloat().coerceIn(0f, 255f), 0f..255f, { "${it.roundToInt()}" }, { onTransparencyTolerance(it.roundToInt()) }))
    else barSetting(ids.tolerance, language.text("Color difference", "色差范围"),
        ToolSettingValue((state.colorTolerance * 255f).coerceIn(0f, 255f), 0f..255f, { "±${it.roundToInt()}" }, { onColorTolerance(it.roundToInt() / 255f) }))
    if (state.sampling != RegionSampling.ALL_COLORS) rows += pixelSetting(ids.leak, language.text("Leak prevention", "防止溢出范围"),
        state.leakPreventionPixels, 0f..100f, onLeakPrevention)
    val sources = SamplingSources
    rows += choiceSetting("${ids.prefix}.reference", language.text("Sample from", "取样来源"), sources.map { samplingSourceLabel(it, language) },
        sources.indexOf(state.reference).coerceAtLeast(0)) { onReference(sources[it]) }
    rows += switchSetting("${ids.prefix}.antiAlias", language.text("Anti-aliasing", "消除锯齿"), state.antiAlias, onAntiAlias)
    return rows
}

/** The reference app's three sources first (current layer, the layers used as the selection source, the merged image), then the rest. */
internal val SamplingSources = listOf(ReferenceTarget.ACTIVE_LAYER, ReferenceTarget.REFERENCE_LAYERS, ReferenceTarget.ALL_VISIBLE,
    ReferenceTarget.SELECTED_LAYERS, ReferenceTarget.FOLDER_LAYERS)

internal fun samplingSourceLabel(target: ReferenceTarget, language: UiLanguage): String = when (target) {
    ReferenceTarget.ACTIVE_LAYER -> language.text("Current layer", "当前图层")
    ReferenceTarget.REFERENCE_LAYERS -> language.text("Selection source layers", "用作选区来源的图层")
    ReferenceTarget.ALL_VISIBLE -> language.text("Merged image", "拼合图像")
    else -> referenceTargetLabel(target, language)
}

internal fun regionSamplingLabel(sampling: RegionSampling, language: UiLanguage): String = when (sampling) {
    RegionSampling.ENCLOSED_TRANSPARENT -> language.text("Transparent area enclosed by lines", "被线条包围的透明区域")
    RegionSampling.COLOR_RANGE -> language.text("Area within color difference", "色差范围内的区域")
    RegionSampling.ALL_COLORS -> language.text("All pixels within color difference", "色差范围内的全部像素")
}

package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.document.EffectLineKind
import app.inkloom.document.EffectLineReference
import app.inkloom.document.EffectLines
import app.inkloom.document.LayerGenerator
import app.inkloom.settings.EffectLineTool
import app.inkloom.settings.EffectLineValues
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** Settings of a focus, speed or flash lines layer; the colour row stays with the dialog. */
@Composable
internal fun EffectLinesControls(current: LayerGenerator.EffectLines, language: UiLanguage, onChange: (LayerGenerator.EffectLines) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioSegmented(listOf(tr("Focus", "集中线"), tr("Speed", "速度线"), tr("Flash", "闪光")),
        EffectLineKind.entries.indexOf(current.kind), { onChange(current.copy(kind = EffectLineKind.entries[it])) }, label = tr("Kind", "类型"))
    // CSP's sub tools with their initial settings; the place and colour stay.
    val subTools = EffectLineTool.entries.filter { it.kind == current.kind }
    fun applied(tool: EffectLineTool) = EffectLineBuild.restyled(current, EffectLineValues.defaults(tool))
    PropertyChoice(tr("Sub tool", "辅助工具"), listOf(tr("Custom", "自定义")) + subTools.map { effectLineToolLabel(it, language) },
        subTools.indexOfFirst { applied(it) == current } + 1, { index -> subTools.getOrNull(index - 1)?.let { onChange(applied(it)) } })
    if (current.shape == null) StudioSliderRow(tr("Count", "数量"), current.count.toFloat(), 4f..EffectLines.MAX_COUNT.toFloat() / 2f,
        { onChange(current.copy(count = it.roundToInt())) })
    StudioSliderRow(tr("Thickness", "粗细"), current.thickness, 1f..60f, { onChange(current.copy(thickness = it)) }, unit = "px")
    StudioSliderRow(tr("Length jitter", "长度随机"), current.lengthJitter * 100f, 0f..100f, { onChange(current.copy(lengthJitter = it / 100f)) }, unit = "%")
    if (current.kind == EffectLineKind.SPEED) {
        StudioSliderRow(tr("Angle", "角度"), current.angleDegrees, -180f..180f, { onChange(current.copy(angleDegrees = it)) }, unit = "°")
    } else {
        StudioSliderRow(tr("Center X", "中心 X"), current.centerX * 100f, 0f..100f, { onChange(current.copy(centerX = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Center Y", "中心 Y"), current.centerY * 100f, 0f..100f, { onChange(current.copy(centerY = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Inner width", "内圈宽"), current.innerWidth * 100f, 0f..150f, { onChange(current.copy(innerWidth = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Inner height", "内圈高"), current.innerHeight * 100f, 0f..150f, { onChange(current.copy(innerHeight = it / 100f)) }, unit = "%")
    }
    // CSP's Drawing interval.
    StudioSliderRow(tr("Gap disarray", "间隔随机"), current.gapDisarray * 100f, 0f..100f, { onChange(current.copy(gapDisarray = it / 100f)) }, unit = "%")
    StudioCheckRow(tr("Grouping", "分组"), current.grouping > 0, { on -> onChange(current.copy(grouping = if (on) 5 else 0)) })
    if (current.grouping > 0) {
        StudioSliderRow(tr("Lines per group", "每组线数"), current.grouping.toFloat(), 1f..50f, { onChange(current.copy(grouping = it.roundToInt())) })
        StudioSliderRow(tr("Group disarray", "分组随机"), current.groupingDisarray * 100f, 0f..100f, { onChange(current.copy(groupingDisarray = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Gap", "间隔"), current.groupGap.toFloat(), 0f..50f, { onChange(current.copy(groupGap = it.roundToInt())) })
    }
    // CSP's Drawing position (focus lines; speed lines run across the page).
    if (current.kind == EffectLineKind.FOCUS) {
        StudioCheckRow(tr("Extend lines", "延长线条"), current.extendLines, { onChange(current.copy(extendLines = it)) })
        if (!current.extendLines) {
            StudioSliderRow(tr("Length", "长度"), current.length * 100f, 2f..100f, { onChange(current.copy(length = it / 100f)) }, unit = "%")
            PropertyChoice(tr("Reference position", "基准位置"), listOf(tr("Inner side", "内侧"), tr("Middle point", "中点"), tr("Outer side", "外侧")),
                current.reference.ordinal, { onChange(current.copy(reference = EffectLineReference.entries[it])) })
        }
    }
    if (current.kind != EffectLineKind.SPEED) {
        StudioCheckRow(tr("Uneven reference position", "基准位置不均"), current.unevenCount > 0, { on -> onChange(current.copy(unevenCount = if (on) 12 else 0)) })
        if (current.unevenCount > 0) {
            StudioSliderRow(tr("Number", "数量"), current.unevenCount.toFloat(), 1f..200f, { onChange(current.copy(unevenCount = it.roundToInt())) })
            StudioSliderRow(tr("Height", "高度"), current.unevenHeight * 100f, 0f..100f, { onChange(current.copy(unevenHeight = it / 100f)) }, unit = "%")
        }
        StudioCheckRow(tr("Fill center", "填充中心"), current.fillCenter, { onChange(current.copy(fillCenter = it)) })
        if (current.fillCenter) StudioSliderRow(tr("Fill opacity", "填充不透明度"), current.fillOpacity * 100f, 0f..100f,
            { onChange(current.copy(fillOpacity = it / 100f)) }, unit = "%")
    }
    // CSP's Destination layer and Toning (Toning needs a lines layer of its own).
    PropertyChoice(tr("Destination layer", "绘制目标"), listOf(
        if (current.kind == EffectLineKind.SPEED) tr("Always create speed lines layer", "总是创建流线图层") else tr("Always create focus lines layer", "总是创建集中线图层"),
        tr("Draw on editing layer", "在编辑中的图层上绘制")), if (current.onEditingLayer) 1 else 0,
        { onChange(current.copy(onEditingLayer = it == 1, toning = current.toning && it == 0)) })
    if (!current.onEditingLayer) StudioCheckRow(tr("Toning", "网点化"), current.toning, { onChange(current.copy(toning = it)) })
    StudioSliderRow(tr("Seed", "随机种子"), current.seed.toFloat(), 0f..999f, { onChange(current.copy(seed = it.roundToInt())) })
}

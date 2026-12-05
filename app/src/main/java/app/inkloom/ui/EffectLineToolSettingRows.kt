package app.inkloom.ui

import app.inkloom.document.EffectLineKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.EffectLineBase
import app.inkloom.settings.EffectLineColor
import app.inkloom.settings.EffectLineDestination
import app.inkloom.settings.EffectLineTool
import app.inkloom.settings.EffectLineValues
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

internal fun effectLineTool(settings: AppSettings): EffectLineTool? = CanvasPreferences.decode(settings.canvasPreferences).effectLines.tool

internal fun AppSettings.withEffectLineTool(tool: EffectLineTool?): AppSettings {
    val prefs = CanvasPreferences.decode(canvasPreferences)
    if (prefs.effectLines.tool == tool) return this
    return copy(canvasPreferences = prefs.copy(effectLines = prefs.effectLines.copy(tool = tool)).encode())
}

/** The Comic tool's Effect lines, Focus lines and Speed lines groups, after its balloons. */
internal fun effectLineSubtools(settings: AppSettings, onSettings: (AppSettings) -> Unit): List<ToolSubtool> {
    val chosen = effectLineTool(settings)
    return EffectLineTool.entries.map { tool ->
        val icon = when (tool.kind) {
            EffectLineKind.FLASH -> InkloomIcons.BalloonFlash
            EffectLineKind.FOCUS -> InkloomIcons.FocusLines
            EffectLineKind.SPEED -> InkloomIcons.SpeedLines
        }
        ToolSubtool("EFFECT_${tool.name}", icon, effectLineToolLabel(tool, settings.language), chosen == tool) {
            onSettings(settings.withEffectLineTool(tool).copy(balloonTool = settings.balloonTool.copy(tool = null)))
        }
    }
}

internal fun effectLineToolLabel(tool: EffectLineTool, language: UiLanguage): String = when (tool) {
    EffectLineTool.FLASH_PATTERN -> language.text("Flash pattern", "反白效果线")
    EffectLineTool.FLASH -> language.text("Flash", "效果线")
    EffectLineTool.DENSE_FLASH -> language.text("Dense flash", "致密效果线")
    EffectLineTool.SEA_URCHIN_FLASH -> language.text("Sea urchin flash", "海胆效果线")
    EffectLineTool.FIREWORK -> language.text("Firework", "烟火")
    EffectLineTool.SCATTERED_FOCUS -> language.text("Scattered focus lines", "稀疏集中线")
    EffectLineTool.DARK_FOCUS_CURVED -> language.text("Dark focus lines (curved)", "浓密集中线（指定曲线）")
    EffectLineTool.DENSE_FOCUS -> language.text("Dense focus lines", "致密集中线")
    EffectLineTool.BRIGHTNESS -> language.text("Brightness", "开朗")
    EffectLineTool.BURST -> language.text("Burst", "破碎")
    EffectLineTool.SCATTERED_SPEED -> language.text("Scattered speed lines", "稀疏流线")
    EffectLineTool.DARK_SPEED -> language.text("Dark speed lines", "浓密流线")
    EffectLineTool.GLOOM -> language.text("Gloom", "阴沉")
    EffectLineTool.RAIN -> language.text("Rain", "雨")
}

/** The chosen effect line sub tool's Tool property, CSP's categories in its order. */
internal fun effectLineSettings(input: ToolSettingsInput): List<ToolSetting> {
    val tool = effectLineTool(input.settings) ?: return emptyList()
    val prefs = CanvasPreferences.decode(input.settings.canvasPreferences).effectLines
    val v = prefs.values(tool)
    fun set(next: EffectLineValues) = input.change {
        val current = CanvasPreferences.decode(canvasPreferences)
        copy(canvasPreferences = current.copy(effectLines = current.effectLines.with(tool, next)).encode())
    }
    return effectLineValueRows("effect", tool.kind, tool.curvedReference, v, input.language, objectMode = false, ::set)
}

/**
 * Rows for effect line settings [v] of [kind]: Brush size, Starting and ending, Ink, Drawing interval,
 * Drawing position and the Focus lines / Speed lines category. With [objectMode] (the Object tool on a
 * lines layer) the drawing-only rows are left out.
 */
internal fun effectLineValueRows(prefix: String, kind: EffectLineKind, curved: Boolean, v: EffectLineValues, language: UiLanguage,
                                 objectMode: Boolean, set: (EffectLineValues) -> Unit): List<ToolSetting> {
    fun t(en: String, zh: String) = language.text(en, zh)
    val speed = kind == EffectLineKind.SPEED
    val rows = mutableListOf<ToolSetting>()
    fun disarray(id: String, on: Boolean, value: Int, change: (Boolean, Int) -> EffectLineValues) {
        rows += switchSetting("$prefix.$id", t("Disarray", "随机"), on) { set(change(it, value)) }
        if (on) rows += percentSetting("$prefix.$id.value", t("Disarray", "随机"), value / 100f, 0f..1f) { set(change(true, (it * 100).roundToInt())) }
    }
    // Brush size.
    rows += pixelSetting("$prefix.size", t("Brush size", "笔刷尺寸"), v.brushSize, .1f..EffectLineValues.MAX_SIZE) { set(v.copy(brushSize = it.coerceAtLeast(.1f))) }
    disarray("sizeDisarray", v.sizeDisarrayOn, v.sizeDisarray) { on, n -> v.copy(sizeDisarrayOn = on, sizeDisarray = n) }
    // Starting and ending, by percentage.
    rows += switchSetting("$prefix.in", t("Starting", "入峰"), v.taperInOn) { set(v.copy(taperInOn = it)) }
    if (v.taperInOn) rows += percentSetting("$prefix.in.value", t("Starting", "入峰"), v.taperIn / 100f, 0f..1f) { set(v.copy(taperIn = (it * 100).roundToInt())) }
    rows += switchSetting("$prefix.out", t("Ending", "出峰"), v.taperOutOn) { set(v.copy(taperOutOn = it)) }
    if (v.taperOutOn) rows += percentSetting("$prefix.out.value", t("Ending", "出峰"), v.taperOut / 100f, 0f..1f) { set(v.copy(taperOut = (it * 100).roundToInt())) }
    // Ink.
    if (!objectMode) {
        rows += percentSetting("$prefix.opacity", t("Opacity", "不透明度"), v.opacity / 100f, 0f..1f) { set(v.copy(opacity = (it * 100).roundToInt())) }
        val modes = LayerBlendMode.entries
        rows += choiceSetting("$prefix.blend", t("Blending mode", "合成模式"), modes.map { LayerBlendModeDisplayName.of(it, language) }, modes.indexOf(v.blend)) {
            set(v.copy(blend = modes[it]))
        }
    }
    rows += ToolSetting("$prefix.antiAlias", t("Anti-aliasing", "抗锯齿")) { modifier -> AntiAliasRow(v.antiAlias, { set(v.copy(antiAlias = it)) }, modifier) }
    // Drawing interval.
    if (speed) rows += pixelSetting("$prefix.gap", t("Gap of line", "线的间隔"), v.gapDistance, 1f..EffectLineValues.MAX_GAP) { set(v.copy(gapDistance = it.coerceAtLeast(1f))) }
    else {
        rows += choiceSetting("$prefix.gapType", t("Gap of line", "线的间隔"), listOf(t("Angle", "角度"), t("Distance", "距离")), if (v.gapByDistance) 1 else 0) {
            set(v.copy(gapByDistance = it == 1))
        }
        rows += if (v.gapByDistance) pixelSetting("$prefix.gapDistance", t("Distance", "距离"), v.gapDistance, 1f..EffectLineValues.MAX_GAP) { set(v.copy(gapDistance = it.coerceAtLeast(1f))) }
        else barSetting("$prefix.gapAngle", t("Angle", "角度"), ToolSettingValue(v.gapAngle, .1f..90f, { "%.1f°".format(it) }, { set(v.copy(gapAngle = (it * 10).roundToInt() / 10f)) }))
    }
    disarray("gapDisarray", v.gapDisarrayOn, v.gapDisarray) { on, n -> v.copy(gapDisarrayOn = on, gapDisarray = n) }
    rows += switchSetting("$prefix.group", t("Grouping", "分组"), v.groupOn) { set(v.copy(groupOn = it)) }
    if (v.groupOn) {
        rows += barSetting("$prefix.groupSize", t("Grouping", "分组"), ToolSettingValue(v.groupSize.toFloat(), 1f..100f, { it.roundToInt().toString() }, { set(v.copy(groupSize = it.roundToInt())) }))
        disarray("groupDisarray", v.groupDisarrayOn, v.groupDisarray) { on, n -> v.copy(groupDisarrayOn = on, groupDisarray = n) }
        rows += barSetting("$prefix.groupGap", t("Gap", "间隔"), ToolSettingValue(v.groupGap.toFloat(), 0f..100f, { it.roundToInt().toString() }, { set(v.copy(groupGap = it.roundToInt())) }))
    }
    if (speed) rows += barSetting("$prefix.maxLines", t("Maximum number of lines", "最大线数"),
        ToolSettingValue(v.maxLines.toFloat(), 1f..EffectLineValues.MAX_LINES.toFloat(), { it.roundToInt().toString() }, { set(v.copy(maxLines = it.roundToInt())) }))
    // Drawing position.
    rows += pixelSetting("$prefix.length", t("Length", "长度"), v.length, 1f..EffectLineValues.MAX_LENGTH) { set(v.copy(length = it.coerceAtLeast(1f))) }
    disarray("lengthDisarray", v.lengthDisarrayOn, v.lengthDisarray) { on, n -> v.copy(lengthDisarrayOn = on, lengthDisarray = n) }
    rows += switchSetting("$prefix.extend", t("Extend lines", "延长线条"), v.extend) { set(v.copy(extend = it)) }
    val bases = EffectLineBase.entries
    rows += choiceSetting("$prefix.base", t("Reference position", "基准位置"), if (speed) listOf(t("Starting point", "起点"), t("Middle point", "中点"), t("Ending point", "终点"))
        else listOf(t("Inner side", "内侧"), t("Middle point", "中点"), t("Outer side", "外侧")), bases.indexOf(v.base)) { set(v.copy(base = bases[it])) }
    rows += switchSetting("$prefix.startGap", t("Gap from reference position", "偏离基准位置"), v.startGapOn) { set(v.copy(startGapOn = it)) }
    if (v.startGapOn) rows += pixelSetting("$prefix.startGap.value", t("Gap from reference position", "偏离基准位置"), v.startGap, 0f..EffectLineValues.MAX_LENGTH) { set(v.copy(startGap = it)) }
    if (!speed) {
        rows += switchSetting("$prefix.jag", t("Uneven reference position", "基准位置不均"), v.jagOn) { set(v.copy(jagOn = it)) }
        if (v.jagOn) {
            rows += barSetting("$prefix.jagNumber", t("Number", "数量"), ToolSettingValue(v.jagNumber.toFloat(), 3f..360f, { it.roundToInt().toString() }, { set(v.copy(jagNumber = it.roundToInt())) }))
            rows += pixelSetting("$prefix.jagLength", t("Height", "高度"), v.jagLength, 0f..EffectLineValues.MAX_LENGTH) { set(v.copy(jagLength = it)) }
        }
    }
    // Focus lines / Speed lines.
    if (!objectMode) {
        val destinations = EffectLineDestination.entries
        rows += choiceSetting("$prefix.destination", t("Destination layer", "绘制目标"), listOf(t("Draw on editing layer", "在编辑中的图层上绘制"),
            if (speed) t("Always create speed lines layer", "总是创建流线图层") else t("Always create focus lines layer", "总是创建集中线图层"),
            if (speed) t("Draw on speed lines layer", "在流线图层上绘制") else t("Draw on focus lines layer", "在集中线图层上绘制")), destinations.indexOf(v.destination)) {
            set(v.copy(destination = destinations[it]))
        }
        if (v.destination != EffectLineDestination.EDITING_LAYER) rows += switchSetting("$prefix.toning", t("Toning", "网点化"), v.toning) { set(v.copy(toning = it)) }
        rows += switchSetting("$prefix.ruler", if (speed) t("Use parallel line ruler for angle", "角度使用平行线尺规") else t("Use radial line ruler for center", "中心使用放射线尺规"), v.useRuler) {
            set(v.copy(useRuler = it))
        }
    }
    rows += switchSetting("$prefix.curve", t("Make curve", "曲线化"), v.makeCurve) { set(v.copy(makeCurve = it)) }
    if (speed && !objectMode) {
        val curves = app.inkloom.settings.EffectLineCurve.entries
        rows += choiceSetting("$prefix.curveKind", t("Curve", "曲线"), listOf(t("Straight line", "直线"), t("Spline", "样条"), t("Quadratic Bezier", "二次贝塞尔"), t("Cubic Bezier", "三次贝塞尔")), curves.indexOf(v.curve)) {
            set(v.copy(curve = curves[it]))
        }
    }
    if (speed) rows += barSetting("$prefix.angle", t("Angle", "角度"), ToolSettingValue(v.angle, 0f..359f, { "${it.roundToInt()}°" }, { set(v.copy(angle = it.roundToInt().toFloat())) }))
    else {
        rows += switchSetting("$prefix.fill", t("Fill center", "填充中心"), v.fillOn) { set(v.copy(fillOn = it)) }
        if (v.fillOn) rows += percentSetting("$prefix.fillOpacity", t("Fill opacity", "填充不透明度"), v.fillOpacity / 100f, 0f..1f) { set(v.copy(fillOpacity = (it * 100).roundToInt())) }
    }
    if (!objectMode) {
        rows += colorRows("$prefix.line", t("Line color", "线条颜色"), v.lineColor, v.lineUser, language) { type, user -> set(v.copy(lineColor = type, lineUser = user)) }
        if (!speed && v.fillOn) rows += colorRows("$prefix.fillColor", t("Fill color", "填充颜色"), v.fillColor, v.fillUser, language) { type, user -> set(v.copy(fillColor = type, fillUser = user)) }
        if (!speed && !curved) {
            rows += switchSetting("$prefix.fromCenter", t("Start from center", "从中心开始"), v.fromCenter) { set(v.copy(fromCenter = it)) }
            rows += switchSetting("$prefix.aspect", t("Fix aspect ratio", "固定长宽比"), v.aspect) { set(v.copy(aspect = it)) }
        }
    }
    return rows
}

/** CSP's Line color / Fill color: Main color, Sub color or User color, and the user colour. */
private fun colorRows(id: String, label: String, type: EffectLineColor, user: Long, language: UiLanguage, set: (EffectLineColor, Long) -> Unit): List<ToolSetting> {
    val types = EffectLineColor.entries
    val rows = mutableListOf(choiceSetting(id, label, listOf(language.text("Main color", "主色"), language.text("Sub color", "辅色"), language.text("User color", "用户色")),
        types.indexOf(type)) { set(types[it], user) })
    if (type == EffectLineColor.USER) rows += colorSetting("$id.user", label, user.toInt(), language) { set(EffectLineColor.USER, (it.toLong() and 0xFFFFFFL) or 0xFF000000L) }
    return rows
}

/**
 * The Object tool on a focus, speed or flash lines layer, as CSP shows it: Main color (the lines),
 * Sub color (the fill), then the lines' Brush size, Drawing interval and Drawing position.
 */
internal fun effectLineObjectRows(input: ToolSettingsInput, layerId: String, lines: app.inkloom.document.LayerGenerator.EffectLines): List<ToolSetting> {
    val language = input.language
    val base = EffectLineValues.defaults(EffectLineTool.entries.first { it.kind == lines.kind })
    val v = EffectLineBuild.values(lines, base)
    fun commit(next: app.inkloom.document.LayerGenerator.EffectLines) = input.onEffectLines(layerId, next)
    val rows = mutableListOf(colorSetting("object.lines.main", language.text("Main color", "主色"), lines.colorArgb.toInt(), language) {
        commit(lines.copy(colorArgb = (it.toLong() and 0xFFFFFFL) or 0xFF000000L))
    })
    if (lines.kind != EffectLineKind.SPEED) rows += colorSetting("object.lines.sub", language.text("Sub color", "辅色"), lines.fillArgb.toInt(), language) {
        commit(lines.copy(fillArgb = (it.toLong() and 0xFFFFFFL) or 0xFF000000L))
    }
    rows += effectLineValueRows("object.lines", lines.kind, lines.csp?.smooth == true, v, language, objectMode = true) { commit(EffectLineBuild.restyled(lines, it)) }
    return rows
}

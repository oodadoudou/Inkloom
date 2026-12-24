package app.inkloom.ui

import app.inkloom.document.AdvancedFillTarget
import app.inkloom.document.FillSubTool
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FillExtras
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.text

/**
 * The Fill tool's rows beyond AppSettings' own: Include vector path (with Fill up to vector path),
 * Enclose and fill's Target color, what the bucket leaves out, and Refer multiple's target, all five.
 */
internal fun fillExtraSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val extras = CanvasPreferences.decode(s.canvasPreferences).fill
    fun set(next: FillExtras) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(fill = next).encode()) }
    val rows = mutableListOf<ToolSetting>()
    if (s.fillVectorCenterLines) rows += switchSetting("fill.includeVectorPath", language.text("Include vector path", "包含矢量路径"),
        extras.includeVectorPath) { set(extras.copy(includeVectorPath = it)) }
    if (s.fillSubTool == FillSubTool.ENCLOSE_AND_FILL || s.fillSubTool == FillSubTool.ENCLOSE_AND_ERASE) {
        val targets = AdvancedFillTarget.offered(closedArea = true)
        rows += choiceSetting("fill.encloseTarget", language.text("Target color", "对象颜色"), targets.map { advancedFillTargetLabel(it, language) },
            targets.indexOf(extras.encloseTarget).coerceAtLeast(0)) { set(extras.copy(encloseTarget = targets[it])) }
    }
    if (s.fillSubTool == FillSubTool.BUCKET) {
        rows += switchSetting("fill.ignoreFilled", language.text("Ignore filled areas", "忽略已填充的区域"), extras.ignoreFilled) { set(extras.copy(ignoreFilled = it)) }
        rows += switchSetting("fill.throughSelection", language.text("Detect through the selection", "穿透选区进行识别"),
            extras.detectThroughSelection) { set(extras.copy(detectThroughSelection = it)) }
    }
    val refer = ReferenceTarget.entries
    // The bucket picks its source among its sampling rows.
    if (s.fillSubTool != FillSubTool.BUCKET) rows += choiceSetting("fill.reference", language.text("Refer to", "参照"), refer.map { referenceTargetLabel(it, language) },
        refer.indexOf(s.referenceTarget)) { input.change { copy(referenceTarget = refer[it]) } }
    return rows
}

/** The Gradient tool's Anti-aliasing (FillAntiAlias). */
internal fun gradientAntiAliasSetting(input: ToolSettingsInput): ToolSetting {
    val extras = CanvasPreferences.decode(input.settings.canvasPreferences).gradient
    return switchSetting("gradient.antiAlias", input.language.text("Anti-aliasing", "抗锯齿"), extras.antiAlias) { on ->
        input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).let { it.copy(gradient = it.gradient.copy(antiAlias = on)) }.encode()) }
    }
}

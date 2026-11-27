package app.inkloom.ui

import app.inkloom.settings.FillExpansionShape
import app.inkloom.settings.FillTargetMode
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.text

/** The fill tool's settings, in palette order (CSP's Fill Tool property). */
internal fun fillSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val targets = FillTargetMode.entries
    val result = mutableListOf(
        pixelSetting(Ids.FILL_CLOSE_GAP, language.text("Close gap", "闭合间隙"), s.fillCloseGapPixels, 0f..64f) { input.change { copy(fillCloseGapPixels = it) } },
        percentSetting(Ids.FILL_TOLERANCE, language.text("Tolerance", "容差"), s.fillSensitivity, 0f..1f) { input.change { copy(fillSensitivity = it) } },
        pixelSetting(Ids.FILL_AREA_SCALING, language.text("Area scaling", "区域缩放"), s.fillAreaScalingPixels, -64f..64f) { input.change { copy(fillAreaScalingPixels = it) } },
        choiceSetting("fill.target", language.text("Fill target", "填充目标"), targets.map { fillTargetLabel(it, language) }, targets.indexOf(s.fillTargetMode)) {
            input.change { copy(fillTargetMode = targets[it]) }
        },
    )
    if (s.fillTargetMode == FillTargetMode.SPECIFIED_COLOR) result += colorSetting("fill.targetColor", language.text("Target color", "目标颜色"),
        s.fillTargetColor, language) { input.change { copy(fillTargetColor = it) } }
    result += switchSetting("fill.antiAlias", language.text("Anti-aliasing", "抗锯齿"), s.fillAntiAlias) { input.change { copy(fillAntiAlias = it) } }
    result += blendSetting("fill.blend", s.fillBlendMode, language) { input.change { copy(fillBlendMode = it) } }
    if (s.fillAreaScalingPixels != 0f) {
        val shapes = FillExpansionShape.entries
        result += choiceSetting("fill.corners", language.text("Scaling corners", "扩张边角"),
            shapes.map { if (it == FillExpansionShape.ROUND) language.text("Round", "圆形") else language.text("Rectangle", "矩形") },
            shapes.indexOf(s.fillExpansionShape)) { input.change { copy(fillExpansionShape = shapes[it]) } }
    }
    result += switchSetting("fill.vectorCenter", language.text("Vector center line", "矢量中心线"), s.fillVectorCenterLines) { input.change { copy(fillVectorCenterLines = it) } }
    return result
}

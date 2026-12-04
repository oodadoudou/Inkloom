package app.inkloom.ui

import app.inkloom.document.CorrectLineMode
import app.inkloom.settings.ControlPointOperation
import app.inkloom.settings.LineWidthProcess
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.VectorEditOptions
import app.inkloom.settings.text

/** Correct line's settings for its sub tool, as CSP's Tool property: the process, then its strength and options. */
internal fun correctLineSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val options = VectorEditOptions.decode(s.vectorEditOptions)
    fun change(update: VectorEditOptions.() -> VectorEditOptions) = input.change { copy(vectorEditOptions = options.update().encode()) }
    val strengthLabel = if (s.correctLineMode == CorrectLineMode.PINCH) language.text("Pinch level", "收束程度") else language.text("Correction strength", "修正强度")
    val strength = percentSetting(Ids.CORRECT_STRENGTH, strengthLabel, s.correctLineAmount, 0f..1f) { input.change { copy(correctLineAmount = it.coerceIn(0f, 1f)) } }
    return when (s.correctLineMode) {
        CorrectLineMode.CONTROL_POINTS -> {
            val operations = ControlPointOperation.entries
            listOf(choiceSetting("correct.point", language.text("Process", "处理"), operations.map {
                when (it) {
                    ControlPointOperation.MOVE -> language.text("Move control point", "移动控制点")
                    ControlPointOperation.ADD -> language.text("Add control point", "追加控制点")
                    ControlPointOperation.DELETE -> language.text("Delete control point", "删除控制点")
                    ControlPointOperation.SWITCH_CORNER -> language.text("Switch corner", "切换边角")
                    ControlPointOperation.WIDTH -> language.text("Adjust line width", "调整线宽")
                    ControlPointOperation.OPACITY -> language.text("Adjust opacity", "调整不透明度")
                    ControlPointOperation.SPLIT -> language.text("Cut line", "切断线条")
                }
            }, operations.indexOf(options.controlPoint)) { index -> change { copy(controlPoint = operations[index]) } })
        }
        CorrectLineMode.ADJUST_WIDTH -> {
            val processes = LineWidthProcess.entries
            listOf(
                choiceSetting("correct.width", language.text("Process", "处理"), processes.map {
                    when (it) {
                        LineWidthProcess.THICKEN -> language.text("Thicken", "加粗")
                        LineWidthProcess.NARROW -> language.text("Narrow", "变细")
                        LineWidthProcess.SCALE_UP -> language.text("Scale up", "按比例放大")
                        LineWidthProcess.SCALE_DOWN -> language.text("Scale down", "按比例缩小")
                        LineWidthProcess.FIX -> language.text("Fix width", "固定宽度")
                    }
                }, processes.indexOf(options.widthProcess)) { index -> change { copy(widthProcess = processes[index]) } },
                strength,
                switchSetting("correct.whole", language.text("Process whole line", "处理整条线"), options.wholeLine) { on -> change { copy(wholeLine = on) } },
            )
        }
        // CSP's Remove dust sub tool: drag over an area; specks up to Dust size there are replaced by the Mode.
        CorrectLineMode.REMOVE_DUST -> {
            val modes = app.inkloom.engine.v5.tools.DustMode.entries
            listOf(
                choiceSetting("correct.dustMode", language.text("Mode", "模式"), modes.map { dustModeLabel(it, language) }, modes.indexOf(options.dustMode)) { index ->
                    change { copy(dustMode = modes[index]) }
                },
                pixelSetting("correct.dustSize", language.text("Dust size", "尘埃大小"), options.dustSize.toFloat(),
                    1f..app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE.toFloat()) { value -> change { copy(dustSize = value.toInt()) } },
            ) + dustAreaRows(input)
        }
        // CSP's Select dust sub tool: drag over an area; dust or gaps there become the selection.
        CorrectLineMode.SELECT_DUST -> listOf(
            choiceSetting("correct.dustSelect", language.text("Mode", "模式"), listOf(language.text("Select dust on transparency", "选择透明中的尘埃"),
                language.text("Select dust on white background", "选择白色背景中的尘埃"), language.text("Select transparent gaps", "选择透明间隙")),
                options.dustSelect) { index -> change { copy(dustSelect = index) } },
            pixelSetting("correct.dustSize", language.text("Dust size", "尘埃大小"), options.dustSize.toFloat(),
                1f..app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE.toFloat()) { value -> change { copy(dustSize = value.toInt()) } },
        ) + dustAreaRows(input)
        CorrectLineMode.PINCH -> listOf(
            strength,
            percentSetting("correct.range", language.text("Effect range", "效果范围"), options.pinchRange, .05f..1f) { value -> change { copy(pinchRange = value) } },
            switchSetting("correct.fixEnd", language.text("Fix end", "固定端点"), options.pinchFixEnd) { on -> change { copy(pinchFixEnd = on) } },
        )
        CorrectLineMode.SIMPLIFY -> listOf(
            strength,
            switchSetting("correct.smoothCorner", language.text("Smooth corner", "平滑边角"), options.simplifySmoothCorner) { on -> change { copy(simplifySmoothCorner = on) } },
            switchSetting("correct.convertCurve", language.text("Convert curve", "转换为曲线"), options.simplifyConvertCurve) { on -> change { copy(simplifyConvertCurve = on) } },
            switchSetting("correct.deleteShort", language.text("Delete short lines", "删除短线"), options.simplifyDeleteShort) { on -> change { copy(simplifyDeleteShort = on) } },
        )
        else -> listOf(strength)
    }
}

/** CSP's Remove dust modes, as the filter names them. */
internal fun dustModeLabel(mode: app.inkloom.engine.v5.tools.DustMode, language: app.inkloom.settings.UiLanguage): String = when (mode) {
    app.inkloom.engine.v5.tools.DustMode.TRANSPARENCY -> language.text("Remove dust from transparency", "从透明中消除尘埃")
    app.inkloom.engine.v5.tools.DustMode.WHITE_BACKGROUND -> language.text("Remove dust from white background", "从白色背景中消除尘埃")
    app.inkloom.engine.v5.tools.DustMode.SURROUNDING -> language.text("Fill transparent gaps with surrounding color", "用周围颜色填充透明间隙")
    app.inkloom.engine.v5.tools.DustMode.FOREGROUND -> language.text("Fill transparent gaps with foreground color", "用描绘色填充透明间隙")
}

/** The dust tools' area is dragged as a figure: CSP's Start from center and Aspect type. */
private fun dustAreaRows(input: ToolSettingsInput) =
    figureInputSettings(app.inkloom.settings.FigureInputTool.DUST, input, setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT))

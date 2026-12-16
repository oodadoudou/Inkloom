package app.inkloom.ui

import app.inkloom.document.CorrectLineMode
import app.inkloom.settings.ControlPointOperation
import app.inkloom.settings.LineWidthProcess
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.VectorEditOptions
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** Correct line's settings for its sub tool, as the Tool property: the process, then its strength and options. */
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
            }, operations.indexOf(options.controlPoint)) { index -> change { copy(controlPoint = operations[index]) } }) + allLayersRow(options, language, ::change)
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
                widthValueRow(options, language, ::change),
                sizeSetting(input),
                switchSetting("correct.whole", language.text("Process whole line", "处理整条线"), options.wholeLine) { on -> change { copy(wholeLine = on) } },
                switchSetting("correct.widthPoints", language.text("Add control points", "追加控制点"), options.widthAddPoints) { on -> change { copy(widthAddPoints = on) } },
            ) + allLayersRow(options, language, ::change)
        }
        // Remove dust sub tool: drag over an area; specks up to Dust size there are replaced by the Mode.
        CorrectLineMode.REMOVE_DUST -> {
            val modes = app.inkloom.engine.v5.tools.DustMode.entries
            listOf(
                choiceSetting("correct.dustMode", language.text("Mode", "模式"), modes.map { dustModeLabel(it, language) }, modes.indexOf(options.dustMode)) { index ->
                    change { copy(dustMode = modes[index]) }
                },
                pixelSetting("correct.dustSize", language.text("Dust size", "尘埃大小"), options.dustSize.toFloat(),
                    1f..app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE.toFloat()) { value -> change { copy(dustSize = value.toInt()) } },
                dustReferRow(options, language, ::change),
            ) + dustAreaRows(input, options, ::change)
        }
        // Select dust sub tool: drag over an area; dust or gaps there become the selection.
        CorrectLineMode.SELECT_DUST -> listOf(
            choiceSetting("correct.dustSelect", language.text("Mode", "模式"), listOf(language.text("Select dust on transparency", "选择透明中的尘埃"),
                language.text("Select dust on white background", "选择白色背景中的尘埃"), language.text("Select transparent gaps", "选择透明间隙")),
                options.dustSelect) { index -> change { copy(dustSelect = index) } },
            choiceSetting("correct.dustCreate", language.text("Selection", "选择范围"), listOf(language.text("New selection", "新建选择范围"),
                language.text("Add to selection", "添加选择范围"), language.text("Remove from selection", "删除选择范围")),
                app.inkloom.settings.DustSelectCreate.entries.indexOf(options.dustSelectCreate)) { index ->
                change { copy(dustSelectCreate = app.inkloom.settings.DustSelectCreate.entries[index]) } },
            pixelSetting("correct.dustSize", language.text("Dust size", "尘埃大小"), options.dustSize.toFloat(),
                1f..app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE.toFloat()) { value -> change { copy(dustSize = value.toInt()) } },
            dustReferRow(options, language, ::change),
        ) + dustAreaRows(input, options, ::change)
        CorrectLineMode.PINCH -> {
            val ends = app.inkloom.settings.PinchEnds.entries
            listOf(
                strength,
                switchSetting("correct.pinchPressure", language.text("Pressure on pinch level", "收束程度受笔压影响"), options.pinchPressure) { on -> change { copy(pinchPressure = on) } },
                pixelSetting("correct.pinchArea", language.text("Effect range", "效果范围"), options.pinchArea, 1f..500f) { value -> change { copy(pinchArea = value) } },
                choiceSetting("correct.pinchEnds", language.text("Ends", "端点"), ends.map {
                    when (it) {
                        app.inkloom.settings.PinchEnds.FIX_BOTH -> language.text("Fix both ends", "固定两端")
                        app.inkloom.settings.PinchEnds.FIX_ONE -> language.text("Fix one end", "固定一端")
                        app.inkloom.settings.PinchEnds.FREE -> language.text("Free ends", "不固定端点")
                    }
                }, ends.indexOf(options.pinchEnds)) { index -> change { copy(pinchEnds = ends[index]) } },
                switchSetting("correct.pinchAdd", language.text("Add control points", "追加控制点"), options.pinchAddPoints) { on -> change { copy(pinchAddPoints = on) } },
                switchSetting("correct.pinchConnect", language.text("Connect lines", "连接线条"), options.pinchConnect) { on -> change { copy(pinchConnect = on) } },
            ) + allLayersRow(options, language, ::change)
        }
        CorrectLineMode.SIMPLIFY -> listOfNotNull(
            sizeSetting(input),
            strength,
            switchSetting("correct.wholeSimplify", language.text("Process whole line", "处理整条线"), options.simplifyWholeLine) { on -> change { copy(simplifyWholeLine = on) } },
            switchSetting("correct.smoothCorner", language.text("Smooth corner", "平滑边角"), options.simplifySmoothCorner) { on -> change { copy(simplifySmoothCorner = on) } },
            switchSetting("correct.convertCurve", language.text("Convert curve", "转换为曲线"), options.simplifyConvertCurve) { on -> change { copy(simplifyConvertCurve = on) } },
            switchSetting("correct.deleteShort", language.text("Delete short lines", "删除短线"), options.simplifyDeleteShort) { on -> change { copy(simplifyDeleteShort = on) } },
            if (options.simplifyDeleteShort) pixelSetting("correct.shortLength", language.text("Length", "长度"), options.deleteShortLength, 1f..200f) { value ->
                change { copy(deleteShortLength = value) } } else null,
        ) + allLayersRow(options, language, ::change)
        CorrectLineMode.CONNECT -> listOf(
            sizeSetting(input),
            percentSetting(Ids.CORRECT_STRENGTH, language.text("Connection level", "连接程度"), s.correctLineAmount, 0f..1f) { input.change { copy(correctLineAmount = it.coerceIn(0f, 1f)) } },
            switchSetting("correct.different", language.text("Connect different lines", "连接不同的线"), options.connectDifferent) { on -> change { copy(connectDifferent = on) } },
        ) + allLayersRow(options, language, ::change)
        CorrectLineMode.REDRAW_LINE -> listOf(sizeSetting(input)) + redrawRows(options, language, ::change) +
            strokeInputSettings(app.inkloom.settings.StrokeInputTool.REDRAW, input) + allLayersRow(options, language, ::change)
        CorrectLineMode.REDRAW_WIDTH -> listOf(sizeSetting(input)) +
            strokeInputSettings(app.inkloom.settings.StrokeInputTool.REDRAW, input) + allLayersRow(options, language, ::change)
        CorrectLineMode.SMOOTH -> listOf(sizeSetting(input), strength) + allLayersRow(options, language, ::change)
        // Pressure has no settings of its own: how far the pen moves sets it. Change width uses the size as the new width.
        CorrectLineMode.PRESSURE -> allLayersRow(options, language, ::change)
        CorrectLineMode.CHANGE_WIDTH, CorrectLineMode.CHANGE_COLOR -> listOf(sizeSetting(input)) + allLayersRow(options, language, ::change)
    }
}

/** Remove dust and Select dust: Refer other layers. */
private fun dustReferRow(options: VectorEditOptions, language: app.inkloom.settings.UiLanguage, change: (VectorEditOptions.() -> VectorEditOptions) -> Unit) =
    switchSetting("correct.dustOthers", language.text("Refer other layers", "参照其他图层"), options.dustReferOthers) { on -> change { copy(dustReferOthers = on) } }

/** Redraw vector line: Fix end, Connect lines and Simplify. */
private fun redrawRows(options: VectorEditOptions, language: app.inkloom.settings.UiLanguage, change: (VectorEditOptions.() -> VectorEditOptions) -> Unit): List<ToolSetting> {
    val ends = app.inkloom.settings.PinchEnds.entries
    return listOfNotNull(
        choiceSetting("correct.redrawEnds", language.text("Fix end", "固定端点"), ends.map {
            when (it) {
                app.inkloom.settings.PinchEnds.FIX_BOTH -> language.text("Fix both ends", "固定两端")
                app.inkloom.settings.PinchEnds.FIX_ONE -> language.text("Fix either end", "固定一端")
                app.inkloom.settings.PinchEnds.FREE -> language.text("Free both ends", "不固定端点")
            }
        }, ends.indexOf(options.redrawEnds)) { index -> change { copy(redrawEnds = ends[index]) } },
        switchSetting("correct.redrawConnect", language.text("Connect lines", "连接线条"), options.redrawConnect) { on -> change { copy(redrawConnect = on) } },
        switchSetting("correct.redrawSimplify", language.text("Simplify", "简化"), options.redrawSimplify) { on -> change { copy(redrawSimplify = on) } },
        if (options.redrawSimplify) barSetting("correct.redrawLevel", language.text("Level", "程度"), ToolSettingValue(options.redrawSimplifyLevel.toFloat(), 1f..100f,
            { it.roundToInt().toString() }, { v -> change { copy(redrawSimplifyLevel = v.roundToInt().coerceIn(1, 100)) } })) else null,
    )
}

/** Work on all layers (VectorAllLayer). */
private fun allLayersRow(options: VectorEditOptions, language: app.inkloom.settings.UiLanguage, change: (VectorEditOptions.() -> VectorEditOptions) -> Unit) =
    listOf(switchSetting("correct.allLayers", language.text("Work on all layers", "作用于所有图层"), options.allLayers) { on -> change { copy(allLayers = on) } })

/** Adjust line width's value for its process: pixels, or a factor for Scale up / down. */
private fun widthValueRow(options: VectorEditOptions, language: app.inkloom.settings.UiLanguage, change: (VectorEditOptions.() -> VectorEditOptions) -> Unit): ToolSetting {
    fun factor(id: String, value: Float, range: ClosedFloatingPointRange<Float>, set: VectorEditOptions.(Float) -> VectorEditOptions) =
        barSetting(id, language.text("Scale", "倍率"), ToolSettingValue(value.coerceIn(range), range, { String.format(java.util.Locale.ROOT, "%.2f", it) },
            { v -> change { set((v * 100f).roundToInt() / 100f) } }))
    return when (options.widthProcess) {
        LineWidthProcess.THICKEN -> pixelSetting("correct.widthAdd", language.text("Width", "宽度"), options.widthAdd, 1f..100f) { v -> change { copy(widthAdd = v) } }
        LineWidthProcess.NARROW -> pixelSetting("correct.widthSubtract", language.text("Width", "宽度"), options.widthSubtract, 1f..100f) { v -> change { copy(widthSubtract = v) } }
        LineWidthProcess.SCALE_UP -> factor("correct.widthMultiply", options.widthMultiply, 1.01f..10f) { copy(widthMultiply = it) }
        LineWidthProcess.SCALE_DOWN -> factor("correct.widthDivide", options.widthDivide, .1f..0.99f) { copy(widthDivide = it) }
        LineWidthProcess.FIX -> pixelSetting("correct.widthConstant", language.text("Width", "宽度"), options.widthConstant, 1f..200f) { v -> change { copy(widthConstant = v) } }
    }
}

/** Remove dust modes, as the filter names them. */
internal fun dustModeLabel(mode: app.inkloom.engine.v5.tools.DustMode, language: app.inkloom.settings.UiLanguage): String = when (mode) {
    app.inkloom.engine.v5.tools.DustMode.TRANSPARENCY -> language.text("Remove dust from transparency", "从透明中消除尘埃")
    app.inkloom.engine.v5.tools.DustMode.WHITE_BACKGROUND -> language.text("Remove dust from white background", "从白色背景中消除尘埃")
    app.inkloom.engine.v5.tools.DustMode.SURROUNDING -> language.text("Fill transparent gaps with surrounding color", "用周围颜色填充透明间隙")
    app.inkloom.engine.v5.tools.DustMode.FOREGROUND -> language.text("Fill transparent gaps with foreground color", "用描绘色填充透明间隙")
}

/** The dust tools' area: a figure (Start from center and Aspect type), a lasso, or a pen with its size and correction. */
private fun dustAreaRows(input: ToolSettingsInput, options: VectorEditOptions, change: (VectorEditOptions.() -> VectorEditOptions) -> Unit): List<ToolSetting> {
    val language = input.language
    val kinds = app.inkloom.settings.DustAreaKind.entries
    val kind = choiceSetting("correct.dustArea", language.text("Area", "范围"), listOf(language.text("Figure", "图形"), language.text("Lasso", "套索"), language.text("Pen", "画笔")),
        kinds.indexOf(options.dustArea)) { index -> change { copy(dustArea = kinds[index]) } }
    return listOf(kind) + when (options.dustArea) {
        app.inkloom.settings.DustAreaKind.FIGURE -> figureInputSettings(app.inkloom.settings.FigureInputTool.DUST, input, setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT, FigureInputRow.ADJUST_ANGLE))
        app.inkloom.settings.DustAreaKind.LASSO -> emptyList()
        app.inkloom.settings.DustAreaKind.PEN -> listOf(sizeSetting(input)) + strokeInputSettings(app.inkloom.settings.StrokeInputTool.DUST_PEN, input)
    }
}

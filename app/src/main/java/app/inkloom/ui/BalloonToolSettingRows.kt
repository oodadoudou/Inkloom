package app.inkloom.ui

import app.inkloom.settings.BalloonColorSource
import app.inkloom.settings.BalloonInsert
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.BalloonLineFill
import app.inkloom.settings.BalloonTailBend
import app.inkloom.settings.BalloonTool
import app.inkloom.settings.BalloonToolSettings
import app.inkloom.settings.text

/** The balloon tools' Tool property, as CSP lists it: Create balloon for the balloons, Balloon tail for the tail. */
internal fun balloonSettings(input: ToolSettingsInput): List<ToolSetting> {
    val b = input.settings.balloonTool
    val language = input.language
    fun set(update: BalloonToolSettings.() -> BalloonToolSettings) = input.change { copy(balloonTool = balloonTool.update().normalized()) }
    val tail = b.tool?.tail == true
    val round = b.tool == BalloonTool.ROUND_TAIL
    val bends = BalloonTailBend.entries
    val tailRows = listOf(
        choiceSetting("balloon.tailType", language.text("Tail", "尾巴类型"),
            listOf(language.text("Normal", "普通"), language.text("Rounded", "圆形")), if (b.tailRounded(b.tool)) 1 else 0) { i ->
            set { if (round) copy(roundTailRounded = i == 1) else copy(tailRounded = i == 1) }
        },
        choiceSetting("balloon.tailBend", language.text("How to bend", "弯曲方法"), bends.map {
            when (it) {
                BalloonTailBend.STRAIGHT -> language.text("Straight line", "直线")
                BalloonTailBend.POLYLINE -> language.text("Polyline", "折线")
                BalloonTailBend.SPLINE -> language.text("Spline", "样条")
            }
        }, bends.indexOf(b.tailBend)) { i -> set { copy(tailBend = bends[i]) } },
        pixelSetting("balloon.tailWidth", language.text("Width of tail", "尾巴宽度"), b.tailWidth(b.tool), 1f..BalloonToolSettings.MAX_TAIL) {
            set { if (round) copy(roundTailWidthPx = it) else copy(tailWidthPx = it) }
        },
    )
    if (tail) return tailRows + strokeInputSettings(app.inkloom.settings.StrokeInputTool.BALLOON_PEN, input)
    val modes = BalloonLineFill.entries
    val sources = BalloonColorSource.entries
    fun sourceNames() = listOf(language.text("Main", "主色"), language.text("Sub", "副色"), language.text("User", "用户色"))
    val rows = mutableListOf(
        pixelSetting("balloon.lineWidth", language.text("Brush size", "笔刷尺寸"), b.lineWidth, 0f..BalloonToolSettings.MAX_LINE) { set { copy(lineWidth = it) } },
        choiceSetting("balloon.lineFill", language.text("Line/Fill", "线/填充"), modes.map {
            when (it) {
                BalloonLineFill.FILL -> language.text("Fill", "填充")
                BalloonLineFill.LINE -> language.text("Line", "线")
                BalloonLineFill.BOTH -> language.text("Line and fill", "线和填充")
            }
        }, modes.indexOf(b.lineFill)) { i -> set { copy(lineFill = modes[i]) } },
    )
    if (b.lineFill == BalloonLineFill.BOTH) {
        rows += choiceSetting("balloon.lineColor", language.text("Line color", "线条颜色"), sourceNames(), sources.indexOf(b.lineColor)) { i -> set { copy(lineColor = sources[i]) } }
        if (b.lineColor == BalloonColorSource.USER) rows += colorSetting("balloon.lineUser", language.text("Line color", "线条颜色"), b.lineUserArgb.toInt(), language) {
            set { copy(lineUserArgb = it.toLong() and 0xFFFFFFFFL) }
        }
        rows += choiceSetting("balloon.fillColor", language.text("Fill color", "填充颜色"), sourceNames(), sources.indexOf(b.fillColor)) { i -> set { copy(fillColor = sources[i]) } }
        if (b.fillColor == BalloonColorSource.USER) rows += colorSetting("balloon.fillUser", language.text("Fill color", "填充颜色"), b.fillUserArgb.toInt(), language) {
            set { copy(fillUserArgb = it.toLong() and 0xFFFFFFFFL) }
        }
        rows += percentSetting("balloon.fillOpacity", language.text("Fill opacity", "填充不透明度"), b.fillOpacity, 0f..1f) { set { copy(fillOpacity = it) } }
    }
    val inserts = BalloonInsert.entries
    rows += choiceSetting("balloon.insert", language.text("How to add", "追加方法"), inserts.map {
        when (it) {
            BalloonInsert.NEW_LAYER -> language.text("Create new layer", "新建图层")
            BalloonInsert.SELECTED_LAYER -> language.text("Add to selected layer", "添加到所选图层")
        }
    }, inserts.indexOf(b.insert)) { i -> set { copy(insert = inserts[i]) } }
    rows += switchSetting("balloon.toning", language.text("Toning", "网点化"), b.toning) { set { copy(toning = it) } }
    rows += ToolSetting("balloon.antiAlias", language.text("Anti-aliasing", "抗锯齿")) { modifier -> AntiAliasRow(b.antiAlias, { v -> set { copy(antiAlias = v) } }, modifier) }
    rows += switchSetting("balloon.combineText", language.text("Combine with text", "与文字合并"), b.combineText) { set { copy(combineText = it) } }
    rows += shapeRows(input, b, language, ::set)
    return rows
}

/** The figure rows of each balloon sub tool: box balloons, the curve balloon's Curve, the balloon pen's stroke. */
private fun shapeRows(input: ToolSettingsInput, b: BalloonToolSettings, language: app.inkloom.settings.UiLanguage,
                      set: (BalloonToolSettings.() -> BalloonToolSettings) -> Unit): List<ToolSetting> {
    val rows = mutableListOf<ToolSetting>()
    val tool = b.tool
    if (tool == BalloonTool.ROUNDED || tool == BalloonTool.ROUGH_ROUNDED || tool == BalloonTool.RECTANGLE) {
        val value = if (tool != BalloonTool.RECTANGLE) b.roundedCorner else b.rectangleCorner
        rows += percentSetting("balloon.corner", language.text("Roundness of corner", "角的圆度"), value, 0f..1f) {
            set { if (tool != BalloonTool.RECTANGLE) copy(roundedCorner = it) else copy(rectangleCorner = it) }
        }
    }
    when {
        tool?.box == true -> rows += figureInputSettings(app.inkloom.settings.FigureInputTool.BALLOON, input,
            setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT, FigureInputRow.ADJUST_ANGLE))
        tool == BalloonTool.CURVE -> {
            val curves = PolylineCurve.entries
            rows += choiceSetting("balloon.curve", language.text("Curve", "曲线"), curves.map {
                when (it) {
                    PolylineCurve.STRAIGHT -> language.text("Straight line", "直线")
                    PolylineCurve.SPLINE -> language.text("Spline", "样条")
                    PolylineCurve.QUADRATIC -> language.text("Quadratic Bezier", "二次贝塞尔")
                    PolylineCurve.CUBIC -> language.text("Cubic Bezier", "三次贝塞尔")
                }
            }, curves.indexOf(b.curve)) { i -> set { copy(curve = curves[i]) } }
            rows += figureInputSettings(app.inkloom.settings.FigureInputTool.BALLOON, input, setOf(FigureInputRow.LINE_SNAP))
        }
        tool == BalloonTool.PEN -> rows += strokeInputSettings(app.inkloom.settings.StrokeInputTool.BALLOON_PEN, input)
    }
    return rows
}

package app.inkloom.ui

import app.inkloom.settings.BalloonColorSource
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
    val tail = b.tool == BalloonTool.TAIL
    val bends = BalloonTailBend.entries
    val tailRows = listOf(
        choiceSetting("balloon.tailType", language.text("Tail", "尾巴类型"),
            listOf(language.text("Normal", "普通"), language.text("Rounded", "圆形")), if (b.tailRounded) 1 else 0) { i -> set { copy(tailRounded = i == 1) } },
        choiceSetting("balloon.tailBend", language.text("How to bend", "弯曲方法"), bends.map {
            when (it) {
                BalloonTailBend.STRAIGHT -> language.text("Straight line", "直线")
                BalloonTailBend.POLYLINE -> language.text("Polyline", "折线")
                BalloonTailBend.SPLINE -> language.text("Spline", "样条")
            }
        }, bends.indexOf(b.tailBend)) { i -> set { copy(tailBend = bends[i]) } },
        percentSetting("balloon.tailWidth", language.text("Width of tail", "尾巴宽度"), b.tailWidth, .02f..0.8f) { set { copy(tailWidth = it) } },
    )
    if (tail) return tailRows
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
    rows += switchSetting("balloon.combineText", language.text("Combine with text", "与文字合并"), b.combineText) { set { copy(combineText = it) } }
    // CSP's Figure and Shape operation for the ellipse balloon, Continuous curve's Snap angle for the curve balloon.
    when (b.tool) {
        BalloonTool.ELLIPSE -> rows += figureInputSettings(app.inkloom.settings.FigureInputTool.BALLOON, input, setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT))
        BalloonTool.CURVE -> rows += figureInputSettings(app.inkloom.settings.FigureInputTool.BALLOON, input, setOf(FigureInputRow.LINE_SNAP))
        BalloonTool.PEN, BalloonTool.TAIL -> rows += strokeInputSettings(app.inkloom.settings.StrokeInputTool.BALLOON_PEN, input)
        else -> Unit
    }
    return rows
}

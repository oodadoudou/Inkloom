package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.StrokeInput
import app.inkloom.settings.StrokeInputTool
import app.inkloom.settings.strokeInput
import app.inkloom.settings.text
import app.inkloom.settings.withStrokeInput
import kotlin.math.roundToInt

/**
 * CSP's Correction rows for [tool]: Stabilization with Adjust by speed, Post correction with its
 * level, Adjust by speed, Adjust by display scale and Bezier curve, and Sharpen corners.
 */
internal fun strokeInputSettings(tool: StrokeInputTool, input: ToolSettingsInput, postCorrection: Boolean = true): List<ToolSetting> {
    val language = input.language
    val s = CanvasPreferences.decode(input.settings.canvasPreferences).strokeInput(tool)
    val prefix = "strokeInput.${tool.name.lowercase()}"
    fun set(next: StrokeInput) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).withStrokeInput(tool, next).encode()) }
    fun level(id: String, label: String, value: Int, onValue: (Int) -> Unit) = barSetting(id, label,
        ToolSettingValue(value.toFloat(), 0f..StrokeInput.MAX.toFloat(), { "${it.roundToInt()}" }, { onValue(it.roundToInt()) }))
    val bySpeed = language.text("Adjust by speed", "根据速度调整")
    val rows = mutableListOf(
        level("$prefix.stabilization", language.text("Stabilization", "防抖"), s.stabilization) { set(s.copy(stabilization = it)) },
        switchSetting("$prefix.stabilizationBySpeed", bySpeed, s.stabilizationBySpeed) { set(s.copy(stabilizationBySpeed = it)) },
    )
    if (!postCorrection) return rows
    rows += switchSetting("$prefix.postCorrection", language.text("Post correction", "后期修正"), s.postCorrection) { set(s.copy(postCorrection = it)) }
    if (s.postCorrection) rows += listOf(
        level("$prefix.postCorrectionLevel", language.text("Correction", "修正"), s.postCorrectionLevel) { set(s.copy(postCorrectionLevel = it)) },
        switchSetting("$prefix.postCorrectionBySpeed", bySpeed, s.postCorrectionBySpeed) { set(s.copy(postCorrectionBySpeed = it)) },
        switchSetting("$prefix.postCorrectionByScale", language.text("Adjust by display scale", "根据显示倍率调整"), s.postCorrectionByScale) {
            set(s.copy(postCorrectionByScale = it))
        },
        switchSetting("$prefix.postCorrectionBezier", language.text("Bezier curve", "贝塞尔曲线"), s.postCorrectionBezier) { set(s.copy(postCorrectionBezier = it)) },
        switchSetting("$prefix.sharpenCorners", language.text("Sharpen corners", "锐化边角"), s.sharpenCorners) { set(s.copy(sharpenCorners = it)) },
    )
    return rows
}

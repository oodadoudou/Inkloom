package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.LassoMagnet
import app.inkloom.settings.LassoMagnetTool
import app.inkloom.settings.lassoMagnet
import app.inkloom.settings.text
import app.inkloom.settings.withLassoMagnet
import kotlin.math.roundToInt

/** CSP's Lasso rows for [tool]: Magnetic lasso with its strength, and Snap to vector paths. */
internal fun lassoMagnetSettings(tool: LassoMagnetTool, input: ToolSettingsInput): List<ToolSetting> {
    val language = input.language
    val m = CanvasPreferences.decode(input.settings.canvasPreferences).lassoMagnet(tool)
    val prefix = "lassoMagnet.${tool.name.lowercase()}"
    fun set(next: LassoMagnet) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).withLassoMagnet(tool, next).encode()) }
    val rows = mutableListOf(switchSetting("$prefix.on", language.text("Magnetic lasso", "磁性套索"), m.on) { set(m.copy(on = it)) })
    if (m.on) rows += barSetting("$prefix.strength", language.text("Magnet strength", "磁性强度"),
        ToolSettingValue(m.strength, 0f..LassoMagnet.MAX_STRENGTH, { "${it.roundToInt()}" }, { set(m.copy(strength = it.roundToInt().toFloat())) }))
    if (m.on) rows += choiceSetting("$prefix.target", language.text("Magnet settings", "磁铁设置"),
        listOf(language.text("All", "全部"), language.text("Freehand", "手绘"), language.text("Polyline", "折线")), m.target.ordinal) {
        set(m.copy(target = app.inkloom.settings.LassoMagnetTarget.entries[it]))
    }
    rows += switchSetting("$prefix.vectorPaths", language.text("Snap to vector paths", "吸附到矢量路径"), m.vectorPaths) { set(m.copy(vectorPaths = it)) }
    return rows
}

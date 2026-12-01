package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text

/**
 * The vector magnet in the pen's tool properties on a vector layer: on or off, strength, whole line.
 * With a sub tool, on/off and strength are the sub tool's own (CSP), so only Whole line is here.
 */
@Composable
internal fun VectorMagnetProperties(settings: AppSettings, onSettings: (AppSettings) -> Unit, subTool: Boolean = false) {
    val language = settings.language
    if (subTool) {
        WorkspacePropertySwitch(language.text("Whole line", "整条线"), settings.vectorMagnetWholeLine) { onSettings(settings.copy(vectorMagnetWholeLine = it)) }
        return
    }
    WorkspacePropertySwitch(language.text("Vector magnet", "矢量吸附"), settings.vectorMagnet) { onSettings(settings.copy(vectorMagnet = it)) }
    if (!settings.vectorMagnet) return
    WorkspacePropertySlider(language.text("Strength", "强度"), "${(settings.vectorMagnetStrength * 100).toInt()}%",
        settings.vectorMagnetStrength, 0f..1f, { onSettings(settings.copy(vectorMagnetStrength = it.coerceIn(0f, 1f))) })
    WorkspacePropertySwitch(language.text("Whole line", "整条线"), settings.vectorMagnetWholeLine) {
        onSettings(settings.copy(vectorMagnetWholeLine = it))
    }
}

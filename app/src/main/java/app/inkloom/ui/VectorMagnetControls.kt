package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text

/** The vector magnet in the pen's tool properties on a vector layer: on or off, strength, whole line. */
@Composable
internal fun VectorMagnetProperties(settings: AppSettings, onSettings: (AppSettings) -> Unit) {
    val language = settings.language
    WorkspacePropertySwitch(language.text("Vector magnet", "矢量吸附"), settings.vectorMagnet) { onSettings(settings.copy(vectorMagnet = it)) }
    if (!settings.vectorMagnet) return
    WorkspacePropertySlider(language.text("Strength", "强度"), "${(settings.vectorMagnetStrength * 100).toInt()}%",
        settings.vectorMagnetStrength, 0f..1f, { onSettings(settings.copy(vectorMagnetStrength = it.coerceIn(0f, 1f))) })
    WorkspacePropertySwitch(language.text("Whole line", "整条线"), settings.vectorMagnetWholeLine) {
        onSettings(settings.copy(vectorMagnetWholeLine = it))
    }
}

/** The vector magnet's toggle in the pen's context bar on a vector layer. */
@Composable
internal fun VectorMagnetToggle(settings: AppSettings, onSettings: (AppSettings) -> Unit) {
    ProcreateTopButton(InkloomIcons.Magnet, tr("Vector magnet", "矢量吸附"), selected = settings.vectorMagnet,
        onClick = { onSettings(settings.copy(vectorMagnet = !settings.vectorMagnet)) })
}

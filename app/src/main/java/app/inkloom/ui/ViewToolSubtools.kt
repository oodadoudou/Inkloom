package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ViewToolKind
import app.inkloom.settings.text
import app.inkloom.ui.theme.Paper

/** The picked view tool's sub tools, where CSP gives it more than one: Zoom in and Zoom out. Null otherwise. */
internal fun viewToolSubtools(kind: ViewToolKind?, settings: AppSettings, onSettings: (AppSettings) -> Unit): List<ToolSubtool>? {
    if (kind != ViewToolKind.ZOOM) return null
    val prefs = CanvasPreferences.decode(settings.canvasPreferences)
    val language = settings.language
    return listOf(false, true).map { out ->
        ToolSubtool(if (out) "ZOOM_OUT" else "ZOOM_IN", if (out) InkloomIcons.ZoomOutTool else InkloomIcons.ZoomTool,
            if (out) language.text("Zoom out", "缩小") else language.text("Zoom in", "放大"), prefs.viewTools.zoomOut == out) {
            onSettings(settings.copy(canvasPreferences = prefs.copy(viewTools = prefs.viewTools.copy(zoomOut = out)).encode()))
        }
    }
}

/** The Sub tool palette while a view tool with sub tools is picked. */
@Composable
internal fun ViewToolSubtoolsPanel(subtools: List<ToolSubtool>, modifier: Modifier = Modifier, topDivider: Boolean = true) {
    Column(modifier.fillMaxSize().background(Paper)) {
        if (topDivider) HorizontalDivider(color = app.inkloom.ui.theme.OutlineSoft)
        Column(Modifier.padding(4.dp)) { subtools.forEach { ToolSubtoolRow(it) } }
    }
}

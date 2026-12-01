package app.inkloom.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.settings.viewSnapSettings

/** The page box on screen (set by the editor's page interaction plane) and whether the grid settings are open. */
internal object ViewSnapState {
    var page by mutableStateOf<LayoutCoordinates?>(null)
    var gridSettingsOpen by mutableStateOf(false)
    var onScreenSettingsOpen by mutableStateOf(false)
}

/** The View menu's snap, grid, ruler bar and selection switches and the grid settings, as menu items that close [close]. */
@Composable
internal fun ViewSnapMenuItems(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, language: UiLanguage,
    onPageSetup: () -> Unit = {}, display: ViewDisplayActions? = null, close: () -> Unit) {
    val selectionSwitches = setOf(CommandCatalog.SELECTION_BORDER, CommandCatalog.SELECTION_LAUNCHER)
    (CommandCatalog.viewCommands + CommandCatalog.comicViewCommands + CommandCatalog.selectionCommands.filter { it.id in selectionSwitches }).forEach { spec ->
        val on = viewSnapOn(spec.id, settings)
        StudioMenuItem(
            text = { Text(language.text(spec.english, spec.chinese)) },
            leadingIcon = { Icon(commandIcon(spec), null, Modifier.size(20.dp)) },
            trailingIcon = { if (on) Icon(InkloomIcons.Check, null) },
            onClick = {
                close()
                when (spec.id) {
                    CommandCatalog.GRID_SETTINGS -> ViewSnapState.gridSettingsOpen = true
                    CommandCatalog.CROP_MARK_SETTINGS -> onPageSetup()
                    else -> if (display?.run(spec.id) != true) toggledViewSnap(spec.id, settings)?.let(onSettingsChange)
                }
            },
        )
    }
}

/**
 * The ruler bar over the canvas while it is on, and the Grid/Ruler bar settings while open. A
 * guide dragged out of the bar goes to the editing layer of [canvas].
 */
@Composable
internal fun ViewSnapLayer(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, canvas: InkCanvasView?, modifier: Modifier = Modifier) {
    val view = settings.viewSnapSettings
    if (view.rulerBar) {
        val coordinates = ViewSnapState.page
        val page = if (coordinates == null || canvas == null) null else {
            val width = canvas.pageModelWidth; val height = canvas.pageModelHeight
            val guides = app.inkloom.document.CanvasGuideState(gridSpacing = settings.gridSpacing, gridOrigin = view.gridOrigin,
                gridOriginX = view.originX, gridOriginY = view.originY)
            val (x, y) = guides.origin(width, height)
            RulerBarPage(coordinates, width, height, x, y)
        }
        RulerBarOverlay(page, { vertical, position -> canvas?.addGuide(vertical, position) }, modifier)
    }
    if (ViewSnapState.gridSettingsOpen) GridSettingsDialog(settings, onSettingsChange) { ViewSnapState.gridSettingsOpen = false }
    if (ViewSnapState.onScreenSettingsOpen) OnScreenAreaSettingsDialog(settings, onSettingsChange) { ViewSnapState.onScreenSettingsOpen = false }
}

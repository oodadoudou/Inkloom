package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.ViewToolKind
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.SageContainer

/**
 * The view tool picked, if any: Zoom, Hand, Rotate or Move layer. The rail, the tool keys, the canvas
 * and the editor's navigation modes all read this one value; picking a drawing tool clears it.
 */
internal object ViewToolSelection {
    var current by mutableStateOf<ViewToolKind?>(null)
        private set

    fun pick(kind: ViewToolKind) { current = kind }

    fun clear() { current = null }

    /** Turns [kind] on, or off when it is the one picked. */
    fun set(kind: ViewToolKind, on: Boolean) {
        if (on) current = kind else if (current == kind) current = null
    }
}

internal fun viewToolTag(kind: ViewToolKind) = "view-tool-${kind.name.lowercase()}"

internal fun viewToolLabel(kind: ViewToolKind, language: UiLanguage): String = when (kind) {
    ViewToolKind.ZOOM -> language.text("Zoom", "缩放")
    ViewToolKind.HAND -> language.text("Hand", "抓手")
    ViewToolKind.ROTATE -> language.text("Rotate", "旋转")
    ViewToolKind.MOVE_LAYER -> language.text("Move layer", "移动图层")
}

internal fun viewToolIcon(kind: ViewToolKind): ImageVector = when (kind) {
    ViewToolKind.ZOOM -> InkloomIcons.ZoomTool
    ViewToolKind.HAND -> InkloomIcons.Hand
    ViewToolKind.ROTATE -> InkloomIcons.Rotate
    ViewToolKind.MOVE_LAYER -> InkloomIcons.MoveLayer
}

/** A view tool on the rail, as the Zoom, Move and Move layer buttons: a tap picks it. */
@Composable
internal fun ViewToolButton(kind: ViewToolKind) {
    val selected = ViewToolSelection.current == kind
    val label = viewToolLabel(kind, LocalUiLanguage.current)
    HoverTooltip(label, longPressShows = false) {
        Box(Modifier.size(panelMetrics.toolButton).testTag(viewToolTag(kind)).semantics { this.selected = selected }
            .background(if (selected) SageContainer else Color.Transparent)
            .clickable { ViewToolSelection.pick(kind) },
            contentAlignment = Alignment.Center) {
            Icon(viewToolIcon(kind), label, Modifier.size(20.dp), tint = Ink)
        }
    }
}

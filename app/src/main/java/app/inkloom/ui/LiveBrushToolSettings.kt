package app.inkloom.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.inkloom.brushpresetv5.InPlaceResult
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/** Tool Settings for the live brush: every change and reset saves in place through [editor]. */
@Composable
internal fun LiveBrushToolSettings(
    brush: ImportedBrush,
    brushes: List<ImportedBrush>,
    editor: BrushInPlaceEditor,
    size: Float,
    opacity: Float,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onResult: (ImportedBrush, InPlaceResult) -> Unit,
    onOpenDetail: () -> Unit,
    pixelSizes: Boolean,
    showOpacity: Boolean = true,
    onDynamics: ((String) -> Unit)? = null,
    dynamicsAnchor: (String) -> androidx.compose.ui.Modifier = { androidx.compose.ui.Modifier },
) {
    val context = LocalContext.current
    val pins = pinnedBrushOptions(brush)
    val pinStore = rememberBrushPropertyPinStore()
    val locked = remember(brush.id, editor.lockRevision) { editor.isLocked(brush) }
    val resettable = remember(brush.id, brush.v5PresetJson, brushes, editor.initialRevision) { editor.canReset(brushes, brush) }
    BrushToolSettings(
        brush = brush, size = size, opacity = opacity, onSize = onSize, onOpacity = onOpacity,
        onPreset = { preset -> onResult(brush, editor.edit(brushes, brush, preset)) },
        onReset = if (resettable) ({
            runCatching { editor.reset(brushes, brush) }.onSuccess { onResult(brush, it) }
                .onFailure { Toast.makeText(context, it.message ?: "Reset failed", Toast.LENGTH_LONG).show() }
        }) else null,
        onOpenDetail = onOpenDetail, pins = pins, pixelSizes = pixelSizes, showOpacity = showOpacity,
        onPinned = { id, on -> pinStore.toggle(brush, id, on) },
        onSaveAsInitial = if (brush.format != BrushFormat.SYSTEM) ({ editor.saveAsInitial(brush) }) else null,
        onDynamics = onDynamics, dynamicsAnchor = dynamicsAnchor,
        onDualBrush = { on ->
            runCatching { editor.dualBrush(brushes, brush, on) }.onSuccess { result -> result?.let { onResult(brush, it) } }
                .onFailure { Toast.makeText(context, it.message ?: "Brush could not be saved", Toast.LENGTH_LONG).show() }
        },
        locked = locked,
        onLocked = { on -> editor.setLocked(brush, on, size, opacity) },
        onAntiAlias = { mode ->
            runCatching { editor.antiAlias(brushes, brush, mode) }.onSuccess { onResult(brush, it) }
                .onFailure { Toast.makeText(context, it.message ?: "Brush could not be saved", Toast.LENGTH_LONG).show() }
        },
    )
}

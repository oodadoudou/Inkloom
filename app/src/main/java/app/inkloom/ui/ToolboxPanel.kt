package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.ToolPaletteEntry
import app.inkloom.settings.ToolPaletteLayout

/**
 * While a transform is open the tool palettes are greyed out and take no taps, as in the reference app:
 * the transform ends with OK or Cancel, and the tool in use before it comes back.
 */
internal fun Modifier.toolPaletteLocked(locked: Boolean): Modifier = if (!locked) this else this
    .semantics { disabled() }
    .alpha(.38f)
    .pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    }

/**
 * The tool rail's own picks (a tool, or a drawing tool with its last brush), which the canvas area
 * defines; the toolbox lives outside it and calls them through this holder.
 */
internal class ToolPicks {
    var tool: (EditorTool) -> Unit = {}
    var kind: (app.inkloom.settings.BrushToolKind) -> Unit = {}
}

/** What the toolbox acts on: the editor's tool, brush and colour. */
internal class ToolboxHost(
    val tool: EditorTool,
    val toolPaletteLayout: String,
    val brushes: List<ImportedBrush>,
    val selectedBrushId: String?,
    val onTool: (EditorTool) -> Unit,
    val onBrushPreset: (ImportedBrush) -> Unit,
    val color: Int,
    val onColor: (Int) -> Unit,
    /** A transform is open: the palette is greyed out. */
    val locked: Boolean = false,
)

/**
 * Toolbox: the tool palette as a panel, its buttons wrapping to the panel's width. Each group of the
 * palette (view tools, selection, drawing tools, …) starts a row of its own; the current colour
 * follows the last group. In the compact style the buttons fill an even grid instead, the groups following
 * on. The buttons behave as on the tool rail: a tap on the current tool opens its pop-up.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ToolboxPanel(host: ToolboxHost) {
    val presets = remember(host.brushes) {
        val defaults = systemBrushCatalog()
        defaults + host.brushes.filterNot { imported -> defaults.any { it.id == imported.id } }
    }
    val entries = remember(host.toolPaletteLayout) { ToolPaletteLayout.decode(host.toolPaletteLayout) }
    val metrics = panelMetrics
    if (metrics.compact) {
        // The compact style: one even grid across the panel, the groups following on without empty ends.
        BoxWithConstraints(Modifier.toolPaletteLocked(host.locked).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 1.dp, vertical = 2.dp)) {
            val columns = (maxWidth / metrics.toolButton).toInt().coerceAtLeast(1)
            val cell = maxWidth / columns
            // The tools, then the current colour (null).
            val items: List<ToolPaletteItem?> = entries.filter { it != ToolPaletteEntry.Separator }.flatMap { toolPaletteItems(it, presets) } + null
            Column {
                items.chunked(columns).forEach { row ->
                    Row {
                        row.forEach { entry ->
                            Box(Modifier.width(cell).height(metrics.toolButton), contentAlignment = Alignment.Center) {
                                if (entry == null) BrushColorPicker(host.color, host.onColor, square = true)
                                else ToolPaletteItemButton(entry, host.tool, presets, host.selectedBrushId, host.onTool, host.onBrushPreset)
                            }
                        }
                    }
                }
            }
        }
        return
    }
    FlowRow(Modifier.toolPaletteLocked(host.locked).fillMaxWidth().verticalScroll(rememberScrollState()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(metrics.toolGroupGap),
        itemVerticalAlignment = Alignment.CenterVertically) {
        entries.forEach { entry ->
            // A group ends its row: an empty line as wide as the panel.
            if (entry == ToolPaletteEntry.Separator) Spacer(Modifier.fillMaxWidth().height(metrics.toolGroupGap))
            else ToolPaletteEntryButton(entry, host.tool, presets, host.selectedBrushId, host.onTool, host.onBrushPreset)
        }
        BrushColorPicker(host.color, host.onColor, square = true)
    }
}

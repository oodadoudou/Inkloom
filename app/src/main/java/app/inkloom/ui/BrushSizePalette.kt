package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.BrushSizeList
import app.inkloom.settings.BrushSizePresets
import app.inkloom.settings.CanvasPreferences
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer
import kotlin.math.ln

/** The editor's brush size, as the Brush Size palette reads and sets it. */
internal class BrushSizeAccess(val size: () -> Float, val set: (Float) -> Unit, val pixel: Boolean)

/** CSP's Brush Size palette: a tap sets the brush size; a long press deletes a size; the last tile adds the current one. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun BrushSizePalette() {
    val bridge = LocalEditorBridge.current ?: return
    val access = bridge.brushSize ?: return
    val preferences = LocalCanvasPreferences.current
    val current = access.size()
    fun change(next: List<Float>) = bridge.changeSettings { s ->
        s.copy(canvasPreferences = CanvasPreferences.decode(s.canvasPreferences).copy(brushSizePalette = next).encode())
    }
    val sizes = BrushSizeList.shown(preferences.brushSizePalette, access.pixel)
    val largest = sizes.maxOrNull() ?: 1f
    FlowRow(Modifier.verticalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        sizes.forEach { size ->
            var menu by remember { mutableStateOf(false) }
            val selected = BrushSizePresets.matches(current, size, access.pixel)
            Box {
                Column(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).background(if (selected) SageContainer else Color.Transparent)
                    .combinedClickable(onLongClick = { menu = true }) { access.set(size) }.semantics { contentDescription = label(size, access.pixel) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    // Dots grow with the size on a log scale, as CSP's do.
                    val dot = (3f + 21f * (ln(size + 1f) / ln(largest + 1f))).dp
                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(dot).clip(CircleShape).background(Ink)) }
                    Text(label(size, access.pixel).substringBefore(' ').removeSuffix(".0"), fontSize = 10.sp, color = if (selected) Ink else MutedInk, maxLines = 1)
                }
                DropdownMenu(menu, { menu = false }) {
                    StudioMenuItem(text = { Text(tr("Delete", "删除")) }, leadingIcon = { Icon(InkloomIcons.Trash, null) },
                        onClick = { menu = false; change(BrushSizeList.removed(preferences.brushSizePalette, size)) })
                }
            }
        }
        val addLabel = tr("Add", "添加")
        val canAdd = sizes.none { BrushSizePresets.matches(current, it, access.pixel) } && preferences.brushSizePalette.size < BrushSizeList.MAX
        Box(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).border(1.dp, OutlineSoft, RoundedCornerShape(8.dp))
            .combinedClickable(enabled = canAdd) { change(BrushSizeList.added(preferences.brushSizePalette, current)) }
            .semantics { contentDescription = addLabel }, contentAlignment = Alignment.Center) {
            Icon(InkloomIcons.Plus, null, Modifier.size(18.dp), tint = if (canAdd) Ink else MutedInk)
        }
    }
}

private val TILE = 46.dp

/** The size in the unit of length; on a pixel page a size is page pixels. */
private fun label(size: Float, pixel: Boolean): String = if (pixel) DisplayUnits.length(size) else DisplayUnits.brushLength(size)

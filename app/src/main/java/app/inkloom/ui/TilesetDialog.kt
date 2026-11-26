package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.PageTileset
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/** What the tileset panel shows and does: the tiles, their use counts, and the stamp's tile and flips. */
internal class TilesetState(val set: PageTileset, val usage: IntArray, val selected: Int, val flipX: Boolean, val flipY: Boolean, val stamping: Boolean)

/**
 * The tileset of a pixel file: every tile with how often the layer uses it. Tap a tile to stamp it
 * (flipped as chosen) by drawing over cells; delete a tile to clear its cells; clean up drops unused tiles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TilesetDialog(
    state: TilesetState, language: UiLanguage,
    onSelect: (Int) -> Unit, onFlipX: () -> Unit, onFlipY: () -> Unit, onStamp: () -> Unit,
    onDelete: () -> Unit, onCleanUp: () -> Unit, onDismiss: () -> Unit,
) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val tiles = remember(state.set) { app.inkloom.pixel.Tilesets.tiles(state.set) }
    val size = state.set.size
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.SIDE, title = { Text(tr("Tileset", "图块集")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tiles.isEmpty()) Text(tr("No tiles yet", "还没有图块"), color = MutedInk, fontSize = 13.sp)
            FlowRow(Modifier.heightIn(max = 360.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.forEachIndexed { index, tile ->
                    val image = remember(tile) { android.graphics.Bitmap.createBitmap(tile, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() }
                    val chosen = index == state.selected
                    val name = tr("Tile ${index + 1}, used ${state.usage.getOrElse(index) { 0 }} times", "图块 ${index + 1}，使用 ${state.usage.getOrElse(index) { 0 }} 次")
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(app.inkloom.ui.theme.Field)
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) Accent else OutlineSoft, RoundedCornerShape(6.dp))
                            .clickable { onSelect(index) }.semantics { contentDescription = name; selected = chosen }) {
                            drawImage(image, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()), filterQuality = FilterQuality.None)
                        }
                        Text("${state.usage.getOrElse(index) { 0 }}", fontSize = 11.sp, color = MutedInk)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioFilterChip(state.stamping, onStamp, label = { Text(tr("Stamp", "图章")) }, enabled = state.selected in tiles.indices)
                StudioFilterChip(state.flipX, onFlipX, label = { Text(tr("Flip X", "水平翻转")) })
                StudioFilterChip(state.flipY, onFlipY, label = { Text(tr("Flip Y", "垂直翻转")) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(tr("Delete tile", "删除图块"), onDelete, enabled = state.selected in tiles.indices)
                StudioButton(tr("Clean up unused", "清理未使用"), onCleanUp, enabled = state.usage.any { it == 0 })
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}

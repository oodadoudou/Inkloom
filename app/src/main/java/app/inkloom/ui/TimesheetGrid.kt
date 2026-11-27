package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.InkLayer
import app.inkloom.document.SheetCell

/** One column of the sheet: the folder, its cells by frame, and the names its drawings show. */
internal data class SheetTrack(val folder: InkLayer, val cells: List<SheetCell>, val names: Map<String, String>)

/** The selected cell: a frame (from 0) of a track. */
internal data class SheetSelection(val frame: Int, val track: Int)

private val FrameColumn = 40.dp
private val TrackColumn = 72.dp
private val RowHeight = 24.dp
private val CellShape = RoundedCornerShape(8.dp)

/**
 * The exposure sheet: a row per frame, a column per track. A cel's first frame shows its drawing's
 * name, the frames it holds a line, and frames past the track's end stay empty. A thicker rule
 * marks each second at [frameRate]; [shownFrame] is the frame the canvas shows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimesheetGrid(tracks: List<SheetTrack>, rows: Int, frameRate: Int, shownFrame: Int?, selection: SheetSelection?,
    onSelect: (SheetSelection) -> Unit, onShowFrame: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val width = FrameColumn + TrackColumn * tracks.size
    Box(modifier.horizontalScroll(rememberScrollState())) {
        LazyColumn(Modifier.width(width).fillMaxHeight(), rememberLazyListState()) {
            stickyHeader {
                Row(Modifier.background(colors.surfaceContainer).height(28.dp)) {
                    Box(Modifier.width(FrameColumn))
                    tracks.forEachIndexed { index, track ->
                        Text(track.folder.name, Modifier.width(TrackColumn).align(Alignment.CenterVertically)
                            .clickable { onSelect(SheetSelection(selection?.frame ?: 0, index)) }.padding(horizontal = 4.dp),
                            fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (selection?.track == index) colors.onSurface else colors.onSurfaceVariant)
                    }
                }
            }
            items(rows) { frame ->
                val second = frameRate > 0 && frame > 0 && frame % frameRate == 0
                Row(Modifier.height(RowHeight).background(if (frame == shownFrame) colors.surfaceContainerHigh else Color.Transparent)
                    .drawBehind { drawLine(colors.outline, Offset(0f, 0f), Offset(size.width, 0f), if (second) 2.dp.toPx() else .5.dp.toPx()) }) {
                    Text("${frame + 1}", Modifier.width(FrameColumn).align(Alignment.CenterVertically).clickable { onShowFrame(frame) }
                        .padding(end = 6.dp).semantics { contentDescription = "Frame ${frame + 1}" },
                        fontSize = 11.sp, color = colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    tracks.forEachIndexed { index, track ->
                        SheetCellBox(track, frame, track.cells.getOrNull(frame), selection == SheetSelection(frame, index), TrackColumn) {
                            onSelect(SheetSelection(frame, index))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetCellBox(track: SheetTrack, frame: Int, cell: SheetCell?, selected: Boolean, width: Dp, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    Box(Modifier.width(width).fillMaxHeight().padding(1.dp)
        .border(if (selected) 2.dp else 0.dp, if (selected) colors.onSurface else Color.Transparent, CellShape)
        .clickable(onClick = onClick)
        .semantics { contentDescription = "${track.folder.name} ${frame + 1} ${cell?.let { track.names[it.layerId] }.orEmpty()}".trim(); this.selected = selected }
        .drawBehind {
            // The track's left rule, and the hold line down the middle while a cel holds.
            drawLine(colors.outline, Offset(0f, 0f), Offset(0f, size.height), .5.dp.toPx())
            if (cell != null && !cell.key) drawLine(ink, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.5.dp.toPx())
        }, contentAlignment = Alignment.Center) {
        if (cell != null && cell.key) Text(track.names[cell.layerId].orEmpty(), Modifier.padding(horizontal = 4.dp), fontSize = 11.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = ink)
    }
}

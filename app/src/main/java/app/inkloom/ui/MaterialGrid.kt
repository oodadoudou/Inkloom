package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.FrameBorder
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val MaterialTileShape = RoundedCornerShape(8.dp)

/** A material being dragged out of the grid, at [position] in window coordinates. */
internal data class MaterialDrag(val material: Material, val position: Offset)

/**
 * The materials as a thumbnail grid. A tap selects, a double tap places; with [onDrag], a long
 * press picks the material up so it can be dropped on the canvas.
 */
@Composable
internal fun MaterialGrid(materials: List<Material>, selectedId: String?, onSelect: (Material) -> Unit, onPlace: (Material) -> Unit,
    modifier: Modifier = Modifier, onDrag: ((MaterialDrag?, dropped: Boolean) -> Unit)? = null) {
    LazyVerticalGrid(GridCells.Adaptive(76.dp), modifier, horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(materials, key = { it.id }) { material ->
            MaterialTile(material, material.id == selectedId, { onSelect(material) }, { onPlace(material) }, onDrag)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MaterialTile(material: Material, selected: Boolean, onSelect: () -> Unit, onPlace: () -> Unit,
    onDrag: ((MaterialDrag?, Boolean) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    var origin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf<MaterialDrag?>(null) }
    val report by androidx.compose.runtime.rememberUpdatedState(onDrag)
    val draggable = if (onDrag == null) Modifier else Modifier.pointerInput(material.id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { at -> drag = MaterialDrag(material, origin + at).also { report?.invoke(it, false) } },
            onDrag = { change, amount -> change.consume(); drag = drag?.let { it.copy(position = it.position + amount) }?.also { report?.invoke(it, false) } },
            onDragEnd = { report?.invoke(drag, true); drag = null },
            onDragCancel = { report?.invoke(null, false); drag = null },
        )
    }
    Column(Modifier.fillMaxWidth().onGloballyPositioned { origin = it.positionInWindow() }.then(draggable)
        .clip(MaterialTileShape).combinedClickable(onClick = onSelect, onDoubleClick = onPlace)
        .semantics { contentDescription = material.name; this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(colors.surfaceContainerLowest, MaterialTileShape)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.onSurface else colors.outline, MaterialTileShape),
            contentAlignment = Alignment.Center) { MaterialThumbnail(material, Modifier.padding(6.dp).fillMaxSize()) }
        Text(material.name, Modifier.padding(top = 2.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The material's picture, or a drawing of its frames, or an icon for its kind. */
@Composable
internal fun MaterialThumbnail(material: Material, modifier: Modifier = Modifier) {
    val path = material.picturePath
    val bitmap by produceState<Bitmap?>(null, path) { value = path?.let { withContext(Dispatchers.IO) { decodeThumbnail(it) } } }
    Box(modifier, contentAlignment = Alignment.Center) {
        val image = bitmap
        val frames = material.frames
        when {
            image != null -> Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            frames != null -> FramesThumbnail(frames)
            else -> Icon(kindIcon(material.kind), null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun decodeThumbnail(path: String): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    val sample = generateSequence(1) { it * 2 }.first { maxOf(bounds.outWidth, bounds.outHeight) / it <= 160 }
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

internal fun kindIcon(kind: MaterialKind) = when (kind) {
    MaterialKind.IMAGE -> InkloomIcons.Image
    MaterialKind.TEMPLATE -> InkloomIcons.Document
    MaterialKind.ANIMATION -> InkloomIcons.Film
    MaterialKind.FRAMES -> InkloomIcons.Frame
    MaterialKind.BALLOON -> InkloomIcons.BalloonEllipse
    MaterialKind.TEXT -> InkloomIcons.Text
    MaterialKind.TONE -> InkloomIcons.Dot
    MaterialKind.BRUSH_TIP -> InkloomIcons.Nib
}

/** A frame template drawn as its frame outlines. */
@Composable
private fun FramesThumbnail(border: FrameBorder) {
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(width = 40.dp, height = 54.dp)) {
        border.frames.forEach { frame ->
            val path = Path().apply {
                moveTo(frame.x(0) * size.width, frame.y(0) * size.height)
                for (i in 1 until frame.count) lineTo(frame.x(i) * size.width, frame.y(i) * size.height)
                close()
            }
            drawPath(path, ink, style = Stroke(1.dp.toPx()))
        }
    }
}

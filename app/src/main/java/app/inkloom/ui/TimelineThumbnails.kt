package app.inkloom.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.settings.TimelineThumbnailSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** CSP's Timeline palette menu > Thumbnail size: how tall a cel's picture is on its track (None hides them). */
internal val TimelineThumbnailSize.height: Dp get() = when (this) {
    TimelineThumbnailSize.NONE -> 0.dp
    TimelineThumbnailSize.SMALLEST -> 20.dp
    TimelineThumbnailSize.SMALL -> 28.dp
    TimelineThumbnailSize.MEDIUM -> 40.dp
    TimelineThumbnailSize.LARGE -> 56.dp
    TimelineThumbnailSize.LARGEST -> 76.dp
}

/**
 * A cel's picture as CSP's timeline shows it: the cel (a layer, or a folder with everything in it) on its
 * own, over a checkerboard (Display transparent area) or white.
 */
@Composable
internal fun CelThumbnail(page: InkPage, celId: String, height: Dp, transparent: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val assets = remember(context) { DocumentAssetService(context.applicationContext) }
    val ratio = (app.inkloom.document.PageCropTransform.visibleWidth(page) /
        app.inkloom.document.PageCropTransform.visibleHeight(page).coerceAtLeast(1f)).coerceIn(.25f, 4f)
    val inside = remember(page.layers, celId) { app.inkloom.document.CelThumbnails.layersOf(page.layers, celId) }
    val elements = remember(page.elements, inside) { page.elements.filter { it.layerId in inside.map { l -> l.id } } }
    val thumbnail by produceState<android.graphics.Bitmap?>(null, page.id, page.width, page.height, page.crop, inside, elements) {
        value = withContext(Dispatchers.IO) { runCatching { assets.renderCelThumbnail(page, celId) }.getOrNull() }
    }
    val shape = RoundedCornerShape(4.dp)
    Box(modifier.size(height * ratio, height).clip(shape)
        .then(if (transparent) Modifier.layerCheckerboard() else Modifier.background(Color.White))
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape), contentAlignment = Alignment.Center) {
        thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Fit) }
    }
}

/** CSP's thumbnail list on a track: every cel of [folder], bottom first; a tap gives the cel's id. */
@Composable
internal fun CelThumbnailList(page: InkPage, folder: app.inkloom.document.InkLayer, height: Dp, transparent: Boolean, onCel: (String) -> Unit) {
    val cels = page.layers.filter { it.parentId == folder.id }.asReversed()
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
        items(cels.size, key = { cels[it].id }) { index ->
            val cel = cels[index]
            CelThumbnail(page, cel.id, height, transparent, Modifier
                .clickable { onCel(cel.id) }
                .semantics { contentDescription = cel.name })
        }
    }
}

/** CSP's Timeline palette menu: Thumbnail size, and Display transparent area while thumbnails show. */
@Composable
internal fun TimelineThumbnailRows(tr: (String, String) -> String) {
    val bridge = LocalEditorBridge.current ?: return
    val look = LocalCanvasPreferences.current.animation
    fun change(edit: (app.inkloom.settings.AnimationPreferences) -> app.inkloom.settings.AnimationPreferences) = bridge.changeSettings { s ->
        val current = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences)
        s.copy(canvasPreferences = current.copy(animation = edit(current.animation)).encode())
    }
    val sizes = TimelineThumbnailSize.entries
    PropertyChoice(tr("Thumbnail size", "缩略图尺寸"), listOf(tr("None", "无"), tr("Smallest", "最小"), tr("Small", "小"), tr("Medium", "中"),
        tr("Large", "大"), tr("Largest", "最大")), sizes.indexOf(look.timelineThumbnails), { index -> change { it.copy(timelineThumbnails = sizes[index]) } })
    if (look.timelineThumbnails != TimelineThumbnailSize.NONE) StudioCheckRow(tr("Display transparent area", "显示透明部分"), look.timelineTransparent,
        { on -> change { it.copy(timelineTransparent = on) } })
}

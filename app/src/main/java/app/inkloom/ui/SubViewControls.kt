package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkloom.document.ReferenceImage
import app.inkloom.document.ReferenceImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.ln

/** CSP's Sub view zoom: 10%..3200%. */
internal const val SUB_VIEW_MIN_ZOOM = .1f
internal const val SUB_VIEW_MAX_ZOOM = 32f

/**
 * CSP's Sub view zoom slider and typed zoom value: the slider moves evenly through the doublings,
 * the box takes a percentage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubViewZoomRow(label: String, zoom: Float, onZoom: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(52.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Slider(ln(zoom.coerceIn(SUB_VIEW_MIN_ZOOM, SUB_VIEW_MAX_ZOOM)), { onZoom(exp(it)) },
            Modifier.weight(1f).height(28.dp).semantics { contentDescription = label },
            valueRange = ln(SUB_VIEW_MIN_ZOOM)..ln(SUB_VIEW_MAX_ZOOM),
            thumb = { Box(Modifier.size(14.dp).background(colors.onSurface, CircleShape)) },
            track = { state -> SliderDefaults.Track(state, Modifier.height(2.dp),
                colors = SliderDefaults.colors(activeTrackColor = colors.onSurface, inactiveTrackColor = colors.outline),
                thumbTrackGapSize = 0.dp, drawStopIndicator = null) })
        StudioNumberField(zoom * 100f, SUB_VIEW_MIN_ZOOM * 100f..SUB_VIEW_MAX_ZOOM * 100f, { onZoom(it / 100f) },
            Modifier.padding(start = 8.dp), label = label)
        Text("%", Modifier.padding(start = 3.dp).width(18.dp), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}

/** CSP's Sub view image list: every picture with its thumbnail; a tap shows it. */
@Composable
internal fun SubViewImageItems(images: List<ReferenceImage>, store: ReferenceImageStore, current: Int, onPick: (Int) -> Unit) {
    images.forEachIndexed { index, image ->
        StudioMenuItem(text = { Text(image.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (index == current) MaterialTheme.colorScheme.primary else Color.Unspecified) },
            onClick = { onPick(index) }, leadingIcon = { SubViewThumbnail(image, store) })
    }
}

@Composable
private fun SubViewThumbnail(image: ReferenceImage, store: ReferenceImageStore) {
    val thumbnail by produceState<Bitmap?>(null, image.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(store.file(image))) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height).coerceAtLeast(1)
                    if (longest > 96) decoder.setTargetSize((info.size.width * 96 / longest).coerceAtLeast(1), (info.size.height * 96 / longest).coerceAtLeast(1))
                }
            }.getOrNull()
        }
    }
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Fit) }
    }
}

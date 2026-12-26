package app.inkloom.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerRole
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper

/** What a layer's picture stands on: white, or the transparency checkerboard. */
@Composable
internal fun Modifier.layerPictureGround(): Modifier =
    if (LocalCanvasPreferences.current.layerThumbnails.white) background(Color.White) else layerCheckerboard()

/** Whether the Layer palette has a picture of [layer] to show. */
internal fun hasLayerPicture(layer: InkLayer): Boolean = layer.role != LayerRole.BACKGROUND && layer.role != LayerRole.ADJUSTMENT

/** [layer]'s picture large, or a folder's with all that is in it, beside its row while its small one is held. */
@Composable
internal fun LayerPeek(page: InkPage, layer: InkLayer) {
    val context = LocalContext.current
    val assets = remember(context) { DocumentAssetService(context.applicationContext) }
    val toContent = LocalCanvasPreferences.current.layerThumbnails.toContent
    val pixels = with(LocalDensity.current) { PEEK_SIZE.roundToPx() }.coerceIn(96, 1024)
    val picture by produceState<Bitmap?>(null, page, layer.id, toContent, pixels) {
        value = PagePreviews.draw { runCatching { assets.renderCelThumbnail(page, layer.id, pixels, toContent) }.getOrNull() }
    }
    val shown = picture ?: return
    val scale = PEEK_SIZE / maxOf(shown.width, shown.height)
    Popup(popupPositionProvider = rememberBesidePlacement(8.dp, beside = true), properties = TooltipWindow) {
        Surface(shape = RoundedCornerShape(6.dp), color = Paper, contentColor = Ink, border = BorderStroke(1.dp, OutlineSoft), shadowElevation = 6.dp) {
            Column(Modifier.padding(6.dp).width(IntrinsicSize.Min), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size((scale * shown.width).coerceAtLeast(24.dp), (scale * shown.height).coerceAtLeast(24.dp)).layerPictureGround(), contentAlignment = Alignment.Center) {
                    Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Text(LayerDisplayName.of(layer.name, LocalUiLanguage.current), Modifier.padding(top = 4.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val PEEK_SIZE = 320.dp

package app.inkloom.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.inkloom.color.GreyMode
import app.inkloom.color.GreyScale
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InfiniteCanvas
import app.inkloom.document.InkPage
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text
import app.inkloom.settings.viewSnapSettings
import app.inkloom.settings.withViewSnap
import kotlinx.coroutines.delay

/**
 * The page in greys beside the coloured canvas, to judge light and dark while painting; it follows
 * a moment after each stroke. The switch says which greys, here and in View > Greyscale preview.
 */
@Composable
internal fun GreyViewPanel(page: InkPage, assets: DocumentAssetService, settings: AppSettings, onSettingsChange: (AppSettings) -> Unit) {
    val language = settings.language
    val mode = settings.viewSnapSettings.greyMode
    var picture by remember(page.id) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(page, mode) {
        // Pages change with every committed stroke; wait for a pause before rendering again.
        if (picture != null) delay(400)
        PagePreviews.draw {
            runCatching {
                val shown = assets.previewArea(page, GREY_VIEW_MARGIN)
                greyBitmap(assets.renderPagePreview(InfiniteCanvas.forOutput(page, shown), GREY_VIEW_WIDTH), mode)
            }.getOrNull()
        }?.let { picture = it }
    }
    Column(Modifier.fillMaxSize().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).background(app.inkloom.ui.theme.Workspace)) {
            picture?.let {
                Image(it.asImageBitmap(), language.text("Page in greys", "页面灰度图"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
        StudioSegmented(listOf(language.text("Lightness seen", "视觉明度"), language.text("Luminance", "亮度")), mode.ordinal, { index ->
            onSettingsChange(settings.withViewSnap { it.copy(greyByLuminance = index == GreyMode.LUMINANCE.ordinal) })
        })
    }
}

/** [source] in greys, in a bitmap of its own. */
private fun greyBitmap(source: Bitmap, mode: GreyMode): Bitmap {
    val plain = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
    val pixels = IntArray(plain.width * plain.height)
    plain.getPixels(pixels, 0, plain.width, 0, 0, plain.width, plain.height)
    val greys = GreyScale(mode)
    for (i in pixels.indices) pixels[i] = greys.color(pixels[i])
    return Bitmap.createBitmap(pixels, plain.width, plain.height, Bitmap.Config.ARGB_8888)
}

/** Page pixels of paper kept round an infinite page's drawing. */
private const val GREY_VIEW_MARGIN = 256
private const val GREY_VIEW_WIDTH = 640

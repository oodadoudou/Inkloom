package app.inkloom.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.inkloom.document.InkPage
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.RasterFileFormat
import app.inkloom.document.RasterFormatService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** CSP's preview of the export: the page as [options] write it (lossy quality and colour included), small. */
internal object ExportPreview {
    const val MAX_SIDE = 480
    private val DECODABLE = setOf(RasterFileFormat.PNG, RasterFileFormat.JPEG, RasterFileFormat.WEBP, RasterFileFormat.BMP)

    /** The options for a preview no larger than [MAX_SIDE]: a format Android can show, else PNG with the same colour. */
    fun options(options: PageRasterExportOptions, width: Int, height: Int): PageRasterExportOptions {
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(width, height, 1))
        return options.copy(width = (width * scale).toInt().coerceAtLeast(1), height = (height * scale).toInt().coerceAtLeast(1),
            format = if (options.format in DECODABLE) options.format else RasterFileFormat.PNG, deepColor = false)
    }

    fun render(service: RasterFormatService, page: InkPage, options: PageRasterExportOptions, cache: File): ImageBitmap? {
        val file = File.createTempFile("export-preview-", ".${options.format.extension}", cache)
        return try {
            service.export(page, android.net.Uri.fromFile(file), options)
            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
        } finally { file.delete() }
    }
}

/** The export preview, rendered off the main thread once the settings settle. */
@Composable
internal fun ExportPreviewImage(page: InkPage, options: PageRasterExportOptions?, size: Pair<Int, Int>?, label: String) {
    val context = LocalContext.current
    val model: InkloomViewModel = viewModel()
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(page.id, page, options, size) {
        if (options == null || size == null) { image = null; return@LaunchedEffect }
        delay(PREVIEW_DELAY_MS)
        val small = ExportPreview.options(options, size.first, size.second)
        image = withContext(Dispatchers.IO) { runCatching { ExportPreview.render(RasterFormatService(context, model.assets), page, small, context.cacheDir) }.getOrNull() }
    }
    val shown = image ?: return
    Image(shown, label, Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(8.dp))
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
        contentScale = ContentScale.Fit, filterQuality = if (page.pixelArt) FilterQuality.None else FilterQuality.Low)
}

private const val PREVIEW_DELAY_MS = 400L

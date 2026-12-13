package app.inkloom.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.ImageCanvasLayout
import app.inkloom.document.ImageCanvasRefusal
import app.inkloom.document.ImageCanvasSource
import app.inkloom.document.ImagePlacement
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * New's Create from image, for a painting canvas: an image picked with the system picker or taken
 * from the clipboard, and how it sits on the canvas. The image's copy is deleted when another is
 * chosen, when it is removed, and when New closes without making the canvas.
 */
@Stable
internal class ImageCanvasChoice {
    var source by mutableStateOf<ImageCanvasSource?>(null)
        private set
    var name by mutableStateOf("")
        private set
    var placement by mutableStateOf(ImagePlacement.IMAGE_SIZE)
    var reading by mutableStateOf(false)
        internal set
    /** Why the last image could not be used, in both languages. */
    var refusal by mutableStateOf<ImageCanvasRefusal?>(null)
        internal set

    internal fun chose(next: ImageCanvasSource, name: String) { source?.close(); source = next; this.name = name; refusal = null }

    fun clear() { source?.close(); source = null; name = ""; refusal = null }

    /** The canvas size for this image, or why there is none; [comic] pages always fit it. */
    fun canvasSize(chosenWidth: Int?, chosenHeight: Int?, comic: Boolean): Result<Pair<Int, Int>>? {
        val image = source ?: return null
        val placement = if (comic) ImagePlacement.FIT else placement
        if (placement == ImagePlacement.FIT && (chosenWidth == null || chosenHeight == null)) return null
        return runCatching { ImageCanvasLayout.canvasSize(image.width, image.height, placement, chosenWidth ?: 0, chosenHeight ?: 0) }
    }

    /** Hands the image to whatever makes the canvas, which then closes it. */
    fun take(): ImageCanvasSource? = source.also { source = null; name = "" }
}

/** A choice that deletes its image's copy when it leaves the screen unused. */
@Composable
internal fun rememberImageCanvasChoice(): ImageCanvasChoice {
    val choice = remember { ImageCanvasChoice() }
    DisposableEffect(choice) { onDispose { choice.clear() } }
    return choice
}

@Composable
internal fun ImageCanvasSection(choice: ImageCanvasChoice, comic: Boolean, sizeRefusal: ImageCanvasRefusal? = null, onInteract: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun load(uri: Uri) {
        choice.reading = true; choice.refusal = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { ImageCanvasSource.copy(context, uri) } }
                .onSuccess { choice.chose(it, pickedFileName(context, uri)) }
                .onFailure { choice.refusal = it as? ImageCanvasRefusal ?: ImageCanvasSource.unreadable() }
            choice.reading = false
        }
    }
    // A cancelled picker returns nothing and leaves the choice as it was.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Create from image", "从图片创建"), color = MutedInk, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = !choice.reading, onClick = { onInteract(); picker.launch(arrayOf("image/*")) }) {
                Text(if (choice.source == null) tr("Choose image…", "选择图片…") else tr("Change image…", "更换图片…"))
            }
            TextButton(enabled = !choice.reading, onClick = {
                onInteract()
                clipboardImage(context)?.let(::load) ?: run { choice.refusal = ImageCanvasRefusal("No image on the clipboard.", "剪贴板中没有图像。") }
            }) { Text(tr("From clipboard", "从剪贴板")) }
            if (choice.source != null) TextButton(onClick = { onInteract(); choice.clear() }) { Text(tr("Remove", "移除")) }
        }
        if (choice.reading) Text(tr("Reading image…", "正在读取图片…"), color = MutedInk, fontSize = 12.sp)
        choice.source?.let { image ->
            Text("${choice.name}  ${image.width} × ${image.height} px", color = Ink, fontSize = 12.sp, maxLines = 1)
            if (comic) Text(tr("The image fits each comic page's size.", "图片会适应漫画页面尺寸。"), color = MutedInk, fontSize = 12.sp)
            else StudioSegmented(
                listOf(tr("Image size", "使用图片尺寸"), tr("Fit chosen size", "适应所选尺寸")),
                ImagePlacement.entries.indexOf(choice.placement),
                { onInteract(); choice.placement = ImagePlacement.entries[it] },
                Modifier.fillMaxWidth(),
            )
        }
        (choice.refusal ?: sizeRefusal)?.let { Text(tr(it.english, it.chinese), color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
    }
}

/** The name a picked file shows, or a plain word for it. */
internal fun pickedFileName(context: Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull() ?: "Image"

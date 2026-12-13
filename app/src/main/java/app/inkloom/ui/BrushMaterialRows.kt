package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import app.inkloom.brushpresetv5.BrushMaterialCatalog
import app.inkloom.brushpresetv5.BrushMaterialCatalog.Kind
import app.inkloom.brushpresetv5.BrushMaterialSettings
import app.inkloom.brushpresetv5.BrushMaterials
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * The images the user added to the Shape and Texture menus: small PNGs under
 * files/brush-materials, named by their content so one image is kept once. A brush that uses one
 * points at the file; brush files and backups carry a copy.
 */
internal class BrushMaterialImages(filesRoot: File) {
    private val root = File(filesRoot, "brush-materials")

    private fun folder(kind: Kind) = File(root, kind.name.lowercase())

    /** The user's images for [kind], oldest first. */
    fun list(kind: Kind): List<String> = folder(kind).listFiles { file -> file.isFile && file.extension == "png" }.orEmpty()
        .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name }).map { it.absolutePath }

    /** Adds [bitmap] for [kind], at most [MAX_PIXELS] across (the engine reads no more), and gives its path. */
    fun add(kind: Kind, bitmap: Bitmap): String {
        val largest = maxOf(bitmap.width, bitmap.height)
        val scaled = if (largest > MAX_PIXELS) Bitmap.createScaledBitmap(bitmap,
            (bitmap.width * MAX_PIXELS / largest).coerceAtLeast(1), (bitmap.height * MAX_PIXELS / largest).coerceAtLeast(1), true) else bitmap
        val bytes = try {
            ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally { if (scaled !== bitmap) scaled.recycle() }
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(32)
        val target = File(folder(kind).apply { mkdirs() }, "$name.png")
        if (!target.exists()) {
            val partial = File(target.parentFile, ".${target.name}.tmp")
            partial.writeBytes(bytes)
            check(partial.renameTo(target)) { "Could not save the image" }
        }
        return target.absolutePath
    }

    companion object {
        const val MAX_PIXELS = 512
    }
}

/**
 * Shape and Texture, as the reference app lays them out: a menu of Inkloom's own and the user's
 * images (and "Add from image…"), then the strength and the scale while one is picked. A change is
 * handed to [onPreset] as the brush's new settings.
 */
@Composable
internal fun BrushMaterialRows(preset: BrushPresetV5, onPreset: (BrushPresetV5) -> Unit, onError: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val report = onError ?: { message: String -> android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show() }
    MaterialRows(Kind.SHAPE, preset, onPreset, report)
    MaterialRows(Kind.TEXTURE, preset, onPreset, report)
}

@Composable
private fun MaterialRows(kind: Kind, preset: BrushPresetV5, onPreset: (BrushPresetV5) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val language = LocalUiLanguage.current
    val images = remember(context) { BrushMaterialImages(context.filesDir) }
    var added by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val current = if (kind == Kind.SHAPE) preset.shape else preset.texture
    fun with(material: BrushMaterialSettings?) = if (kind == Kind.SHAPE) preset.copy(shape = material) else preset.copy(texture = material)
    fun pick(source: String, defaultStrength: Float) =
        onPreset(with(BrushMaterialSettings(source, current?.strength ?: defaultStrength, current?.scale ?: 1f)))

    val builtIn = BrushMaterialCatalog.entries(kind)
    val mine = remember(kind, added) { images.list(kind) }
    // An image the brush brought with it (from a brush file or a backup) is listed while it is picked.
    val own = current?.assetPath?.takeIf { it !in mine }
    val sources: List<String?> = listOf<String?>(null) + builtIn.map { it.source } + listOfNotNull(own) + mine
    val names = buildList {
        add(tr("None", "无"))
        builtIn.forEach { add(language.text(it.english, it.chinese)) }
        if (own != null) add(tr("Brush's own image", "笔刷自带的图片"))
        mine.forEachIndexed { index, _ -> add(tr("My image ${index + 1}", "我的图片 ${index + 1}")) }
        add(tr("Add from image…", "从图片添加…"))
    }
    val swatches by produceState<Map<String, ImageBitmap>>(emptyMap(), sources) {
        value = withContext(Dispatchers.Default) { sources.filterNotNull().mapNotNull { source -> swatch(source)?.let { source to it } }.toMap() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) { importImage(context, uri)?.let { bitmap -> try { images.add(kind, bitmap) } finally { bitmap.recycle() } } } }
                .onSuccess { path ->
                    if (path == null) onError(language.text("This image could not be read", "无法读取这张图片"))
                    else { added++; pick(path, if (kind == Kind.SHAPE) .5f else .95f) }
                }
                .onFailure { onError(it.message ?: language.text("This image could not be added", "无法添加这张图片")) }
        }
    }
    val label = if (kind == Kind.SHAPE) tr("Shape", "形状") else tr("Texture", "纹理")
    PropertyChoice(label, names, sources.indexOf(current?.source).coerceAtLeast(0), { index ->
        when {
            index == 0 -> onPreset(with(null))
            index == names.lastIndex -> picker.launch(arrayOf("image/*"))
            else -> sources[index]?.let { source -> pick(source, BrushMaterialCatalog.entry(source)?.defaultStrength ?: if (kind == Kind.SHAPE) .5f else .95f) }
        }
    }, picture = { index -> sources.getOrNull(index)?.let(swatches::get) })
    if (current == null) return
    var strength by remember(current) { mutableStateOf(current.strength * 100f) }
    var scale by remember(current) { mutableStateOf(current.scale * 100f) }
    // A texture's strength can follow pen pressure, with its own button as Size and Opacity have.
    val pressure = if (kind == Kind.TEXTURE) (if (current.pressureEnabled) DynamicsState.ON else DynamicsState.OFF) else null
    PropertyBar(tr("Strength", "强度"), strength, 0f..100f, { strength = it },
        { if (strength / 100f != current.strength) onPreset(with(current.copy(strength = (strength / 100f).coerceIn(0f, 1f)))) },
        { "${it.toInt()}" }, dynamics = pressure,
        onDynamics = pressure?.let { { onPreset(with(current.copy(pressureEnabled = !current.pressureEnabled))) } },
        onCancel = { strength = current.strength * 100f })
    if (kind == Kind.TEXTURE && current.pressureEnabled) {
        var amount by remember(current) { mutableStateOf(current.pressureAmount * 100f) }
        // How much more paper the lightest touch shows; a firm touch keeps Strength.
        PropertyBar(tr("Light pressure", "飞白笔压"), amount, 0f..100f, { amount = it },
            { if (amount / 100f != current.pressureAmount) onPreset(with(current.copy(pressureAmount = (amount / 100f).coerceIn(0f, 1f)))) },
            { "${it.toInt()}%" }, onCancel = { amount = current.pressureAmount * 100f })
    }
    PropertyBar(tr("Scale", "比例"), scale, BrushMaterials.MIN_SCALE * 100f..BrushMaterials.MAX_SCALE * 100f, { scale = it },
        { if (scale / 100f != current.scale) onPreset(with(current.copy(scale = (scale / 100f).coerceIn(BrushMaterials.MIN_SCALE, BrushMaterials.MAX_SCALE)))) },
        { "${it.toInt()}%" }, onCancel = { scale = current.scale * 100f })
}

/** A 48 px swatch of a built-in or user image; null when it cannot be read. */
private fun swatch(source: String): ImageBitmap? {
    val size = 48
    BrushMaterialCatalog.entry(source)?.let { entry ->
        val image = BrushMaterialCatalog.pixels(entry)
        val step = maxOf(1, image.width / size)
        val pixels = IntArray(size * size) { index ->
            val x = (index % size * step).coerceAtMost(image.width - 1); val y = (index / size * step).coerceAtMost(image.height - 1)
            image.argb[y * image.width + x] or (0xFF shl 24)
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source, bounds)
    if (bounds.outWidth <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = 1 }
    while (maxOf(bounds.outWidth, bounds.outHeight) / (options.inSampleSize * 2) >= size) options.inSampleSize *= 2
    return BitmapFactory.decodeFile(source, options)?.asImageBitmap()
}

/** The picked image, decoded at no more than twice [BrushMaterialImages.MAX_PIXELS] across; null when unreadable. */
private fun importImage(context: android.content.Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = 1 }
    while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > BrushMaterialImages.MAX_PIXELS * 2) options.inSampleSize *= 2
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
}

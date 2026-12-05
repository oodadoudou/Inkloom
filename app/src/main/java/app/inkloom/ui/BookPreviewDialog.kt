package app.inkloom.ui

import android.graphics.Bitmap
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.createBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import app.inkloom.document.BookBinding
import app.inkloom.document.BookCoverPages
import app.inkloom.document.ComicBinding
import app.inkloom.document.PageSpreads
import app.inkloom.document.SpreadHalf
import kotlinx.coroutines.launch
import app.inkloom.document.BookCoverType
import app.inkloom.document.BookFinish
import app.inkloom.document.BookMaterials
import app.inkloom.document.BookPaper
import app.inkloom.document.BookCamera
import app.inkloom.document.BookFace
import app.inkloom.document.BookGeometry
import app.inkloom.document.BookLayout
import app.inkloom.document.BookLeaf
import app.inkloom.document.BookStitch
import app.inkloom.document.CoverImageDecoder
import app.inkloom.document.CoverStyle
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.PageCropTransform
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private const val DEFAULT_PITCH = -28f
/** Degrees the book turns per pixel dragged: a full-width drag on the tablet is about one turn. */
private const val DRAG_DEGREES = .16f
private const val TEXTURE_WIDTH = 720
private const val PAPER = 0xFFFDFCF9.toInt()
private const val PAGE_EDGE = 0xFFEFEBE3.toInt()

/**
 * The notebook as a bound book in 3D (CSP's 3D preview for binding): it opens bound as the book's
 * setup says, spreads across both faces of their opening and the book's cover pages outside and
 * inside. Tap a page's outer side, drag it by its outer edge or use the arrows to turn it; drag
 * elsewhere to turn the book, pinch to zoom, double-tap to close or open it; the view saves as an image.
 */
@Composable
internal fun BookPreviewDialog(document: InkDocument, initialPage: Int?, assets: DocumentAssetService, language: UiLanguage, onDismiss: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    // The book's own binding side and first page, as its page setup has them.
    val (bookBinding, bookFirstLeft) = PageSpreads.binding(document)
    var binding by rememberSaveable { mutableStateOf(if (bookBinding == ComicBinding.RIGHT) BookBinding.RIGHT else BookBinding.LEFT) }
    var stitch by rememberSaveable { mutableStateOf(BookStitch.SIDE) }
    var cover by rememberSaveable { mutableStateOf(true) }
    var firstOnLeft by rememberSaveable { mutableStateOf(bookFirstLeft) }
    val spreads = document.pages.map { it.spread }
    // The book's cover pages (CSP's cover page and inside covers); covers it has no page for stay plain.
    val coverPages = app.inkloom.document.ComicCovers.bookCovers(document.pages)
    var coverType by rememberSaveable { mutableStateOf(BookCoverType.SOFT) }
    var coverFinish by rememberSaveable { mutableStateOf(BookFinish.COATED) }
    var paper by rememberSaveable { mutableStateOf(BookPaper.BOOK) }
    val materials = BookMaterials(coverType, coverFinish, paper)
    var yaw by rememberSaveable { mutableFloatStateOf(0f) }
    var pitch by rememberSaveable { mutableFloatStateOf(DEFAULT_PITCH) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    // A page's shape: a single page, else half a spread.
    val sample = document.pages.firstOrNull { !it.spread } ?: document.pages.first()
    val aspect = (PageCropTransform.visibleHeight(sample) / (PageCropTransform.visibleWidth(sample) / PageSpreads.slots(sample)).coerceAtLeast(1f)).coerceIn(.3f, 3f)
    fun layout() = BookLayout.leaves(spreads, cover, binding, firstOnLeft, coverPages)
    val leaves = remember(spreads, cover, firstOnLeft, binding, coverPages) { layout() }
    val geometry = remember(aspect, leaves.size, stitch, coverType, cover) {
        BookGeometry(aspect, leaves.size, stitch, hardCover = cover && coverType == BookCoverType.HARD)
    }
    var target by rememberSaveable { mutableIntStateOf(initialPage?.let { BookLayout.turnedFor(leaves, it) } ?: 0) }
    var position by remember { mutableFloatStateOf(target.toFloat()) }
    var lag by remember { mutableFloatStateOf(1f) }
    var lastOpen by remember { mutableIntStateOf(1) }
    // Counts releases of a dragged page, so one that falls back settles too.
    var settle by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, leaves, settle) {
        // Long jumps skip straight to the last leaf, which then turns.
        if (abs(target - position) > 1f) position = target - sign(target - position)
        if (position == target.toFloat()) return@LaunchedEffect
        lag = sign(target - position)
        Animatable(position).animateTo(target.toFloat(), tween((560 * abs(target - position)).toInt().coerceAtLeast(180), easing = FastOutSlowInEasing)) { position = value }
    }
    fun relayout(change: () -> Unit) {
        val page = BookLayout.pagesAt(leaves, target).firstOrNull()
        change()
        val next = layout()
        target = if (target == 0 || page == null) 0 else BookLayout.turnedFor(next, page)
        position = target.toFloat()
    }
    fun turnBy(step: Int) { target = (target + step).coerceIn(0, leaves.size) }
    // The page on the right turns over to the left: forwards for left binding, back for right binding.
    fun turnRightPage() = turnBy(if (binding == BookBinding.LEFT) 1 else -1)
    fun turnLeftPage() = turnBy(if (binding == BookBinding.LEFT) -1 else 1)
    fun toggleOpen() {
        if (target in 1 until leaves.size) { lastOpen = target; target = 0 } else target = lastOpen.coerceIn(1, (leaves.size - 1).coerceAtLeast(1))
    }

    val images = rememberBookImages(document, leaves, target, assets, aspect, paper)
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The view as it is now, at twice the screen's pixels, as a PNG.
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri == null || viewSize.width <= 0) return@rememberLauncherForActivityResult
        val scale = minOf(2f, 4096f / maxOf(viewSize.width, viewSize.height))
        val w = (viewSize.width * scale).roundToInt(); val h = (viewSize.height * scale).roundToInt()
        val image = createBitmap(w, h)
        val canvas = android.graphics.Canvas(image).apply { drawColor(app.inkloom.ui.theme.Workspace.toArgb()) }
        BookPreviewRenderer.draw(canvas, w.toFloat(), h.toFloat(), BookScene(geometry, leaves, binding, position, lag, BookCamera(yaw, pitch), zoom, materials),
            images::face, PAGE_EDGE, images.coverArgb, images.spine)
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false)
            }
            image.recycle()
            if (!saved) android.widget.Toast.makeText(context, tr("Could not save the image", "无法保存图片"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    // The page turns as a movie: every leaf over in turn, seen as the view is now.
    var recording by remember { mutableStateOf<Float?>(null) }
    val movieSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri == null || viewSize.width <= 0 || recording != null) return@rememberLauncherForActivityResult
        val camera = BookCamera(yaw, pitch); val shownZoom = zoom; val width = viewSize.width * 2; val height = viewSize.height * 2
        recording = 0f
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openFileDescriptor(uri, "w")!!.use { file ->
                        val faces = BookFaceCache(document, assets, images)
                        try {
                            BookPreviewVideo.write(width, height, leaves.size, file.fileDescriptor, app.inkloom.ui.theme.Workspace.toArgb(),
                                { at -> BookScene(geometry, leaves, binding, at, 1f, camera, shownZoom, materials) },
                                { canvas, w, h, scene -> BookPreviewRenderer.draw(canvas, w, h, scene, faces::face, PAGE_EDGE, images.coverArgb, images.spine) }
                            ) { done, total -> recording = done / total.coerceAtLeast(1).toFloat() }
                        } finally { faces.release() }
                    }
                }.isSuccess
            }
            recording = null
            if (!saved) android.widget.Toast.makeText(context, tr("Could not save the movie", "无法保存影片"), android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val shown = BookLayout.pagesAt(leaves, target)
    val spread = when {
        target == 0 -> tr("Front cover", "封面")
        target == leaves.size -> tr("Back cover", "封底")
        shown.isEmpty() -> tr("Inside cover", "封二")
        else -> tr("Page ", "第 ") + shown.joinToString("–") { app.inkloom.document.BookPageNumbers.label(document, it) ?: "${it + 1}" } +
            app.inkloom.document.BookPageNumbers.count(document).let { tr(" of $it", " 页，共 $it 页") }
    }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        StudioDialogFrame(Modifier.fillMaxWidth(.94f).fillMaxHeight(.92f), title = { Text(tr("3D book preview — ${document.title}", "3D 书本预览 — ${document.title}")) }, footer = {
            IconButton(::turnLeftPage) { Icon(InkloomIcons.ChevronLeft, tr("Turn the left page", "翻左页")) }
            IconButton(::turnRightPage) { Icon(InkloomIcons.ChevronRight, tr("Turn the right page", "翻右页")) }
            Text(spread, Modifier.width(150.dp))
            BookPageField(language) { input -> app.inkloom.document.BookPageNumbers.find(document, input)?.let { target = BookLayout.turnedFor(leaves, it) } }
            Spacer(Modifier.weight(1f))
            IconButton({ saver.launch("${document.title.ifBlank { "Book" }}.png") }, enabled = viewSize.width > 0) {
                Icon(InkloomIcons.Download, tr("Save view as image", "将视图保存为图片"))
            }
            recording?.let { done -> androidx.compose.material3.CircularProgressIndicator(progress = { done }, Modifier.padding(12.dp).size(24.dp)) }
                ?: IconButton({ movieSaver.launch("${document.title.ifBlank { "Book" }}.mp4") }, enabled = viewSize.width > 0 && leaves.isNotEmpty()) {
                    Icon(InkloomIcons.Film, tr("Save page turns as a movie", "将翻页保存为影片"))
                }
            TextButton(onDismiss) { Text(tr("Close", "关闭")) }
        }) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioSegmented(listOf(tr("Left binding", "左侧装订"), tr("Right binding", "右侧装订")), binding.ordinal,
                        { relayout { binding = BookBinding.entries[it] } }, Modifier.width(250.dp))
                    StudioSegmented(listOf(tr("Side stitch", "平订"), tr("Saddle stitch", "骑马订")), stitch.ordinal, { stitch = BookStitch.entries[it] }, Modifier.width(250.dp))
                    StudioCheckRow(tr("Cover", "封面"), cover, { relayout { cover = it } })
                    StudioCheckRow(tr("First page on the left", "首页在左"), firstOnLeft, { relayout { firstOnLeft = it } })
                    StudioButton(tr("Reset view", "重置视角"), { yaw = 0f; pitch = DEFAULT_PITCH; zoom = 1f })
                }
                // As Clip Studio Share's 3D books: cover stiffness and finish, and the inside paper.
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudioSegmented(listOf(tr("Softcover", "平装"), tr("Hardcover", "精装")), coverType.ordinal, { coverType = BookCoverType.entries[it] }, Modifier.width(220.dp))
                    StudioSegmented(listOf(tr("No finish", "无覆膜"), tr("Coated", "哑光覆膜"), tr("Gloss", "亮光覆膜")), coverFinish.ordinal,
                        { coverFinish = BookFinish.entries[it] }, Modifier.width(300.dp))
                    StudioSegmented(listOf(tr("Book paper", "书写纸"), tr("Coated paper", "铜版纸")), paper.ordinal, { paper = BookPaper.entries[it] }, Modifier.width(240.dp))
                }
                Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(app.inkloom.ui.theme.Workspace)
                    .semantics { contentDescription = tr("3D book", "3D 书本"); stateDescription = spread }
                    .onSizeChanged { viewSize = it }
                    .pointerInput(binding, leaves.size) {
                        bookGestures(binding, { target }, leaves.size,
                            orbit = { pan, change ->
                                yaw = (yaw + pan.x * DRAG_DEGREES) % 360f; pitch = (pitch + pan.y * DRAG_DEGREES).coerceIn(-85f, 85f); zoom = (zoom * change).coerceIn(.4f, 4f)
                            },
                            drag = { base, direction, progress -> lag = direction.toFloat(); position = base + direction * progress },
                            release = { landed -> target = landed; settle++ })
                    }
                    .pointerInput(binding, leaves.size) {
                        detectTapGestures(onDoubleTap = { toggleOpen() }, onTap = { tap ->
                            if (tap.x > size.width * .6f) turnRightPage() else if (tap.x < size.width * .4f) turnLeftPage()
                        })
                    }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val scene = BookScene(geometry, leaves, binding, position, lag, BookCamera(yaw, pitch), zoom, materials)
                        drawIntoCanvas { BookPreviewRenderer.draw(it.nativeCanvas, size.width, size.height, scene, images::face, PAGE_EDGE, images.coverArgb, images.spine) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookPageField(language: UiLanguage, onPage: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(text) {
        if (text.isBlank()) return@LaunchedEffect
        delay(450)
        onPage(text)
    }
    StudioTextField(text, { value -> text = value.take(8) }, language.text("Go to page", "转到页"), Modifier.width(110.dp))
}

/** Textures for the book's faces: the cover, plain sides, the spine and the pages near the opening, rendered off the main thread. */
private class BookImages(val coverArgb: Int, val cover: Bitmap, val back: Bitmap, val inside: Bitmap, val blank: Bitmap, val pages: Map<BookFace.Page, Bitmap>,
                         val spine: Bitmap, val grain: Bitmap?) {
    fun face(face: BookFace): Bitmap = when (face) {
        BookFace.FrontCover -> cover
        BookFace.BackCover -> back
        BookFace.InsideCover -> inside
        BookFace.Blank -> blank
        is BookFace.Page -> pages[face] ?: blank
    }
}

@Composable
private fun rememberBookImages(document: InkDocument, leaves: List<BookLeaf>, target: Int, assets: DocumentAssetService, aspect: Float,
                               paper: BookPaper): BookImages {
    val width = TEXTURE_WIDTH; val height = (TEXTURE_WIDTH * aspect).roundToInt()
    val light = document.coverStyle in setOf(CoverStyle.MINIMAL, CoverStyle.PAPER, CoverStyle.GRID, CoverStyle.WHITE, CoverStyle.WHITE_GRID)
    val coverArgb = if (light) 0xFFF4F4F4.toInt() else document.coverArgb.toInt()
    val plain = remember(width, height, coverArgb) {
        fun filled(argb: Int) = createBitmap(width, height).apply { eraseColor(argb) }
        Triple(filled(PAPER), filled(0xFFF4F1EA.toInt()), filled(coverArgb))
    }
    val cover by produceState(plain.third, document.id, document.title, document.coverImagePath, coverArgb) {
        value = withContext(Dispatchers.IO) { runCatching { renderCover(document, coverArgb, light, width, height) }.getOrDefault(plain.third) }
    }
    val pages = remember(document.id, paper) { mutableStateMapOf<BookFace.Page, Bitmap>() }
    val spine = remember(document.title, coverArgb, light, width) { renderSpine(document.title, coverArgb, light, width) }
    // Book paper shows a faint fibre; coated paper is smooth.
    val grain = remember(paper) { if (paper == BookPaper.BOOK) paperGrain() else null }
    LaunchedEffect(document, leaves, target, paper) {
        // The leaves near the opening, and the cover leaves, whose faces may be the book's cover pages.
        val near = ((target - 3)..(target + 2)).mapNotNull(leaves::getOrNull) + listOfNotNull(leaves.firstOrNull(), leaves.lastOrNull())
        val wanted = near.flatMap { listOf(it.front, it.back) }.filterIsInstance<BookFace.Page>().toSet()
        pages.keys.filter { it !in wanted }.forEach { pages.remove(it) }
        val center = BookLayout.pagesAt(leaves, target).firstOrNull() ?: 0
        wanted.groupBy { it.index }.entries.sortedBy { abs(it.key - center) }.forEach { (index, faces) ->
            if (faces.all { it in pages }) return@forEach
            val page = document.pages.getOrNull(index) ?: return@forEach
            // A spread renders at twice the width and gives one half to each face.
            val rendered = withContext(Dispatchers.IO) {
                runCatching {
                    if (!page.spread) mapOf<SpreadHalf?, Bitmap>(null to fitted(assets.renderPageBitmap(page, width), width, height, grain))
                    else fitted(assets.renderPageBitmap(page, width * 2), width * 2, height, grain).let { whole ->
                        mapOf<SpreadHalf?, Bitmap>(SpreadHalf.LEFT to Bitmap.createBitmap(whole, 0, 0, width, height),
                            SpreadHalf.RIGHT to Bitmap.createBitmap(whole, width, 0, width, height)).also { whole.recycle() }
                    }
                }.getOrNull()
            } ?: return@forEach
            faces.forEach { face -> rendered[face.half]?.let { pages[face] = it } }
        }
    }
    return BookImages(coverArgb, cover, plain.third, plain.second, plain.first, pages, spine, grain)
}

/**
 * Every face of the book for the movie, rendered as the turn reaches it on the calling thread: the
 * last few kept, older ones released. Covers and blank sides come from the preview's own images.
 */
private class BookFaceCache(private val document: InkDocument, private val assets: DocumentAssetService, private val images: BookImages) {
    private val kept = object : LinkedHashMap<BookFace.Page, Bitmap>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<BookFace.Page, Bitmap>): Boolean =
            (size > KEPT_FACES).also { if (it) eldest.value.recycle() }
    }

    fun face(face: BookFace): Bitmap = if (face !is BookFace.Page) images.face(face)
        else kept[face] ?: render(face)?.also { kept[face] = it } ?: images.blank

    private fun render(face: BookFace.Page): Bitmap? {
        val page = document.pages.getOrNull(face.index) ?: return null
        val width = images.blank.width; val height = images.blank.height
        return runCatching {
            if (!page.spread) fitted(assets.renderPageBitmap(page, width), width, height, images.grain)
            else fitted(assets.renderPageBitmap(page, width * 2), width * 2, height, images.grain).let { whole ->
                Bitmap.createBitmap(whole, if (face.half == SpreadHalf.RIGHT) width else 0, 0, width, height).also { whole.recycle() }
            }
        }.getOrNull()
    }

    fun release() { kept.values.forEach(Bitmap::recycle); kept.clear() }

    private companion object { const val KEPT_FACES = 16 }
}

/** A tile of fine paper grain for book paper. */
private fun paperGrain(): Bitmap {
    val image = app.inkloom.brushpresetv5.BrushSourceImages.generate(app.inkloom.brushpresetv5.BuiltInBrushSource.FINE_GRAIN)
    return Bitmap.createBitmap(image.argb, image.width, image.height, Bitmap.Config.ARGB_8888)
}

/** The spine in the cover colour with the title along it (head on the left, top towards the front cover). */
private fun renderSpine(title: String, argb: Int, light: Boolean, length: Int): Bitmap {
    val thickness = (length / 9).coerceAtLeast(24)
    val out = createBitmap(length, thickness).apply { eraseColor(argb) }
    val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = if (light) 0xDD222222.toInt() else 0xEEFFFFFF.toInt(); textSize = thickness * .55f
    }
    val text = TextUtils.ellipsize(title, paint, length * .8f, TextUtils.TruncateAt.END).toString()
    android.graphics.Canvas(out).drawText(text, length * .08f, thickness / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
    return out
}

/** A page image letterboxed onto paper at the book's page shape, with the paper's fibre when [grain] is given. */
private fun fitted(source: Bitmap, width: Int, height: Int, grain: Bitmap? = null): Bitmap =
    createBitmap(width, height).apply {
        eraseColor(PAPER)
        val canvas = android.graphics.Canvas(this)
        drawFitted(canvas, source, width, height)
        if (grain != null) canvas.drawPaint(android.graphics.Paint().apply {
            shader = android.graphics.BitmapShader(grain, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
            blendMode = android.graphics.BlendMode.MULTIPLY; alpha = 22
        })
    }

/** Draws [source] centred and scaled to fit, then releases it. */
private fun drawFitted(canvas: android.graphics.Canvas, source: Bitmap, width: Int, height: Int) {
    val scale = minOf(width / source.width.toFloat(), height / source.height.toFloat())
    val w = source.width * scale; val h = source.height * scale
    canvas.drawBitmap(source, null, android.graphics.RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f),
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    source.recycle()
}

private fun renderCover(document: InkDocument, argb: Int, light: Boolean, width: Int, height: Int): Bitmap {
    val out = createBitmap(width, height).apply { eraseColor(argb) }
    val canvas = android.graphics.Canvas(out)
    val image = document.coverImagePath?.takeIf { document.coverStyle == CoverStyle.CUSTOM_IMAGE }?.let { CoverImageDecoder.decode(java.io.File(it), 1024) }
    if (image != null) { drawFitted(canvas, image, width, height); return out }
    val ink = if (light) 0xDD222222.toInt() else 0xEEFFFFFF.toInt()
    val rule = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ink; strokeWidth = width * .004f; alpha = 110 }
    canvas.drawLine(width * .14f, height * .36f, width * .86f, height * .36f, rule)
    val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = width * .075f; textAlign = android.graphics.Paint.Align.CENTER }
    val title = TextUtils.ellipsize(document.title, paint, width * .76f, TextUtils.TruncateAt.END).toString()
    canvas.drawText(title, width / 2f, height * .32f, paint)
    return out
}

package app.inkloom.document

import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Animation export, as CSP's File > Export animation > Animated GIF: one frame per cel, each held
 * for its timeline duration at the folder's frame rate, rendered with the page's paper and the
 * other layers exactly as an image export would (onion skin is display only and never included).
 */
/** Animation export file types, as CSP's Export animation offers them. */
enum class AnimationExportFormat(val mimeType: String, val extension: String) {
    GIF("image/gif", "gif"), MP4("video/mp4", "mp4"), APNG("image/apng", "png"),
    /** Every frame side by side in one PNG, with an Aseprite-style JSON of their rectangles and times, zipped. */
    SHEET("application/zip", "zip"),
    /** CSP's Image sequence: every frame as a numbered image, zipped; see [AnimationSequenceExport]. */
    PNG_SEQUENCE("application/zip", "zip"),
    /** CSP's Animated WebP. */
    WEBP("image/webp", "webp"),
}

object AnimationExport {
    data class Frame(val page: InkPage, val celId: String, val delayCentiseconds: Int)

    /**
     * The pages to render in playing order ([all]: every cel in timeline order, ignoring the play order
     * and tag); rounding is carried over so the total length stays right.
     */
    fun frames(page: InkPage, folderId: String, all: Boolean = false): List<Frame> {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return emptyList()
        var carry = 0.0
        return (if (all) folder.cels else folder.played).filter { cel -> cel.isEmpty || page.layers.any { it.id == cel.layerId } }.map { cel ->
            val exact = cel.frames * 100.0 / folder.frameRate + carry
            val delay = exact.roundToInt().coerceAtLeast(2)
            carry = exact - delay
            Frame(AnimationEdits.show(page, folderId, cel.layerId), cel.layerId, delay)
        }
    }

    /** One frame's ARGB pixels at [width]: pixel art renders at its own size and is enlarged as hard squares. */
    class Rendered(val pixels: IntArray, val width: Int, val height: Int)

    fun render(assets: DocumentAssetService, page: InkPage, width: Int, state: FrameState? = null, transparent: Boolean = false): Rendered {
        val native = if (page.pixelArt) PagePngExportSize.from(page) else null
        val renderWidth = native?.width ?: width.coerceIn(16, 2048)
        val bitmap = if (state == null) assets.renderPageBitmap(page, renderWidth) else AnimationFrameRenderer.bitmap(assets, page, state, renderWidth, transparent)
        try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val factor = if (native == null) 1 else pixelScale(native.width, native.height, width)
            // Wide (2:1) or tall (1:2) pixels stretch one side by two more.
            val fx = factor * if (native != null && page.pixelAspect >= 2f) 2 else 1
            val fy = factor * if (native != null && page.pixelAspect <= .5f) 2 else 1
            val whole = if (fx == 1 && fy == 1) Rendered(pixels, bitmap.width, bitmap.height)
            else Rendered(app.inkloom.pixel.PixelOps.scale(pixels, bitmap.width, bitmap.height, fx, fy), bitmap.width * fx, bitmap.height * fy)
            return outputFrame(whole, page.animationProject.outputFrame)
        } finally { bitmap.recycle() }
    }

    /** CSP's output frame: an export shows only that part of the page (the overflow frame is the rest). */
    fun outputFrame(frame: Rendered, area: PageArea): Rendered {
        if (area.isWhole) return frame
        val left = (area.left.coerceIn(0f, 1f) * frame.width).toInt(); val top = (area.top.coerceIn(0f, 1f) * frame.height).toInt()
        val right = (area.right.coerceIn(0f, 1f) * frame.width).toInt().coerceAtLeast(left + 1).coerceAtMost(frame.width)
        val bottom = (area.bottom.coerceIn(0f, 1f) * frame.height).toInt().coerceAtLeast(top + 1).coerceAtMost(frame.height)
        val w = right - left; val h = bottom - top
        return Rendered(IntArray(w * h) { i -> frame.pixels[(top + i / w) * frame.width + left + i % w] }, w, h)
    }

    /** The whole-number scale nearest [width] for a [nativeWidth] × [nativeHeight] picture, kept within 2048 px a side. */
    fun pixelScale(nativeWidth: Int, nativeHeight: Int, width: Int): Int =
        (width / nativeWidth.coerceAtLeast(1)).coerceIn(1, maxOf(1, 2048 / maxOf(nativeWidth, nativeHeight, 1)))

    /**
     * The clip's frames as runs of identical frames with their hundredths of a second: one animation
     * folder, or [AnimationClock.WHOLE_PAGE] for every folder on the page clock.
     */
    fun runs(page: InkPage, clip: String): List<Pair<FrameRun, Int>> {
        val runs = AnimationClock.runs(AnimationClock.states(page, clip))
        return runs.zip(AnimationClock.delaysCentiseconds(runs, AnimationClock.frameRate(page, clip)))
    }

    /** The export's images as runs of identical frames with their hundredths of a second, by CSP's range and frame rate. */
    fun runs(page: InkPage, clip: String, options: AnimationExportOptions): List<Pair<FrameRun, Int>> =
        AnimationExportFrames.states(page, clip, options).let { (states, rate) -> AnimationExportFrames.runs(states, rate) }

    /** CSP's Animated GIF: size, range, frame rate, loop count, dithering and transparency; [onProgress] gets the frames done so far. */
    fun writeGif(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, out: OutputStream, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val frames = runs(page, clip, options)
        require(frames.isNotEmpty()) { "The animation has no cels" }
        var encoder: GifEncoder? = null
        frames.forEachIndexed { index, (run, delay) ->
            val rendered = render(assets, page, options.width, run.state, options.transparency)
            (encoder ?: GifEncoder(out, rendered.width, rendered.height, options.loops, options.dithering).also { encoder = it }).addFrame(rendered.pixels, delay)
            onProgress(index + 1, frames.size)
        }
        requireNotNull(encoder).finish()
    }

    /** The animation as an animated PNG: full colour and alpha, each frame for its own time. */
    fun writeApng(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, out: OutputStream) {
        val frames = runs(page, clip, options)
        require(frames.isNotEmpty()) { "The animation has no cels" }
        val rendered = frames.map { (run, _) -> render(assets, page, options.width, run.state, options.transparency) }
        ApngEncoder.write(out, rendered.map { it.pixels }, rendered.first().width, rendered.first().height, frames.map { it.second * 10 })
    }

    /** CSP's Animated WebP: size, range, frame rate, transparency, and lossless or a lossy quality. */
    fun writeWebp(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, out: OutputStream) {
        val frames = runs(page, clip, options)
        require(frames.isNotEmpty()) { "The animation has no cels" }
        val rendered = frames.map { (run, _) -> render(assets, page, options.width, run.state, options.transparency) }
        AnimatedWebpEncoder.write(out, rendered.map { it.pixels }, rendered.first().width, rendered.first().height, frames.map { it.second * 10 },
            options.loops, options.webpLossless, options.webpQuality, options.transparency)
    }

    /** Frames per row of a sprite sheet. */
    const val SHEET_COLUMNS = 8

    /** The sprite sheet's frame rectangles and times as JSON, in the layout sprite tools and game engines read. */
    fun sheetJson(frameWidth: Int, frameHeight: Int, delaysMs: List<Int>, image: String, scale: Int): String {
        val columns = minOf(delaysMs.size, SHEET_COLUMNS).coerceAtLeast(1)
        val rows = (delaysMs.size + columns - 1) / columns
        val frames = delaysMs.indices.joinToString(",\n") { f ->
            val x = (f % columns) * frameWidth; val y = (f / columns) * frameHeight
            """    {"filename": "frame $f", "frame": {"x": $x, "y": $y, "w": $frameWidth, "h": $frameHeight}, "duration": ${delaysMs[f]}}"""
        }
        val quoted = "\"" + image.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return "{\n  \"frames\": [\n$frames\n  ],\n  \"meta\": {\"image\": $quoted, \"size\": {\"w\": ${frameWidth * columns}, \"h\": ${frameHeight * rows}}, \"scale\": \"$scale\"}\n}\n"
    }

    /** Every frame on one sheet ([SHEET_COLUMNS] a row) plus its JSON, zipped as [name].png and [name].json. */
    fun writeSheet(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, name: String, out: OutputStream) {
        val frames = runs(page, clip, options)
        require(frames.isNotEmpty()) { "The animation has no cels" }
        val rendered = frames.map { (run, _) -> render(assets, page, options.width, run.state, options.transparency) }
        val w = rendered.first().width; val h = rendered.first().height
        val columns = minOf(rendered.size, SHEET_COLUMNS)
        val rows = (rendered.size + columns - 1) / columns
        val sheet = android.graphics.Bitmap.createBitmap(w * columns, h * rows, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            rendered.forEachIndexed { index, frame -> sheet.setPixels(frame.pixels, 0, w, (index % columns) * w, (index / columns) * h, w, h) }
            val scale = if (page.pixelArt) w / PagePngExportSize.from(page).width.coerceAtLeast(1) else 1
            java.util.zip.ZipOutputStream(out).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("$name.png")); sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
                zip.putNextEntry(java.util.zip.ZipEntry("$name.json"))
                zip.write(sheetJson(w, h, frames.map { it.second * 10 }, "$name.png", scale).toByteArray()); zip.closeEntry()
            }
        } finally { sheet.recycle() }
    }
}

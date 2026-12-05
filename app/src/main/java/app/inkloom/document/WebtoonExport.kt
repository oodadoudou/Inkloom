package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a notebook as webtoon slices: numbered PNGs in one zip, cut from the running strip of its
 * pages drawn [width] pixels wide. Only one page render and one slice are held at a time.
 */
object WebtoonExport {
    fun write(assets: DocumentAssetService, document: InkDocument, width: Int, sliceHeight: Int, output: OutputStream,
              onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        write(assets, document, WebtoonExportOptions(width, divideHeight = sliceHeight), output, onProgress)

    /** CSP's Export webtoon with [options]: format, width, page range and how the images are cut. */
    fun write(assets: DocumentAssetService, document: InkDocument, options: WebtoonExportOptions, output: OutputStream,
              onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val width = options.width
        require(width in WebtoonSlices.WIDTH_RANGE) { "Width must be ${WebtoonSlices.WIDTH_RANGE.first}–${WebtoonSlices.WIDTH_RANGE.last} px" }
        if (options.layout == WebtoonLayout.DIVIDE) require(options.divideHeight in WebtoonSlices.SLICE_RANGE) {
            "Height must be ${WebtoonSlices.SLICE_RANGE.first}–${WebtoonSlices.SLICE_RANGE.last} px" }
        // Movie layers show the frame the canvas shows, as in the image exports.
        val chosen = document.pages.drop(options.firstPage).take((options.lastPage - options.firstPage + 1).coerceAtLeast(0)).map { MovieFrames.shown(assets, it) }
        require(chosen.isNotEmpty()) { "Nothing to export" }
        val heights = chosen.map { WebtoonSlices.pageHeight(PageCropTransform.visibleWidth(it), PageCropTransform.visibleHeight(it), width) }
        val slices = WebtoonSlices.plan(heights, options.layout, options.divideHeight)
        require(slices.all { it.height.toLong() * width <= MAX_IMAGE_PIXELS }) { "One image would be too large; divide it vertically" }
        val pages = PageCursor(assets, chosen, width)
        try {
            ZipOutputStream(output.buffered()).use { zip ->
                // PNG and JPEG are already compressed.
                zip.setLevel(Deflater.NO_COMPRESSION)
                slices.forEach { slice ->
                    val image = Bitmap.createBitmap(width, slice.height, Bitmap.Config.ARGB_8888)
                    try {
                        image.eraseColor(Color.WHITE)
                        val canvas = Canvas(image)
                        slice.segments.forEach { segment -> draw(canvas, pages.render(segment.pageIndex), segment, width) }
                        zip.putNextEntry(ZipEntry(WebtoonSlices.entryName(document.title, slice.index, slices.size, options.format.extension)))
                        val format = if (options.format == WebtoonFormat.JPEG) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                        check(image.compress(format, options.quality.coerceIn(1, 100), zip)) { "Could not encode image ${slice.index + 1}" }
                        zip.closeEntry()
                    } finally { image.recycle() }
                    onProgress(slice.index + 1, slices.size)
                }
            }
        } finally { pages.close() }
    }

    /** The largest image written, in pixels (a continuous page of a long episode must be divided). */
    private const val MAX_IMAGE_PIXELS = 40_000_000L

    private fun draw(canvas: Canvas, page: Bitmap, segment: WebtoonSegment, width: Int) {
        // The renderer may round a page a row shorter than planned; never read past its bottom.
        val rows = minOf(segment.height, page.height - segment.sourceTop)
        if (rows <= 0) return
        canvas.drawBitmap(page, Rect(0, segment.sourceTop, minOf(width, page.width), segment.sourceTop + rows),
            Rect(0, segment.targetTop, width, segment.targetTop + rows), null)
    }

    /** Renders pages on demand, keeping only the latest. */
    private class PageCursor(private val assets: DocumentAssetService, private val pages: List<InkPage>, private val width: Int) {
        private var index = -1
        private var bitmap: Bitmap? = null

        fun render(pageIndex: Int): Bitmap {
            bitmap?.takeIf { index == pageIndex }?.let { return it }
            close()
            return assets.renderPageBitmap(pages[pageIndex], width).also { bitmap = it; index = pageIndex }
        }

        fun close() { bitmap?.recycle(); bitmap = null; index = -1 }
    }
}

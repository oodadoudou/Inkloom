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
              onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        require(width in WebtoonSlices.WIDTH_RANGE) { "Width must be ${WebtoonSlices.WIDTH_RANGE.first}–${WebtoonSlices.WIDTH_RANGE.last} px" }
        require(sliceHeight in WebtoonSlices.SLICE_RANGE) { "Height must be ${WebtoonSlices.SLICE_RANGE.first}–${WebtoonSlices.SLICE_RANGE.last} px" }
        require(document.pages.isNotEmpty()) { "Nothing to export" }
        val heights = document.pages.map { WebtoonSlices.pageHeight(PageCropTransform.visibleWidth(it), PageCropTransform.visibleHeight(it), width) }
        val slices = WebtoonSlices.plan(heights, sliceHeight)
        val pages = PageCursor(assets, document.pages, width)
        try {
            ZipOutputStream(output.buffered()).use { zip ->
                // PNG is already compressed.
                zip.setLevel(Deflater.NO_COMPRESSION)
                slices.forEach { slice ->
                    val image = Bitmap.createBitmap(width, slice.height, Bitmap.Config.ARGB_8888)
                    try {
                        image.eraseColor(Color.WHITE)
                        val canvas = Canvas(image)
                        slice.segments.forEach { segment -> draw(canvas, pages.render(segment.pageIndex), segment, width) }
                        zip.putNextEntry(ZipEntry(WebtoonSlices.entryName(document.title, slice.index, slices.size)))
                        check(image.compress(Bitmap.CompressFormat.PNG, 100, zip)) { "Could not encode image ${slice.index + 1}" }
                        zip.closeEntry()
                    } finally { image.recycle() }
                    onProgress(slice.index + 1, slices.size)
                }
            }
        } finally { pages.close() }
    }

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

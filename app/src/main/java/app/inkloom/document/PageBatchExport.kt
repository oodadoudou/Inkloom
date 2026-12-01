package app.inkloom.document

import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Every page of a notebook as images (flat, or layered PSD/PSB/Clip Studio, one .clip per page) in one zip, one page at a time through the per-page
 * export, named by page number so the files sort in page order.
 */
internal class PageBatchExport(private val directory: File, private val exportPage: (InkPage, File, PageRasterExportOptions) -> Unit) {
    fun write(document: InkDocument, output: OutputStream, options: PageRasterExportOptions) {
        require(options.format in FORMATS) { "Batch export writes PNG, JPEG, TIFF, PSD, PSB or Clip Studio" }
        require(document.pages.isNotEmpty()) { "Nothing to export" }
        // Each page keeps its own size; pixel art stays at its native pixels.
        val pageOptions = options.copy(width = null, height = null)
        // Page numbers go on first, so a split spread keeps the number of each half.
        val pages = PageOutput.pages(document, options.pageOutput, options.comicMarks)
            .flatMap { if (options.splitSpreads) PageSpreads.exportPages(document, it) else listOf(it) }
        require(pages.isNotEmpty()) { "No pages in this range" }
        ZipOutputStream(output.buffered()).use { zip ->
            // PNG and JPEG are already compressed; TIFF is raw and shrinks well.
            zip.setLevel(if (options.format in COMPRESSED) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION)
            pages.forEachIndexed { index, page ->
                val file = File.createTempFile("batch-page-", ".${options.format.extension}", directory)
                try {
                    try { exportPage(page, file, pageOptions) } catch (error: Exception) {
                        throw IllegalStateException("Page ${index + 1}: ${error.message ?: error.javaClass.simpleName}", error)
                    }
                    zip.putNextEntry(ZipEntry(PageOutput.fileName(options.pageOutput.prefix, index, pages.size, options.format.extension)))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                } finally { file.delete() }
            }
        }
    }

    companion object {
        /** The flat formats a batch can hold. */
        val FORMATS = listOf(RasterFileFormat.PNG, RasterFileFormat.JPEG, RasterFileFormat.TIFF, RasterFileFormat.CMYK_TIFF,
            RasterFileFormat.PSD, RasterFileFormat.PSB, RasterFileFormat.CLIP)
        private val COMPRESSED = setOf(RasterFileFormat.PNG, RasterFileFormat.JPEG)

        /** `001.png` for page 1 of up to 999; wider numbers for longer notebooks. */
        fun entryName(index: Int, count: Int, extension: String): String {
            require(index in 0 until count)
            val digits = maxOf(3, count.toString().length)
            return "${(index + 1).toString().padStart(digits, '0')}.$extension"
        }
    }
}

package app.inkloom.document

import java.io.File
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One flat image per layer comp in one zip, each rendered by the per-page export. */
internal class LayerCompExport(private val directory: File, private val exportPage: (InkPage, File, PageRasterExportOptions) -> Unit) {
    fun write(page: InkPage, output: OutputStream, options: PageRasterExportOptions = PageRasterExportOptions()) {
        require(options.format in PageBatchExport.FORMATS) { "Layer comps export as PNG, JPEG or TIFF" }
        require(page.layerComps.isNotEmpty()) { "No layer comps to export" }
        ZipOutputStream(output.buffered()).use { zip ->
            zip.setLevel(if (options.format == RasterFileFormat.PNG || options.format == RasterFileFormat.JPEG) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION)
            page.layerComps.forEachIndexed { index, comp ->
                val file = File.createTempFile("layer-comp-", ".${options.format.extension}", directory)
                try {
                    try { exportPage(LayerComps.apply(page, comp), file, options) } catch (error: Exception) {
                        throw IllegalStateException("${comp.name}: ${error.message ?: error.javaClass.simpleName}", error)
                    }
                    zip.putNextEntry(ZipEntry(entryName(index, page.layerComps.size, comp.name, options.format.extension)))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                } finally { file.delete() }
            }
        }
    }

    companion object {
        /** `01 Name.png`: numbered in palette order, with characters file systems refuse replaced. */
        fun entryName(index: Int, count: Int, name: String, extension: String): String {
            val number = (index + 1).toString().padStart(maxOf(2, count.toString().length), '0')
            val safe = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimStart('.').take(48)
            return if (safe.isEmpty()) "$number.$extension" else "$number $safe.$extension"
        }
    }
}

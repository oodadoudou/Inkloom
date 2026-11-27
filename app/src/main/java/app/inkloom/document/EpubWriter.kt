package app.inkloom.document

import java.io.Closeable
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * A fixed-layout EPUB streamed into a zip: the uncompressed `mimetype` first, then the container,
 * then each page's image and XHTML as it is added, and the package, navigation and NCX at the
 * end. Only the page list (sizes and names) stays in memory.
 */
internal class EpubWriter(output: OutputStream, private val book: EpubBook) : Closeable {
    private val zip = ZipOutputStream(output.buffered())
    private val pages = mutableListOf<EpubPage>()
    private var finished = false

    init {
        val type = EpubPackage.MIMETYPE.toByteArray(Charsets.US_ASCII)
        zip.putNextEntry(ZipEntry("mimetype").apply {
            method = ZipEntry.STORED; size = type.size.toLong(); compressedSize = size; crc = CRC32().also { it.update(type) }.value
        })
        zip.write(type); zip.closeEntry()
        text("META-INF/container.xml", EpubPackage.container())
    }

    /**
     * Adds the next page in reading order. [writeImage] writes its encoded image ([extension],
     * [mime]) of [width] × [height] pixels; it is stored as it is, already compressed.
     */
    fun addPage(extension: String, mime: String, width: Int, height: Int, side: EpubSide, label: String, writeImage: (OutputStream) -> Unit) {
        check(!finished)
        require(width > 0 && height > 0)
        val page = EpubPage(pages.size + 1, "", mime, width, height, side, label).let { it.copy(image = "${it.id}.$extension") }
        zip.setLevel(Deflater.NO_COMPRESSION)
        zip.putNextEntry(ZipEntry("OEBPS/images/${page.image}"))
        writeImage(NonClosing(zip))
        zip.closeEntry()
        text("OEBPS/${page.document}", EpubPackage.page(book, page))
        pages += page
    }

    /** Writes the package, navigation and NCX; [toc] entries point at pages by index. */
    fun finish(toc: List<EpubTocEntry>) {
        check(!finished); finished = true
        require(pages.isNotEmpty()) { "Nothing to export" }
        val entries = toc.filter { it.pageIndex in pages.indices }.ifEmpty { listOf(EpubTocEntry(book.title, 0)) }
        text("OEBPS/nav.xhtml", EpubPackage.nav(book, pages, entries))
        text("OEBPS/toc.ncx", EpubPackage.ncx(book, pages, entries))
        text(EpubPackage.OPF, EpubPackage.opf(book, pages))
        zip.finish(); zip.flush()
    }

    override fun close() = zip.close()

    private fun text(name: String, content: String) {
        zip.setLevel(Deflater.DEFAULT_COMPRESSION)
        zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry()
    }

    /** Lets an image encoder close its stream without closing the zip. */
    private class NonClosing(private val target: OutputStream) : OutputStream() {
        override fun write(b: Int) = target.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = target.write(b, off, len)
        override fun flush() = target.flush()
        override fun close() = flush()
    }
}

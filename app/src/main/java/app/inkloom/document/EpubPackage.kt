package app.inkloom.document

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A fixed-layout book's metadata; [kindle] adds the Kindle (KF8) fixed-layout metadata. */
data class EpubBook(val identifier: String, val title: String, val author: String, val language: String,
                    val modifiedMillis: Long, val rightToLeft: Boolean, val kindle: Boolean)

/** Where a page sits when the reader shows two side by side. */
enum class EpubSide { LEFT, RIGHT, CENTER, NONE }

/** One page: its image file in `OEBPS/images/`, its pixel size, its side and its printed label. */
data class EpubPage(val number: Int, val image: String, val mime: String, val width: Int, val height: Int, val side: EpubSide, val label: String) {
    val id: String get() = "p%03d".format(Locale.ROOT, number)
    val document: String get() = "pages/$id.xhtml"
}

/** A table of contents entry pointing at a page, nested by [level]. */
data class EpubTocEntry(val title: String, val pageIndex: Int, val level: Int = 0)

/** The XML files of a fixed-layout EPUB 3 package, as strings. */
internal object EpubPackage {
    const val MIMETYPE = "application/epub+zip"
    const val OPF = "OEBPS/content.opf"

    fun container(): String = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles><rootfile full-path="$OPF" media-type="application/oebps-package+xml"/></rootfiles>
</container>
"""

    /** One page: the image at its own pixel size, filling the viewport. */
    fun page(book: EpubBook, page: EpubPage): String = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="${xml(book.language)}" lang="${xml(book.language)}">
<head>
<meta charset="UTF-8"/>
<title>${xml(book.title)} ${xml(page.label)}</title>
<meta name="viewport" content="width=${page.width}, height=${page.height}"/>
<style>html,body{margin:0;padding:0;width:${page.width}px;height:${page.height}px;overflow:hidden}img{display:block;width:${page.width}px;height:${page.height}px}</style>
</head>
<body><div><img src="../images/${page.image}" alt="${xml(page.label)}"/></div></body>
</html>
"""

    fun opf(book: EpubBook, pages: List<EpubPage>): String {
        require(pages.isNotEmpty()) { "Nothing to export" }
        val cover = pages.first()
        val metadata = buildString {
            append("    <dc:identifier id=\"bookid\">").append(xml(book.identifier)).append("</dc:identifier>\n")
            append("    <dc:title>").append(xml(book.title)).append("</dc:title>\n")
            if (book.author.isNotBlank()) append("    <dc:creator id=\"creator\">").append(xml(book.author)).append("</dc:creator>\n")
            append("    <dc:language>").append(xml(book.language)).append("</dc:language>\n")
            append("    <meta property=\"dcterms:modified\">").append(timestamp(book.modifiedMillis)).append("</meta>\n")
            append("    <meta property=\"rendition:layout\">pre-paginated</meta>\n")
            append("    <meta property=\"rendition:orientation\">auto</meta>\n")
            append("    <meta property=\"rendition:spread\">landscape</meta>\n")
            append("    <meta name=\"cover\" content=\"cover-image\"/>\n")
            if (book.kindle) {
                append("    <meta name=\"fixed-layout\" content=\"true\"/>\n")
                append("    <meta name=\"book-type\" content=\"comic\"/>\n")
                append("    <meta name=\"original-resolution\" content=\"${pages.maxOf { it.width }}x${pages.maxOf { it.height }}\"/>\n")
                append("    <meta name=\"orientation-lock\" content=\"none\"/>\n")
                append("    <meta name=\"region-mag\" content=\"false\"/>\n")
                append("    <meta name=\"primary-writing-mode\" content=\"${if (book.rightToLeft) "horizontal-rl" else "horizontal-lr"}\"/>\n")
            }
        }
        val manifest = buildString {
            append("    <item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>\n")
            append("    <item id=\"ncx\" href=\"toc.ncx\" media-type=\"application/x-dtbncx+xml\"/>\n")
            pages.forEach { page ->
                val imageId = if (page == cover) "cover-image" else "img-${page.id}"
                val coverProperty = if (page == cover) " properties=\"cover-image\"" else ""
                append("    <item id=\"$imageId\" href=\"images/${page.image}\" media-type=\"${page.mime}\"$coverProperty/>\n")
                append("    <item id=\"${page.id}\" href=\"${page.document}\" media-type=\"application/xhtml+xml\"/>\n")
            }
        }
        val spine = pages.joinToString("") { page ->
            val property = when (page.side) {
                EpubSide.LEFT -> " properties=\"page-spread-left\""
                EpubSide.RIGHT -> " properties=\"page-spread-right\""
                EpubSide.CENTER -> " properties=\"rendition:page-spread-center\""
                EpubSide.NONE -> ""
            }
            "    <itemref idref=\"${page.id}\"$property/>\n"
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid" xml:lang="${xml(book.language)}" prefix="rendition: http://www.idpf.org/vocab/rendition/#">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
$metadata  </metadata>
  <manifest>
$manifest  </manifest>
  <spine toc="ncx" page-progression-direction="${if (book.rightToLeft) "rtl" else "ltr"}">
$spine  </spine>
</package>
"""
    }

    /** The navigation document: the table of contents, nested by level, and every page in the page list. */
    fun nav(book: EpubBook, pages: List<EpubPage>, toc: List<EpubTocEntry>): String {
        val list = StringBuilder()
        var depth = -1
        toc.forEach { entry ->
            val level = entry.level.coerceIn(0, depth + 1)
            when {
                level > depth -> list.append("<ol>")
                else -> { list.append("</li>"); repeat(depth - level) { list.append("</ol></li>") } }
            }
            depth = level
            list.append("<li><a href=\"").append(pages[entry.pageIndex].document).append("\">").append(xml(entry.title)).append("</a>")
        }
        if (depth >= 0) { list.append("</li>"); repeat(depth) { list.append("</ol></li>") }; list.append("</ol>") }
        val pageList = pages.joinToString("") { "<li><a href=\"${it.document}\">${xml(it.label)}</a></li>" }
        return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="${xml(book.language)}" lang="${xml(book.language)}">
<head><meta charset="UTF-8"/><title>${xml(book.title)}</title></head>
<body>
<nav epub:type="toc" id="toc">$list</nav>
<nav epub:type="landmarks" hidden="hidden"><ol><li><a epub:type="cover" href="${pages.first().document}">${xml(toc.firstOrNull()?.title ?: book.title)}</a></li></ol></nav>
<nav epub:type="page-list" hidden="hidden"><ol>$pageList</ol></nav>
</body>
</html>
"""
    }

    /** The EPUB 2 table of contents, which Kindle conversion still reads. */
    fun ncx(book: EpubBook, pages: List<EpubPage>, toc: List<EpubTocEntry>): String {
        val points = toc.withIndex().joinToString("") { (i, entry) ->
            "<navPoint id=\"nav${i + 1}\" playOrder=\"${i + 1}\"><navLabel><text>${xml(entry.title)}</text></navLabel><content src=\"${pages[entry.pageIndex].document}\"/></navPoint>\n"
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
<head><meta name="dtb:uid" content="${xml(book.identifier)}"/><meta name="dtb:depth" content="1"/><meta name="dtb:totalPageCount" content="0"/><meta name="dtb:maxPageNumber" content="0"/></head>
<docTitle><text>${xml(book.title)}</text></docTitle>
<navMap>
$points</navMap>
</ncx>
"""
    }

    fun xml(text: String): String = buildString(text.length) {
        text.forEach { c ->
            when {
                c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
                c == '\'' -> append("&apos;")
                c < ' ' && c != '\t' && c != '\n' && c != '\r' -> {} // not allowed in XML 1.0
                else -> append(c)
            }
        }
    }

    private fun timestamp(millis: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(millis))
}

package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * A print PDF written page by page. Each page is one Flate-compressed RGB image at the chosen
 * resolution, sized in points from the page's own dpi, with invisible searchable text on top.
 * Pages go straight to [output] as they are drawn, so memory holds one image row, never a page
 * (Android's PdfDocument keeps every page in memory until the end).
 */
internal class PrintPdfWriter(output: OutputStream) {
    /** Searchable text over page fractions: 0–1 from the left and from the top. */
    data class TextRun(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

    private val out = Counting(output)
    private val offsets = mutableMapOf<Int, Long>()
    private val pageIds = mutableListOf<Int>()
    private var nextId = 3 // 1 is the catalog, 2 the page tree
    private var glyphId = 0
    private var finished = false

    init { write("%PDF-1.4\n%âãÏÓ\n".toByteArray(Charsets.ISO_8859_1)) }

    /**
     * Adds a [widthPoints] × [heightPoints] page whose picture is [pixelWidth] × [pixelHeight];
     * [rows] fills straight ARGB for image row y, top first. Transparency prints over white.
     * [channels] picks an RGB image, 8-bit DeviceGray, or 1-bit DeviceGray for black-and-white print.
     * [rgbProfile] is the ICC profile the RGB pixels are in (an output profile or Display P3); the
     * image is then ICCBased on it, so a viewer shows the colours they were converted to. Null is sRGB.
     */
    fun page(widthPoints: Int, heightPoints: Int, pixelWidth: Int, pixelHeight: Int, text: List<TextRun>,
             channels: ExportChannels = ExportChannels.RGBA, jpegQuality: Int? = null, rgbProfile: ByteArray? = null, rows: (Int, IntArray) -> Unit) {
        check(!finished)
        require(widthPoints in 1..PrintResolution.MAX_POINTS && heightPoints in 1..PrintResolution.MAX_POINTS)
        require(pixelWidth in 1..PrintResolution.MAX_SIDE && pixelHeight in 1..PrintResolution.MAX_SIDE)
        // CSP's JPEG compression: colour and grey pictures as JPEG; black and white stays lossless.
        val colorSpace = if (channels == ExportChannels.RGBA) rgbColorSpace(rgbProfile) else "/DeviceGray"
        val image = if (jpegQuality != null && channels != ExportChannels.BILEVEL) writeJpeg(pixelWidth, pixelHeight, channels, jpegQuality, colorSpace, rows)
            else writeImage(pixelWidth, pixelHeight, channels, colorSpace, rows)
        val fonts = SearchableText.fonts(text)
        val fontIds = fonts.map { writeFont(it) }
        val content = deflate(contentStream(widthPoints, heightPoints, text, fonts))
        val contentId = obj { "<< /Length ${content.size} /Filter /FlateDecode >>\nstream\n".ascii(); write(content); "\nendstream".ascii() }
        val fontResources = fontIds.withIndex().joinToString(" ") { (i, id) -> "/F$i $id 0 R" }
        pageIds += obj {
            ("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $widthPoints $heightPoints] " +
                "/Resources << /XObject << /Im0 $image 0 R >> /Font << $fontResources >> >> /Contents $contentId 0 R >>").ascii()
        }
    }

    /** Writes the page tree, cross-reference table and trailer. [output] stays open. */
    fun finish(layout: PdfPageLayout = PdfPageLayout.SINGLE_PAGE, rightToLeft: Boolean = false) {
        check(!finished); finished = true
        require(pageIds.isNotEmpty()) { "Nothing to export" }
        obj(2) { "<< /Type /Pages /Kids [${pageIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageIds.size} >>".ascii() }
        // A right-bound book reads right to left, so its two-up pages pair from the right.
        val direction = if (rightToLeft) " /ViewerPreferences << /Direction /R2L >>" else ""
        obj(1) { "<< /Type /Catalog /Pages 2 0 R /PageLayout /${layout.name_}$direction >>".ascii() }
        val xref = out.count
        val size = nextId
        val table = StringBuilder("xref\n0 $size\n0000000000 65535 f \n")
        for (id in 1 until size) table.append(String.format(Locale.ROOT, "%010d 00000 n \n", requireNotNull(offsets[id]) { "PDF object $id missing" }))
        table.append("trailer\n<< /Size $size /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        table.toString().ascii()
        out.flush()
    }

    /** Each distinct RGB profile is written once and shared by the pages that use it. */
    private val profileIds = mutableMapOf<Int, Pair<ByteArray, Int>>()

    /** /DeviceRGB, or an ICCBased colour space on [profile]. */
    private fun rgbColorSpace(profile: ByteArray?): String {
        profile ?: return "/DeviceRGB"
        val known = profileIds[profile.contentHashCode()]?.takeIf { it.first.contentEquals(profile) }?.second
        val id = known ?: run {
            val packed = deflate(profile)
            obj { "<< /N 3 /Alternate /DeviceRGB /Length ${packed.size} /Filter /FlateDecode >>\nstream\n".ascii(); write(packed); "\nendstream".ascii() }
                .also { profileIds[profile.contentHashCode()] = profile to it }
        }
        return "[/ICCBased $id 0 R]"
    }

    private fun writeImage(width: Int, height: Int, channels: ExportChannels, colorSpace: String, rows: (Int, IntArray) -> Unit): Int {
        val lengthId = nextId++
        var length = 0L
        val gray = channels != ExportChannels.RGBA
        val bits = if (channels == ExportChannels.BILEVEL) 1 else 8
        val imageId = obj {
            ("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace $colorSpace " +
                "/BitsPerComponent $bits /Filter /FlateDecode /Length $lengthId 0 R >>\nstream\n").ascii()
            val start = out.count
            val deflater = Deflater(6)
            try {
                val stream = DeflaterOutputStream(NonClosing(out), deflater, 1 shl 16)
                val argb = IntArray(width)
                val line = ByteArray(when { bits == 1 -> (width + 7) / 8; gray -> width; else -> width * 3 })
                for (y in 0 until height) {
                    rows(y, argb)
                    encodeRow(argb, line, channels)
                    stream.write(line)
                }
                stream.finish()
            } finally { deflater.end() }
            length = out.count - start
            "\nendstream".ascii()
        }
        // The compressed size is known only afterwards, so it is an indirect object.
        obj(lengthId) { "$length".ascii() }
        return imageId
    }

    /** The picture as one JPEG (DCTDecode) at [quality]; its rows are drawn over white first. */
    private fun writeJpeg(width: Int, height: Int, channels: ExportChannels, quality: Int, colorSpace: String, rows: (Int, IntArray) -> Unit): Int {
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = try {
            val argb = IntArray(width)
            for (y in 0 until height) {
                rows(y, argb)
                for (x in 0 until width) {
                    val c = argb[x]; val a = c ushr 24
                    fun over(v: Int) = (v * a + 255 * (255 - a)) / 255
                    var r = over(c shr 16 and 0xff); var g = over(c shr 8 and 0xff); var b = over(c and 0xff)
                    if (channels != ExportChannels.RGBA) { val l = (r * 299 + g * 587 + b * 114) / 1000; r = l; g = l; b = l }
                    argb[x] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
                }
                bitmap.setPixels(argb, 0, width, 0, y, width, 1)
            }
            ByteArrayOutputStream().also { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), it)) }.toByteArray()
        } finally { bitmap.recycle() }
        return obj {
            // A grey JPEG is written as RGB, so it stays DeviceRGB.
            ("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace ${if (colorSpace == "/DeviceGray") "/DeviceRGB" else colorSpace} " +
                "/BitsPerComponent 8 /Filter /DCTDecode /Length ${bytes.size} >>\nstream\n").ascii()
            write(bytes)
            "\nendstream".ascii()
        }
    }

    /** One row over white paper: RGB, grey, or 1 bit where 1 is white (DeviceGray). */
    private fun encodeRow(argb: IntArray, line: ByteArray, channels: ExportChannels) {
        when (channels) {
            ExportChannels.RGBA -> for (x in argb.indices) {
                val p = ExportColorConversion.overWhite(argb[x])
                line[x * 3] = (p ushr 16).toByte(); line[x * 3 + 1] = (p ushr 8).toByte(); line[x * 3 + 2] = p.toByte()
            }
            ExportChannels.GRAY, ExportChannels.GRAY_ALPHA -> for (x in argb.indices) line[x] = ExportColorConversion.luma(ExportColorConversion.overWhite(argb[x])).toByte()
            ExportChannels.BILEVEL -> {
                line.fill(0)
                for (x in argb.indices) if (!ExportColorConversion.isDark(argb[x])) line[x / 8] = (line[x / 8].toInt() or (0x80 ushr (x % 8))).toByte()
            }
        }
    }

    private fun writeFont(font: SearchableText.Font): Int {
        if (glyphId == 0) glyphId = obj { val proc = "500 0 0 0 0 0 d1".toByteArray(); "<< /Length ${proc.size} >>\nstream\n".ascii(); write(proc); "\nendstream".ascii() }
        val cmap = SearchableText.toUnicode(font).toByteArray(Charsets.US_ASCII)
        val cmapId = obj { "<< /Length ${cmap.size} >>\nstream\n".ascii(); write(cmap); "\nendstream".ascii() }
        val n = font.codePoints.size
        return obj {
            ("<< /Type /Font /Subtype /Type3 /FontBBox [0 0 500 1000] /FontMatrix [0.001 0 0 0.001 0 0] " +
                "/CharProcs << /g $glyphId 0 R >> /Encoding << /Type /Encoding /Differences [1${" /g".repeat(n)}] >> " +
                "/FirstChar 1 /LastChar $n /Widths [${List(n) { "500" }.joinToString(" ")}] /Resources << >> /ToUnicode $cmapId 0 R >>").ascii()
        }
    }

    private fun contentStream(widthPoints: Int, heightPoints: Int, text: List<TextRun>, fonts: List<SearchableText.Font>): ByteArray {
        val content = StringBuilder("q $widthPoints 0 0 $heightPoints 0 0 cm /Im0 Do Q\n")
        val fontOf = HashMap<Int, Int>()
        fonts.forEachIndexed { index, font -> font.codePoints.forEach { fontOf[it] = index } }
        text.forEach { run ->
            val points = run.text.codePoints().toArray()
            if (points.isEmpty()) return@forEach
            val size = ((run.bottom - run.top) * heightPoints).coerceIn(2f, 200f)
            val width = ((run.right - run.left) * widthPoints).coerceAtLeast(1f)
            // Every glyph is half an em wide; horizontal scaling stretches the line over its box.
            val scale = (width / (points.size * size * .5f) * 100f).coerceIn(1f, 1000f)
            val baseline = (heightPoints - run.bottom * heightPoints).coerceIn(0f, heightPoints.toFloat())
            content.append("BT 3 Tr ").append(num(scale)).append(" Tz 1 0 0 1 ").append(num(run.left * widthPoints)).append(' ')
                .append(num(baseline)).append(" Tm")
            var current = -1
            points.forEach { cp ->
                val font = fontOf.getValue(cp)
                if (font != current) {
                    if (current >= 0) content.append("> Tj")
                    content.append(" /F").append(font).append(' ').append(num(size)).append(" Tf <"); current = font
                }
                content.append(String.format(Locale.ROOT, "%02X", fonts[font].codeOf(cp)))
            }
            content.append("> Tj ET\n")
        }
        return content.toString().toByteArray(Charsets.US_ASCII)
    }

    private fun obj(id: Int = nextId++, body: () -> Unit): Int {
        offsets[id] = out.count
        "$id 0 obj\n".ascii(); body(); "\nendobj\n".ascii()
        return id
    }
    private fun write(bytes: ByteArray) = out.write(bytes)
    private fun String.ascii() = write(toByteArray(Charsets.ISO_8859_1))
    private fun num(value: Float) = String.format(Locale.ROOT, "%.3f", value)
    private fun deflate(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { DeflaterOutputStream(it).use { d -> d.write(bytes) } }.toByteArray()

    private class Counting(private val target: OutputStream) : OutputStream() {
        var count = 0L; private set
        override fun write(b: Int) { target.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { target.write(b, off, len); count += len }
        override fun flush() = target.flush()
    }
    private class NonClosing(private val target: OutputStream) : OutputStream() {
        override fun write(b: Int) = target.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = target.write(b, off, len)
        override fun flush() = target.flush()
        override fun close() = flush()
    }
}

/**
 * Invisible PDF text without an embedded font file: Type 3 fonts of up to 255 empty glyphs,
 * each mapped back to its Unicode character, so any script stays searchable and copyable.
 */
internal object SearchableText {
    const val GLYPHS_PER_FONT = 255

    /** One Type 3 font: character code n + 1 stands for [codePoints][n]. */
    data class Font(val codePoints: List<Int>) {
        private val codes = codePoints.withIndex().associate { (i, cp) -> cp to i + 1 }
        fun codeOf(codePoint: Int): Int = codes.getValue(codePoint)
    }

    /** The fonts covering every character of [text], in first-use order. */
    fun fonts(text: List<PrintPdfWriter.TextRun>): List<Font> {
        val distinct = LinkedHashSet<Int>()
        text.forEach { run -> run.text.codePoints().forEach { distinct += it } }
        return distinct.chunked(GLYPHS_PER_FONT).map(::Font)
    }

    /** The ToUnicode CMap of [font]: single-byte codes to UTF-16BE. */
    fun toUnicode(font: Font): String {
        val cmap = StringBuilder("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n")
            .append("/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
            .append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<00> <FF>\nendcodespacerange\n")
        font.codePoints.withIndex().chunked(100).forEach { block ->
            cmap.append(block.size).append(" beginbfchar\n")
            block.forEach { (i, cp) ->
                val utf16 = String(Character.toChars(cp)).toByteArray(Charsets.UTF_16BE).joinToString("") { String.format(Locale.ROOT, "%02X", it) }
                cmap.append(String.format(Locale.ROOT, "<%02X> <%s>\n", i + 1, utf16))
            }
            cmap.append("endbfchar\n")
        }
        return cmap.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n").toString()
    }
}

package app.inkloom.document.clip

import app.inkloom.document.InkTextAlignment
import app.inkloom.document.PageElement
import app.inkloom.document.SourceFont
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * CSP text layers to and from Inkloom text objects (docs/clip-psd-format.md §3.9, measured in
 * CSP PRO 1.5 samples s4/text_*). `TextLayerAttributes` is a list of little-endian
 * `u32 id, u32 length, data` records. Ranged records hold `u32 count`, then per range
 * `u32 start, u32 length` (UTF-16 units of the CRLF string), `u32 payload length, payload`.
 *
 * Read as one Inkloom text: the string, size (32, 1/100 pt), colour (34), direction (33 bit 4),
 * bold and italic (11), underline (16), alignment (12), line space in % (13), ratios (26),
 * background colour and opacity (54), Auto TateChuYoko at CSP's 2 letters (38), the frame (42),
 * the font name (31, 57), and parts of the text in their own size or colour (runs of 11). Anything
 * else set, or set on part of the text, is not modelled:
 * [read] then says why, and the layer keeps CSP's rendered image.
 */
object ClipText {
    /** An Inkloom text for a CSP text layer, or why the layer stays an image. */
    sealed interface Read {
        data class Text(val text: PageElement.Text) : Read
        data class Kept(val reason: String) : Read
    }

    const val STYLE = 11
    const val ALIGN = 12
    const val LINE_SPACE = 13
    const val SPACING = 14
    const val UNDERLINE = 16
    const val RATIO = 26
    const val FONT_NAME = 31
    const val SIZE = 32
    const val FLAGS = 33
    const val COLOR = 34
    const val ALIGN_ALL = 35
    const val AUTO_ACROSS = 38
    const val LENGTH = 39
    const val BOUNDS = 42
    /** 1 on CSP's Circular text (CSP PRO 1.5 sample circle). */
    const val CIRCULAR = 66
    const val FONT_LIST = 47
    const val BACKGROUND = 54
    const val EDGE = 56
    const val FONT = 57
    const val IMAGE = 50
    const val EXTENT = 63
    const val QUAD = 64
    const val ORIGIN = 72

    const val VERTICAL = 0x10
    /** What CSP wrote for a plain horizontal text (sample text_right). */
    private const val HORIZONTAL = 0x02
    const val STANDARD_ACROSS = 2
    private const val BOLD = 1
    private const val ITALIC = 2
    private const val PERCENT = 1
    /** What CSP's style record declares and what it stores. */
    private const val STYLE_DECLARED = 26
    private const val RUN_BYTES = 18
    /** A run's own colour and size, instead of the layer's. */
    private const val OWN_COLOR = 1
    private const val OWN_SIZE = 2

    /** Ranged records whose default is no range at all: anything there is a setting Inkloom does not model. */
    private val UNSET = setOf(15, 17, 19, 20, 21, 22, 27, 28)
    /** Ranged records with one fixed value in every sample: other values are not modelled. */
    private val FIXED = mapOf(18 to "0000", 29 to "0100", 65 to "0100", 30 to "00000000")

    /** The records of a `TextLayerAttributes` BLOB by id; a damaged list is cut where it breaks. */
    fun records(attributes: ByteArray): Map<Int, ByteArray> {
        val data = ByteBuffer.wrap(attributes).order(ByteOrder.LITTLE_ENDIAN)
        val out = LinkedHashMap<Int, ByteArray>()
        var p = 0
        while (p + 8 <= attributes.size && out.size < MAX_RECORDS) {
            val id = data.getInt(p); val length = data.getInt(p + 4)
            if (length < 0 || length > attributes.size - p - 8) break
            out[id] = attributes.copyOfRange(p + 8, p + 8 + length)
            p += 8 + length
        }
        return out
    }

    /** One range of a ranged record. */
    data class Range(val start: Int, val length: Int, val payload: ByteArray)

    fun ranges(record: ByteArray?): List<Range>? {
        if (record == null || record.isEmpty()) return emptyList()
        val data = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN)
        if (record.size < 4) return null
        val count = data.getInt(0)
        if (count !in 0..MAX_RANGES) return null
        var p = 4
        return List(count) {
            if (p + 12 > record.size) return null
            val start = data.getInt(p); val length = data.getInt(p + 4); var size = data.getInt(p + 8)
            // The style record (11) declares 26 bytes and stores 18: a lone range runs to the end.
            if (count == 1 && size > record.size - p - 12) size = record.size - p - 12
            if (size < 0 || size > record.size - p - 12) return null
            Range(start, length, record.copyOfRange(p + 12, p + 12 + size)).also { p += 12 + size }
        }
    }

    /**
     * The text object for a CSP text layer of a [canvasWidth] × [canvasHeight] canvas at [dpi],
     * whose layer sits at ([offsetX], [offsetY]); [layerId] is the Inkloom layer it goes on.
     */
    fun read(string: ByteArray?, attributes: ByteArray?, groups: Boolean, offsetX: Int, offsetY: Int,
             canvasWidth: Int, canvasHeight: Int, dpi: Float, layerId: String): Read {
        if (string == null || attributes == null) return Read.Kept("no text settings")
        if (groups) return Read.Kept("several text frames")
        val raw = String(string, Charsets.UTF_8)
        val records = records(attributes)
        val units = raw.length
        fun whole(id: Int): ByteArray? {
            val list = ranges(records[id]) ?: return MIXED
            if (list.isEmpty()) return null
            val range = list.singleOrNull() ?: return MIXED
            return if (range.start == 0 && range.length == units) range.payload else MIXED
        }
        // CSP's Circular text (attribute 66 = 1; 70/71 the arc in degrees, 72 a radius): its storage is not settled, so CSP's image stays.
        records[CIRCULAR]?.let { if (it.size >= 4 && le(it).int != 0) return Read.Kept("circular text") }
        UNSET.forEach { id -> if (!(ranges(records[id]) ?: return Read.Kept("text setting $id")).isEmpty()) return Read.Kept("text setting $id") }
        FIXED.forEach { (id, hex) ->
            val payload = whole(id)
            if (payload === MIXED || (payload != null && payload.hex() != hex)) return Read.Kept("text setting $id")
        }
        if (whole(SPACING) != null) return Read.Kept("character spacing")
        val runs = runs(records[STYLE]) ?: return Read.Kept("text style")
        val styleFlags = runs.firstOrNull()?.flags ?: 0
        if (runs.any { it.flags != styleFlags }) return Read.Kept("mixed styles")
        if (styleFlags and (BOLD or ITALIC).inv() != 0) return Read.Kept("text style")
        if (runs.any { it.font.isNotEmpty() }) return Read.Kept("mixed fonts")
        val underline = whole(UNDERLINE)
        if (underline === MIXED || (underline != null && underline.hex() != "0100")) return Read.Kept("text decoration")
        val align = whole(ALIGN)
        if (align === MIXED) return Read.Kept("mixed alignment")
        val alignment = when (align?.let { le(it).short.toInt() } ?: 0) {
            0 -> InkTextAlignment.START; 1 -> InkTextAlignment.END; 2 -> InkTextAlignment.CENTER
            else -> return Read.Kept("justified text")
        }
        val lineSpacing = whole(LINE_SPACE).let { payload ->
            if (payload === MIXED) return Read.Kept("mixed line space")
            if (payload == null) DEFAULT_LINE_SPACE else {
                if (payload.size < 18 || le(payload).short.toInt() != PERCENT) return Read.Kept("line space by length")
                (le(payload).getDouble(10) / 100.0).toFloat()
            }
        }
        if (lineSpacing !in LINE_SPACE_RANGE) return Read.Kept("line space")
        val ratio = whole(RATIO)
        if (ratio === MIXED || (ratio != null && ratio.size < 16)) return Read.Kept("mixed ratios")
        val horizontal = ratio?.let { (le(it).getDouble(0) / 100.0).toFloat() } ?: 1f
        val vertical = ratio?.let { (le(it).getDouble(8) / 100.0).toFloat() } ?: 1f
        if (horizontal !in RATIO_RANGE || vertical !in RATIO_RANGE) return Read.Kept("ratio")
        records[EDGE]?.let { if (it.size >= 4 && le(it).int != 0) return Read.Kept("text edge") }
        val autoAcross = records[AUTO_ACROSS]?.takeIf { it.size >= 4 }?.let { le(it).int } ?: STANDARD_ACROSS
        if (autoAcross != STANDARD_ACROSS) return Read.Kept("TateChuYoko")
        val quad = records[QUAD]
        if (quad != null && quad.size >= 32 && !axisAligned(quad)) return Read.Kept("rotated text")
        val bounds = records[BOUNDS]?.takeIf { it.size >= 16 }?.let(::le) ?: return Read.Kept("no text frame")
        val size = records[SIZE]?.takeIf { it.size >= 4 }?.let { le(it).int / 100f * dpi / 72f } ?: return Read.Kept("no text size")
        if (!size.isFinite() || size <= 0f) return Read.Kept("text size")
        val flags = records[FLAGS]?.takeIf { it.size >= 4 }?.let { le(it).int } ?: 0
        val text = raw.replace("\r\n", "\n").replace('\r', '\n')
        val styles = app.inkloom.document.TextStyleSpans.valid(text, runs.filter { it.defaults and (OWN_COLOR or OWN_SIZE) != 0 }.map { run ->
            app.inkloom.document.TextStyleSpan(textIndex(raw, run.start), textIndex(raw, run.start + run.length),
                size = if (run.defaults and OWN_SIZE != 0) (size * run.scale / 100.0).toFloat() else null,
                colorArgb = if (run.defaults and OWN_COLOR != 0) run.argb else null)
        })
        val lines = text.count { it == '\n' } + 1
        val verticalText = flags and VERTICAL != 0
        val x0 = bounds.getInt(0) + offsetX; val y0 = bounds.getInt(4) + offsetY
        var width = (bounds.getInt(8) - bounds.getInt(0)).toFloat().coerceAtLeast(1f)
        var height = (bounds.getInt(12) - bounds.getInt(4)).toFloat().coerceAtLeast(1f)
        // CSP's frame is the ink; Inkloom drops lines past its box, so the box holds every line.
        val across = size * (1f + (lines - 1) * lineSpacing + DESCENT)
        var left = x0.toFloat()
        if (verticalText) { val fit = maxOf(width, across * horizontal); left += width - fit; width = fit }
        else height = maxOf(height, across * vertical)
        return Read.Text(PageElement.Text(
            x = left / canvasWidth, y = y0.toFloat() / canvasHeight, width = width, height = height, layerId = layerId,
            text = text, colorArgb = records[COLOR]?.let(::color) ?: 0xFF000000, textSize = size,
            bold = styleFlags and BOLD != 0, italic = styleFlags and ITALIC != 0, underline = underline != null,
            alignment = alignment, lineSpacing = lineSpacing, vertical = verticalText,
            horizontalRatio = horizontal, verticalRatio = vertical,
            backgroundArgb = records[BACKGROUND]?.let(::background), tateChuYoko = STANDARD_ACROSS,
            sourceFont = font(records), styles = styles,
        ))
    }

    /**
     * One run of the style record (11): `u8` bold/italic flags, `u8` which of its own values it uses
     * (1 colour, 2 size), colour as three `u16`, size as an `f64` percentage of the layer's size, and
     * a `u16`-counted UTF-16 font name. Each run declares 8 bytes more than it stores.
     */
    private class Run(val start: Int, val length: Int, val flags: Int, val defaults: Int, val argb: Long, val scale: Double, val font: String)

    private fun runs(record: ByteArray?): List<Run>? {
        if (record == null || record.isEmpty()) return emptyList()
        if (record.size < 4) return null
        val data = le(record)
        val count = data.getInt(0); if (count !in 0..MAX_RANGES) return null
        var p = 4
        return List(count) {
            if (p + 12 + RUN_BYTES > record.size) return null
            val start = data.getInt(p); val length = data.getInt(p + 4); val at = p + 12
            fun u16(i: Int) = data.getShort(at + i).toInt() and 0xFFFF
            val names = u16(16); if (at + RUN_BYTES + names * 2 > record.size) return null
            val font = String(CharArray(names) { data.getChar(at + RUN_BYTES + it * 2) })
            val argb = 0xFF000000L or (Math.round(u16(2) * 255.0 / 0xFFFF) shl 16) or (Math.round(u16(4) * 255.0 / 0xFFFF) shl 8) or Math.round(u16(6) * 255.0 / 0xFFFF)
            Run(start, length, record[at].toInt() and 0xFF, record[at + 1].toInt() and 0xFF, argb, data.getDouble(at + 8), font)
                .also { p = at + RUN_BYTES + names * 2 }
        }
    }

    /** The style record for [text]: a run for each stretch of its own size or colour, plain runs between. */
    private fun styleRecord(text: PageElement.Text, style: Int): ByteArray {
        val plain = text.text.replace("\r\n", "\n")
        fun unit(i: Int) = i + plain.substring(0, i).count { it == '\n' }
        val total = unit(plain.length)
        val spans = app.inkloom.document.TextStyleSpans.valid(plain, text.styles)
        val runs = mutableListOf<Triple<Int, Int, app.inkloom.document.TextStyleSpan?>>()
        var at = 0
        spans.forEach { span -> if (span.start > at) runs += Triple(at, span.start, null); runs += Triple(span.start, span.end, span); at = span.end }
        if (at < plain.length || runs.isEmpty()) runs += Triple(at, plain.length, null)
        val out = java.io.ByteArrayOutputStream()
        out.write(bytes(4) { putInt(runs.size) })
        runs.forEach { (from, to, span) ->
            val end = if (to == plain.length) total else unit(to)
            val own = (if (span?.colorArgb != null) OWN_COLOR else 0) or (if (span?.size != null) OWN_SIZE else 0)
            val argb = span?.colorArgb ?: 0L
            out.write(bytes(12 + RUN_BYTES) {
                putInt(unit(from)); putInt(end - unit(from)); putInt(STYLE_DECLARED)
                put(style.toByte()); put(own.toByte())
                listOf(16, 8, 0).forEach { shift -> putShort((((argb ushr shift) and 0xFF).toInt() * 257).toShort()) }
                putDouble(span?.size?.let { it / text.textSize * 100.0 } ?: 0.0)
                putShort(0)
            })
        }
        return out.toByteArray()
    }

    /** The index in the LF text of UTF-16 unit [unit] of CSP's CRLF string. */
    private fun textIndex(raw: String, unit: Int): Int {
        val end = unit.coerceIn(0, raw.length)
        var crlf = 0; var i = 0
        while (i < end - 1) { if (raw[i] == '\r' && raw[i + 1] == '\n') crlf++; i++ }
        return end - crlf
    }

    /**
     * Whether [text] can be a CSP text layer as it looks in Inkloom: upright, unwarped and opaque,
     * in the default font (or the CSP font it came with), with no ruby, edge, wrapping, list,
     * letter spacing or balloon centring, and Auto TateChuYoko at CSP's 2 letters.
     */
    fun writable(text: PageElement.Text): Boolean = text.text.isNotBlank() && text.circle == null && text.rotationDegrees == 0f && text.deformation == null &&
        text.opacity >= 1f && text.ruby.isEmpty() && !text.wrap && !text.centered && text.listStyle == app.inkloom.document.TextListStyle.NONE &&
        text.letterSpacing == 0f && text.edgeWidth <= 0f && text.tateChuYoko == STANDARD_ACROSS && text.fontFamily == null &&
        text.styles.none { it.fontFamily != null || (it.kern ?: 0f) != 0f } &&
        // Skew, Justify, Manual kerning, outline, flips and the OpenType switches have no record Inkloom has seen CSP write.
        text.skewDegrees == 0f && text.look.normalized() == app.inkloom.document.TextLook() &&
        text.lineSpacing in LINE_SPACE_RANGE && text.horizontalRatio in RATIO_RANGE && text.verticalRatio in RATIO_RANGE

    /** `TextLayerString`: UTF-8 with CRLF line breaks, as CSP stores it. */
    fun string(text: PageElement.Text): ByteArray = text.text.replace("\r\n", "\n").replace("\n", "\r\n").toByteArray(Charsets.UTF_8)

    /**
     * `TextLayerAttributes` for [text] in a frame at ([left], [top]) of [width] × [height] canvas
     * pixels, at [points] pt. Built on the records CSP wrote for a plain text ([TEMPLATE]); the
     * rendered image (50) is 0, so CSP lays the text out itself when it opens the file.
     */
    fun encode(text: PageElement.Text, left: Int, top: Int, width: Int, height: Int, points: Float): ByteArray {
        val units = String(string(text), Charsets.UTF_8).length
        fun ranged(payload: ByteArray) = bytes(16 + payload.size) { putInt(1); putInt(0); putInt(units); putInt(payload.size); put(payload) }
        fun short(value: Int) = bytes(2) { putShort(value.toShort()) }
        fun int(value: Int) = bytes(4) { putInt(value) }
        val style = (if (text.bold) BOLD else 0) or (if (text.italic) ITALIC else 0)
        val alignment = when (text.alignment) { InkTextAlignment.START -> 0; InkTextAlignment.END -> 1; InkTextAlignment.CENTER -> 2 }
        val font = text.sourceFont ?: DEFAULT_FONT
        val familyBytes = font.family.toByteArray(Charsets.UTF_8)
        val postScript = font.postScript.ifBlank { font.family }.toByteArray(Charsets.UTF_8)
        val vertical = text.vertical
        // Corners relative to the frame's origin (top left, or top right for vertical text), 1/100 px.
        val pad = if (vertical) 0 else Math.round(text.textSize * (text.lineSpacing - 1f) / 2f).coerceAtLeast(0)
        val (qx0, qx1) = if (vertical) -width to 0 else 0 to width
        val qy0 = pad; val qy1 = height + pad
        val records = LinkedHashMap(TEMPLATE)
        records[STYLE] = styleRecord(text, style)
        records[RATIO] = ranged(bytes(16) { putDouble(text.horizontalRatio * 100.0); putDouble(text.verticalRatio * 100.0) })
        records[ALIGN] = ranged(short(alignment))
        records[LINE_SPACE] = ranged(bytes(18) { putShort(PERCENT.toShort()); putDouble(0.0); putDouble(Math.round(text.lineSpacing * 1000.0) / 10.0) })
        FIXED.forEach { (id, hex) -> records[id] = ranged(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }
        records[UNDERLINE] = if (text.underline) ranged(short(1)) else ByteArray(0)
        records[FONT_NAME] = familyBytes
        records[SIZE] = int(Math.round(points * 100f))
        records[FLAGS] = int(if (vertical) VERTICAL else HORIZONTAL)
        records[COLOR] = bytes(12) { channels(text.colorArgb).forEach { putInt(it) } }
        records[ALIGN_ALL] = int(alignment)
        records[AUTO_ACROSS] = int(STANDARD_ACROSS)
        records[LENGTH] = bytes(8) { putInt(units); putInt(0) }
        records[BOUNDS] = bytes(16) { putInt(left); putInt(top); putInt(left + width); putInt(top + height) }
        records[FONT_LIST] = bytes(12 + familyBytes.size) { putShort(4); putInt(50); putInt(0); putShort(familyBytes.size.toShort()); put(familyBytes) }
        records[BACKGROUND] = bytes(20) {
            val argb = text.backgroundArgb
            putInt(if (argb != null) 1 else 0)
            if (argb != null) { channels(argb).forEach { putInt(it) }; putInt(((argb ushr 24) and 0xFF).toInt() * 0x01010101) }
            else { putInt(0); putInt(0); putInt(0); putInt(-1) }
        }
        records[IMAGE] = int(0)
        records[FONT] = bytes(6 + familyBytes.size + postScript.size) {
            putShort(1); putShort(familyBytes.size.toShort()); put(familyBytes); putShort(postScript.size.toShort()); put(postScript)
        }
        records[EXTENT] = bytes(8) { putInt(maxOf(-qx0, qx1)); putInt(qy1) }
        records[QUAD] = bytes(32) { listOf(qx0 to qy0, qx1 to qy0, qx1 to qy1, qx0 to qy1).forEach { (x, y) -> putInt(x * 100); putInt(y * 100) } }
        records[ORIGIN] = bytes(8) { putInt(if (vertical) width else 0); putInt(-pad) }
        val out = java.io.ByteArrayOutputStream()
        records.forEach { (id, data) -> out.write(bytes(8) { putInt(id); putInt(data.size) }); out.write(data) }
        return out.toByteArray()
    }

    /** CSP colour channels: the 8-bit value repeated through a u32. */
    private fun channels(argb: Long): List<Int> = listOf(16, 8, 0).map { ((argb ushr it) and 0xFF).toInt() * 0x01010101 }

    private fun bytes(size: Int, block: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(block).array()

    /** The font CSP set the text in: 57 holds the family and PostScript name. */
    private fun font(records: Map<Int, ByteArray>): SourceFont? {
        val record = records[FONT] ?: return null
        return runCatching {
            val data = le(record)
            data.short // font count
            fun next(): String { val n = data.short.toInt() and 0xFFFF; val bytes = ByteArray(n); data.get(bytes); return String(bytes, Charsets.UTF_8) }
            SourceFont(next(), next())
        }.getOrNull()?.takeIf { it.family.isNotBlank() }
    }

    /** CSP text colour channels are u32 fractions of 0xFFFFFFFF (16-bit values repeated), rounded to 8 bits. */
    private fun channel(data: ByteBuffer, at: Int): Long = Math.round((data.getInt(at).toLong() and 0xFFFFFFFFL) * 255.0 / 0xFFFFFFFFL)

    private fun color(record: ByteArray): Long? {
        if (record.size < 12) return null
        val data = le(record)
        return 0xFF000000L or (channel(data, 0) shl 16) or (channel(data, 4) shl 8) or channel(data, 8)
    }

    private fun background(record: ByteArray): Long? {
        if (record.size < 20) return null
        val data = le(record)
        if (data.getInt(0) == 0) return null
        return (channel(data, 16) shl 24) or (channel(data, 4) shl 16) or (channel(data, 8) shl 8) or channel(data, 12)
    }

    /** The frame's four corners (i32 pairs) lie on an upright rectangle. */
    private fun axisAligned(quad: ByteArray): Boolean {
        val data = le(quad)
        val xs = IntArray(4) { data.getInt(it * 8) }; val ys = IntArray(4) { data.getInt(it * 8 + 4) }
        return xs.toSet().size <= 2 && ys.toSet().size <= 2
    }

    private fun le(bytes: ByteArray): ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }


    private val DEFAULT_FONT = SourceFont("Iwata Antic Std B", "IwaAntStd-Bd")

    /** The records CSP PRO 1.5 wrote for a plain horizontal text "Ab" (sample s4/text_right), in its order. */
    private val TEMPLATE: Map<Int, ByteArray> = listOf(
        11 to "0100000000000000020000001a000000020000000000000000000000000000000000",
        26 to "0100000000000000020000001000000000000000000059400000000000005940",
        17 to "",
        12 to "010000000000000002000000020000000100",
        13 to "01000000000000000200000012000000010000000000000000000000000000405f40",
        14 to "",
        27 to "",
        28 to "",
        29 to "010000000000000002000000020000000100",
        65 to "010000000000000002000000020000000100",
        30 to "0100000000000000020000000400000000000000",
        15 to "",
        19 to "",
        16 to "",
        20 to "",
        18 to "010000000000000002000000020000000000",
        21 to "",
        22 to "",
        31 to "497761746120416e746963205374642042",
        32 to "b80b0000",
        33 to "02000000",
        34 to "fa04fa041a231a23b620b620",
        35 to "01000000",
        37 to "00000000",
        44 to "fd120000",
        38 to "02000000",
        43 to "32000000",
        39 to "0200000000000000",
        40 to "",
        41 to "",
        42 to "86000000260100004b010000b8010000",
        45 to "00000000",
        46 to "00000000",
        47 to "040032000000000000001100497761746120416e746963205374642042",
        48 to "01000000",
        53 to "00000000",
        55 to "00000000",
        52 to "01000000",
        54 to "00000000000000000000000000000000ffffffff",
        56 to "00000000e803000000000000ffffffffffffffffffffffff",
        49 to "eb030000",
        50 to "7e000000",
        51 to "00000000",
        57 to "01001100497761746120416e7469632053746420420c00497761416e745374642d4264",
        58 to "08070000",
        59 to "84030000",
        60 to "84030000",
        61 to "00000000",
        62 to "00000000",
        63 to "c5000000a4000000",
        64 to "0000000008070000f44c000008070000f44c0000104000000000000010400000",
        66 to "00000000",
        67 to "e8030000",
        68 to "00000000",
        69 to "00000000",
        70 to "0000000000000000",
        71 to "4076800000000000",
        72 to "00000000eeffffff",
        73 to "01000000",
        74 to "00000000",
    ).associate { (id, hex) -> id to hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }

    private val MIXED = ByteArray(0)
    private const val MAX_RECORDS = 4096
    private const val MAX_RANGES = 65_536
    const val DEFAULT_LINE_SPACE = 1.25f
    private const val DESCENT = .25f
    /** The ranges Inkloom lays text out in (TextElementLayout). */
    private val LINE_SPACE_RANGE = .8f..2f
    private val RATIO_RANGE = .25f..4f
}

package app.inkloom.document.clip

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDensitySource
import app.inkloom.document.ToneDotShape
import app.inkloom.document.TonePosterize
import app.inkloom.document.TonePosterizeStep
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

/**
 * .clip layer property effects, `Layer.LayerEffectInfo` (docs/clip-psd-format.md §3.11; format notes V6 §4, §6),
 * measured on sample .clip files. Big endian: total size, version 2, then named sections (a u32
 * count of UTF-16BE units and the name). `EffectEdge` (24 bytes) and `EffectTone` (76) have fixed sizes;
 * every later section starts with its own size, and the file appends bytes past `EffectLine`'s stated size.
 * `LayerEffectAttached` = 1 switches the stored effects on; switched-off effects keep their settings.
 *
 * - `EffectEdge`: on, width (f64, canvas px), RGB as u32 with the value in the top byte. Off = no border.
 * - `EffectWaterEdge` (+4 after the size): on, range, opacity %, darkness %, blur width (f64). With the
 *   border on, this flag picks Watercolor edge over Edge.
 * - `EffectTone`: on, dpi (f64), dot (1 circle, 2 square, 4 line), density (0 image colour, 1 image brightness,
 *   2 fixed), fixed density %, lpi (f64), +40 angle.
 * - `EffectApplyOpacity`: Tone's "Reflect layer opacity".
 * - `EffectTonePosterize`: on, count, then (brightness threshold 0–255, density %) pairs.
 * - `EffectLine` byte 120: Edge anti-aliasing (offered on vector layers; raster edges are always smooth).
 */
object ClipLayerEffects {
    /** What Inkloom reads from a row; [kept] names what it could not carry. */
    data class Read(val border: LayerBorderEffect?, val tone: LayerToneEffect?, val kept: List<String>)

    fun read(blob: ByteArray?, attached: Boolean, canvasPerPage: Float = 1f): Read? {
        if (blob == null || !attached) return null
        return runCatching { decode(parse(blob), canvasPerPage) }.getOrElse { Read(null, null, listOf("layer effects damaged; not imported")) }
    }

    private fun decode(sections: Map<String, ByteArray>, canvasPerPage: Float): Read {
        val kept = mutableListOf<String>()
        val scale = 1f / canvasPerPage.takeIf { it.isFinite() && it > 0f }.let { it ?: 1f }
        val edge = sections["EffectEdge"]?.let(::buffer)
        val water = sections["EffectWaterEdge"]?.let(::buffer)
        val line = sections["EffectLine"]
        val border = if (edge == null || edge.getInt(0) == 0) null else if (water != null && water.getInt(4) != 0) {
            LayerBorderEffect.Watercolor(rangePx = (water.getDouble(8) * scale).toFloat(), opacity = (water.getDouble(16) / 100.0).toFloat(),
                darkness = (water.getDouble(24) / 100.0).toFloat(), blurPx = (water.getDouble(32) * scale).toFloat())
        } else LayerBorderEffect.Edge(widthPx = (edge.getDouble(4) * scale).toFloat(),
            colorArgb = 0xFF000000L or (top(edge.getInt(12)) shl 16) or (top(edge.getInt(16)) shl 8) or top(edge.getInt(20)),
            antiAlias = line == null || line.size < LINE_ANTI_ALIAS + 4 || buffer(line).getInt(LINE_ANTI_ALIAS) != 0)
        val toneBytes = sections["EffectTone"]?.let(::buffer)
        val tone = if (toneBytes == null || toneBytes.getInt(0) == 0) null else {
            val dot = DOTS[toneBytes.getInt(12)]
            val density = when (toneBytes.getInt(16)) { 1 -> ToneDensitySource.IMAGE_BRIGHTNESS; 0 -> ToneDensitySource.IMAGE_COLOR; else -> null }
            if (dot == null) kept += "tone dot shape ${toneBytes.getInt(12)} shown as circles"
            if (density == null) kept += "tone fixed density taken from the image colour"
            val posterize = sections["EffectTonePosterize"]?.let(::buffer)?.takeIf { it.getInt(4) != 0 }?.let { p ->
                val count = p.getInt(8).coerceIn(0, minOf(TonePosterize.MAX_STEPS, (p.capacity() - 12) / 8))
                TonePosterize((0 until count).map { TonePosterizeStep(p.getInt(12 + it * 8), p.getInt(16 + it * 8)) })
            }
            val reflect = sections["EffectApplyOpacity"]?.let(::buffer)?.let { it.capacity() < 8 || it.getInt(4) != 0 } ?: true
            LayerToneEffect(linesPerInch = toneBytes.getDouble(24).toFloat(), angleDegrees = toneBytes.getInt(40).toFloat(),
                dot = dot ?: ToneDotShape.CIRCLE, density = density ?: ToneDensitySource.IMAGE_COLOR,
                reflectOpacity = reflect, posterize = posterize)
        }
        if (line != null && line.size >= 8 && buffer(line).getInt(4) != 0) kept += "extract lines not imported"
        return Read(border, tone, kept)
    }

    /** Whether [encode] can carry [border]: a .clip edge always lies outside. Another stays in the layer's pixels. */
    fun writable(border: LayerBorderEffect?): Boolean =
        border !is LayerBorderEffect.Edge || border.placement == app.inkloom.engine.v5.selection.SelectionStrokePlacement.OUTSIDE

    /** Whether [encode] can carry [tone]; otherwise the tone stays in the layer's pixels. */
    fun writable(tone: LayerToneEffect): Boolean = tone.dot in DOTS.values && tone.offsetX == 0f && tone.offsetY == 0f

    /**
     * A `LayerEffectInfo` for [border] and [tone] (a tone [writable] refuses must be null here), on a
     * canvas of [dpi] with [canvasPerPage] canvas pixels per page pixel. Unset effects keep the format's starting values.
     */
    fun encode(border: LayerBorderEffect?, tone: LayerToneEffect?, dpi: Float, canvasPerPage: Float = 1f): ByteArray {
        val scale = canvasPerPage.takeIf { it.isFinite() && it > 0f } ?: 1f
        val edge = border as? LayerBorderEffect.Edge ?: LayerBorderEffect.Edge.STANDARD
        val water = border as? LayerBorderEffect.Watercolor ?: LayerBorderEffect.Watercolor.STANDARD
        val t = tone ?: LayerToneEffect.STANDARD
        val posterize = t.posterize ?: TonePosterize()
        val steps = posterize.normalized
        val sections = linkedMapOf(
            "EffectEdge" to bytes {
                writeInt(if (border != null) 1 else 0); writeDouble(edge.widthPx * scale.toDouble())
                listOf(16, 8, 0).forEach { writeInt(ClipWriter.channel((edge.colorArgb ushr it).toInt()).toInt()) }
            },
            "EffectTone" to bytes {
                writeInt(if (tone != null) 1 else 0); writeDouble(dpi.toDouble())
                writeInt(DOTS.entries.first { it.value == t.dot }.key)
                writeInt(if (t.density == ToneDensitySource.IMAGE_BRIGHTNESS) 1 else 0); writeInt(FIXED_DENSITY)
                writeDouble(t.linesPerInch.toDouble()); writeInt(1); writeInt(0)
                writeInt(Math.round(t.angleDegrees)); writeInt(TONE_WORD_44); write(ByteArray(TONE_SIZE - 48))
            },
            "EffectTextureMap" to sized { writeInt(0); writeInt(30); writeInt(0x80808080.toInt()) },
            "EffectApplyOpacity" to sized { writeInt(if (t.reflectOpacity) 1 else 0) },
            "EffectToneAreaColor" to sized { writeInt(111); writeInt(215); writeInt(241) },
            "EffectTonePosterize" to sized {
                writeInt(if (tone?.posterize != null) 1 else 0); writeInt(steps.size)
                steps.forEach { writeInt(it.threshold); writeInt(it.densityPercent) }
            },
            "EffectWaterEdge" to sized {
                writeInt(if (border is LayerBorderEffect.Watercolor) 1 else 0); writeDouble(water.rangePx * scale.toDouble())
                writeDouble(percent(water.opacity)); writeDouble(percent(water.darkness)); writeDouble(water.blurPx * scale.toDouble())
            },
            "EffectLine" to LINE_TEMPLATE.copyOf().also {
                ByteBuffer.wrap(it).putInt(LINE_ANTI_ALIAS, if (edge.antiAlias) 1 else 0)
            },
        )
        val body = bytes {
            writeInt(VERSION)
            sections.forEach { (name, payload) -> writeInt(name.length); writeChars(name); write(payload) }
        }
        return bytes { writeInt(body.size + 4); write(body) }
    }

    /** Sections by name, each with the bytes after its name (size field included) up to the next name. */
    fun parse(blob: ByteArray): Map<String, ByteArray> {
        val buffer = ByteBuffer.wrap(blob)
        require(blob.size >= 8 && buffer.getInt(0) == blob.size) { "Layer effects size does not match" }
        var position = 8
        val out = linkedMapOf<String, ByteArray>()
        while (position < blob.size) {
            val count = buffer.getInt(position)
            require(count in 1..64 && position + 4 + count * 2 <= blob.size) { "Bad layer effect name" }
            val name = String(CharArray(count) { buffer.getChar(position + 4 + it * 2) })
            val start = position + 4 + count * 2
            val size = FIXED[name] ?: buffer.getInt(start).also { require(it >= 4) { "Bad layer effect size" } }
            require(start + size <= blob.size) { "Layer effect $name is cut short" }
            var end = start + size
            while (end < blob.size && !isName(buffer, end)) end++
            out[name] = blob.copyOfRange(start, end)
            position = end
        }
        return out
    }

    private fun isName(buffer: ByteBuffer, at: Int): Boolean {
        if (at + 16 > buffer.capacity()) return false
        val count = buffer.getInt(at)
        return count in 6..64 && (0 until 6).all { buffer.getChar(at + 4 + it * 2) == "Effect"[it] }
    }

    /** A 0–1 fraction as the stored percentage, without the float's binary tail (0.2f is 20, not 20.0000003). */
    private fun percent(fraction: Float): Double = Math.round(fraction * 1_000_000.0) / 10_000.0

    private fun buffer(bytes: ByteArray): ByteBuffer = ByteBuffer.wrap(bytes)
    private fun top(channel: Int): Long = (channel ushr 24).toLong()
    private fun bytes(block: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()
    /** A section that starts with its own size. */
    private fun sized(block: DataOutputStream.() -> Unit): ByteArray = bytes(block).let { body -> bytes { writeInt(body.size + 4); write(body) } }

    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private const val VERSION = 2
    private const val TONE_SIZE = 76
    private const val FIXED_DENSITY = 20
    private const val TONE_WORD_44 = 30
    private const val LINE_ANTI_ALIAS = 120
    private val FIXED = mapOf("EffectEdge" to 24, "EffectTone" to TONE_SIZE)
    private val DOTS = mapOf(1 to ToneDotShape.CIRCLE, 2 to ToneDotShape.SQUARE, 4 to ToneDotShape.LINE)

    /** The Extract lines section as stored on a raster layer, switched off (EX only; carried as is). */
    private val LINE_TEMPLATE = hex("000000740000000000000001f0f0f0f0000000000000000000000000000000000000000f40140000000000004014000000000000" +
        "00000004000000000000000100000001000000010000000200000001000000030000000100000003000000400000004b0000008000000032000000c0" +
        "000000190000000100000001000000c8")
}

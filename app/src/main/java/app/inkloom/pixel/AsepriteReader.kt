package app.inkloom.pixel

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * Reads Aseprite files (.aseprite / .ase), ported from 像素 and written from the published file
 * format: RGBA, greyscale and indexed colour; layers and groups; frames with their times; linked
 * cels; tags. Tilemap cels are skipped.
 */
object AsepriteReader {
    class FormatError(message: String) : IllegalArgumentException(message)

    /** A layer in file order (bottom first); [level] nests it under the nearest group one level up. */
    data class Layer(val name: String, val visible: Boolean, val opacity: Int, val blend: Int, val group: Boolean, val level: Int, val background: Boolean)

    /** One frame: its time and, per layer index, a whole-canvas ARGB cel (non-premultiplied). */
    class Frame(val durationMs: Int, val cels: Map<Int, IntArray>)

    /** A tag over frames [from]..[to]; [direction] 0 forward, 1 reverse, 2 ping-pong. */
    data class Tag(val name: String, val from: Int, val to: Int, val direction: Int = 0)

    class File(val width: Int, val height: Int, val layers: List<Layer>, val frames: List<Frame>, val tags: List<Tag>,
               /** Pixel width over height from the header's pixel ratio. */
               val pixelAspect: Float = 1f) {
        /** The visible pixel layers of [frame] stacked bottom to top, hidden groups hiding their contents. */
        fun flatten(frame: Int): IntArray {
            val out = IntArray(width * height)
            val shown = visibleLayers()
            frames[frame].cels.toSortedMap().forEach { (index, pixels) ->
                if (index !in shown) return@forEach
                val opacity = layers[index].opacity / 255f
                for (i in out.indices) if (pixels[i] ushr 24 != 0) out[i] = PixelOps.over(pixels[i], out[i], opacity)
            }
            return out
        }

        /** Indices of pixel layers that show: visible themselves and inside visible groups only. */
        fun visibleLayers(): Set<Int> = buildSet {
            val groupVisible = ArrayList<Boolean>()
            layers.forEachIndexed { index, layer ->
                while (groupVisible.size > layer.level) groupVisible.removeAt(groupVisible.lastIndex)
                val parentsShown = groupVisible.all { it }
                if (layer.group) groupVisible += layer.visible
                else if (layer.visible && parentsShown) add(index)
            }
        }
    }

    const val MAX_SIDE = 4096
    /** Most pixels every cel together may hold (about 96 MB). */
    private const val MAX_PIXELS = 24L * 1024 * 1024

    fun isAseprite(bytes: ByteArray) = bytes.size >= 128 && (bytes[4].toInt() and 255) == 0xE0 && (bytes[5].toInt() and 255) == 0xA5

    private class Cel(val x: Int, val y: Int, val w: Int, val h: Int, val pixels: IntArray?, val linkTo: Int)

    fun read(bytes: ByteArray): File {
        if (!isAseprite(bytes)) throw FormatError("Not an Aseprite file")
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.position(6)
        val frameCount = u16(b); val width = u16(b); val height = u16(b); val depth = u16(b)
        val headerFlags = b.int
        if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) throw FormatError("Canvas ${width}×$height is too big")
        if (depth != 32 && depth != 16 && depth != 8) throw FormatError("Colour depth $depth")
        if (frameCount < 1) throw FormatError("No frames")
        b.position(28)
        val transparent = u8(b)
        b.position(34)
        val pixelW = u8(b); val pixelH = u8(b)
        b.position(128)
        val layers = ArrayList<Layer>()
        val palette = IntArray(256)
        val durations = ArrayList<Int>()
        val tags = ArrayList<Tag>()
        val cels = HashMap<Long, Cel>()
        var budget = 0L
        for (f in 0 until frameCount) {
            val frameStart = b.position()
            val frameSize = b.int
            if (u16(b) != 0xF1FA) throw FormatError("Bad frame $f")
            val oldChunks = u16(b)
            durations += u16(b).coerceIn(10, 65535)
            b.position(b.position() + 2)
            val newChunks = b.int
            repeat(if (newChunks != 0) newChunks else oldChunks) {
                val start = b.position()
                val size = b.int
                val type = u16(b)
                if (size < 6) throw FormatError("Bad chunk")
                when (type) {
                    0x2004 -> {
                        val flags = u16(b); val kind = u16(b); val level = u16(b); u16(b); u16(b)
                        val blend = u16(b); val opacity = u8(b); b.position(b.position() + 3)
                        layers += Layer(string(b), flags and 1 != 0, if (headerFlags and 1 != 0) opacity else 255, blend, kind == 1, level, flags and 8 != 0)
                    }
                    0x2005 -> {
                        val layer = u16(b); val x = b.short.toInt(); val y = b.short.toInt(); val opacity = u8(b)
                        val kind = u16(b); b.short; b.position(b.position() + 5)
                        val cel = when (kind) {
                            0, 2 -> {
                                val w = u16(b); val h = u16(b)
                                budget += w.toLong() * h
                                if (budget > MAX_PIXELS) throw FormatError("Too many pixels")
                                val bpp = depth / 8
                                val data = if (kind == 0) ByteArray(w * h * bpp).also(b::get) else inflate(bytes, b.position(), start + size - b.position(), w * h * bpp)
                                val background = layers.getOrNull(layer)?.background == true
                                Cel(x, y, w, h, pixels(data, w * h, depth, palette, if (background) -1 else transparent, opacity), -1)
                            }
                            1 -> Cel(0, 0, 0, 0, null, u16(b))
                            else -> null
                        }
                        if (cel != null) cels[key(layer, f)] = cel
                    }
                    0x2019 -> {
                        b.int; val first = b.int; val last = b.int; b.position(b.position() + 8)
                        for (i in first..last) {
                            val flags = u16(b)
                            val r = u8(b); val g = u8(b); val bl = u8(b); val a = u8(b)
                            if (i in 0..255) palette[i] = (a shl 24) or (r shl 16) or (g shl 8) or bl
                            if (flags and 1 != 0) string(b)
                        }
                    }
                    0x0004, 0x0011 -> {
                        var index = 0
                        repeat(u16(b)) {
                            index += u8(b)
                            val count = u8(b).let { if (it == 0) 256 else it }
                            repeat(count) {
                                var r = u8(b); var g = u8(b); var bl = u8(b)
                                if (type == 0x0011) { r = r * 255 / 63; g = g * 255 / 63; bl = bl * 255 / 63 }
                                if (index in 0..255) palette[index] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                                index++
                            }
                        }
                    }
                    0x2018 -> {
                        val n = u16(b); b.position(b.position() + 8)
                        repeat(n) {
                            val from = u16(b); val to = u16(b); val direction = u8(b)
                            b.position(b.position() + 2 + 6 + 3 + 1)
                            tags += Tag(string(b), from, to, if (direction == 3) 2 else direction.coerceIn(0, 2))
                        }
                    }
                }
                b.position(start + size)
            }
            b.position(frameStart + frameSize)
        }
        val frames = (0 until frameCount).map { f ->
            val placed = HashMap<Int, IntArray>()
            layers.indices.forEach { index ->
                if (layers[index].group) return@forEach
                var cel = cels[key(index, f)] ?: return@forEach
                if (cel.pixels == null) cel = cels[key(index, cel.linkTo)]?.takeIf { cel.linkTo in 0 until f && it.pixels != null } ?: return@forEach
                placed[index] = place(width, height, requireNotNull(cel.pixels), cel.x, cel.y, cel.w, cel.h)
            }
            Frame(durations[f], placed)
        }
        return File(width, height, layers, frames, tags, if (pixelW > 0 && pixelH > 0) pixelW.toFloat() / pixelH else 1f)
    }

    private fun place(width: Int, height: Int, pixels: IntArray, x: Int, y: Int, w: Int, h: Int): IntArray {
        val out = IntArray(width * height)
        for (row in 0 until h) {
            val ty = y + row
            if (ty !in 0 until height) continue
            for (col in 0 until w) {
                val tx = x + col
                if (tx in 0 until width) out[ty * width + tx] = pixels[row * w + col]
            }
        }
        return out
    }

    private fun key(layer: Int, frame: Int) = layer.toLong() shl 32 or frame.toLong()

    private fun pixels(data: ByteArray, count: Int, depth: Int, palette: IntArray, transparent: Int, opacity: Int): IntArray = IntArray(count) { i ->
        fun u(k: Int) = data.getOrElse(k) { 0 }.toInt() and 255
        val p = when (depth) {
            32 -> (u(i * 4 + 3) shl 24) or (u(i * 4) shl 16) or (u(i * 4 + 1) shl 8) or u(i * 4 + 2)
            16 -> (u(i * 2 + 1) shl 24) or (u(i * 2) * 0x010101)
            else -> u(i).let { index -> if (index == transparent) 0 else palette[index] }
        }
        if (opacity >= 255) p else (((p ushr 24) * opacity / 255) shl 24) or (p and 0xFFFFFF)
    }

    private fun inflate(bytes: ByteArray, offset: Int, length: Int, expected: Int): ByteArray {
        val inflater = Inflater().apply { setInput(bytes, offset, maxOf(0, length)) }
        val out = ByteArray(expected)
        var n = 0
        while (n < expected && !inflater.finished()) {
            val got = inflater.inflate(out, n, expected - n)
            if (got == 0 && inflater.needsInput()) break
            n += got
        }
        inflater.end()
        return out
    }

    private fun string(b: ByteBuffer): String = String(ByteArray(u16(b)).also(b::get), Charsets.UTF_8)
    private fun u8(b: ByteBuffer) = b.get().toInt() and 255
    private fun u16(b: ByteBuffer) = b.short.toInt() and 0xFFFF
}

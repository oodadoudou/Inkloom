package app.inkloom.pixel

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater

/**
 * Writes Aseprite files (RGBA) from whole-canvas layers: [layers] bottom first, and per frame its
 * time and one straight-ARGB cel per layer (null where the layer is empty in that frame). Cels are
 * cropped to their painted pixels and zlib-compressed, as Aseprite writes them.
 */
object AsepriteWriter {
    class Frame(val durationMs: Int, val cels: List<IntArray?>)

    /** Tilemap layers: one tileset of [size]-pixel [tiles], and per layer index its tile numbers ([columns] × [rows]). */
    class Tilemap(val size: Int, val tiles: List<IntArray>, val columns: Int, val rows: Int, val layers: Map<Int, IntArray>)

    fun write(out: OutputStream, width: Int, height: Int, layers: List<String>, frames: List<Frame>, tags: List<AsepriteReader.Tag> = emptyList(),
              /** Pixel width over height, written as Aseprite's pixel ratio (2:1 or 1:2). */
              pixelAspect: Float = 1f,
              /** Layers written as tilemap layers over one tileset (first frame only). */
              tilemap: Tilemap? = null,
              /** The ICC profile the layers' colours are in, as Aseprite's colour profile chunk; null is sRGB. */
              profile: ByteArray? = null) {
        require(width in 1..65535 && height in 1..65535 && frames.isNotEmpty() && layers.isNotEmpty())
        require(frames.all { it.cels.size == layers.size && it.cels.all { cel -> cel == null || cel.size == width * height } })
        val body = ByteArrayOutputStream()
        frames.forEachIndexed { index, frame ->
            val chunks = ArrayList<ByteArray>()
            if (index == 0) chunks += colorProfileChunk(profile)
            if (index == 0 && tilemap != null) chunks += tilesetChunk(tilemap)
            if (index == 0) layers.forEachIndexed { i, name -> chunks += layerChunk(name, tilemap?.layers?.containsKey(i) == true) }
            if (index == 0 && tags.isNotEmpty()) chunks += tagsChunk(tags, frames.size)
            frame.cels.forEachIndexed { layer, pixels ->
                val ids = tilemap?.layers?.get(layer)
                if (ids != null) chunks += tilemapCelChunk(layer, ids, tilemap.columns, tilemap.rows)
                else pixels?.let { celChunk(layer, it, width, height) }?.let(chunks::add)
            }
            val content = chunks.fold(ByteArray(0)) { a, b -> a + b }
            body.write(le(16) {
                putInt(16 + content.size); putShort(0xF1FA.toShort()); putShort(minOf(chunks.size, 0xFFFF).toShort())
                putShort(frame.durationMs.coerceIn(1, 65535).toShort()); position(12); putInt(chunks.size)
            })
            body.write(content)
        }
        val bytes = body.toByteArray()
        out.write(le(128) {
            putInt(128 + bytes.size); putShort(0xA5E0.toShort()); putShort(frames.size.toShort())
            putShort(width.toShort()); putShort(height.toShort()); putShort(32)
            putInt(1) // layer opacity is valid
            putShort(100); putInt(0); putInt(0)
            put(0); put(0); put(0); put(0) // transparent index, unused
            putShort(0) // colour count
            if (pixelAspect >= 2f) { put(2); put(1) } else if (pixelAspect <= .5f) { put(1); put(2) } else { put(1); put(1) }
        })
        out.write(bytes)
        out.flush()
    }

    /** Aseprite's colour profile chunk (0x2007): sRGB, or the embedded ICC profile. */
    private fun colorProfileChunk(profile: ByteArray?): ByteArray {
        val header = le(16) { putShort(if (profile == null) 1 else 2); putShort(0); putInt(0) }
        return chunk(0x2007, if (profile == null) header else header + le(4) { putInt(profile.size) } + profile)
    }

    private fun tagsChunk(tags: List<AsepriteReader.Tag>, frameCount: Int): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(le(10) { putShort(tags.size.toShort()) })
        tags.forEach { tag ->
            val text = tag.name.take(64).toByteArray(Charsets.UTF_8)
            val from = tag.from.coerceIn(0, frameCount - 1); val to = tag.to.coerceIn(from, frameCount - 1)
            body.write(le(17) { putShort(from.toShort()); putShort(to.toShort()); put(tag.direction.coerceIn(0, 2).toByte()) })
            body.write(le(2) { putShort(text.size.toShort()) }); body.write(text)
        }
        return chunk(0x2018, body.toByteArray())
    }

    private fun layerChunk(name: String, tilemap: Boolean = false): ByteArray {
        val text = name.take(64).toByteArray(Charsets.UTF_8)
        return chunk(0x2004, le(16) {
            putShort(3) // visible and editable
            putShort(if (tilemap) 2 else 0); putShort(0); putShort(0); putShort(0); putShort(0) // kind, level 0, blend normal
            put(255.toByte())
        } + le(2) { putShort(text.size.toShort()) } + text + (if (tilemap) le(4) { putInt(0) } else ByteArray(0)))
    }

    /** Tileset 0 with its tiles stored in the file, tile 0 the empty tile, as Aseprite expects. */
    private fun tilesetChunk(map: Tilemap): ByteArray {
        val size = map.size; val count = map.tiles.size + 1
        val raw = ByteArray(size * size * count * 4)
        map.tiles.forEachIndexed { t, tile ->
            tile.forEachIndexed { i, p ->
                val k = ((t + 1) * size * size + i) * 4
                raw[k] = (p ushr 16).toByte(); raw[k + 1] = (p ushr 8).toByte(); raw[k + 2] = p.toByte(); raw[k + 3] = (p ushr 24).toByte()
            }
        }
        val data = deflate(raw)
        val name = "Tiles".toByteArray()
        return chunk(0x2023, le(4 + 4 + 4 + 2 + 2 + 2 + 14) {
            putInt(0); putInt(2); putInt(count); putShort(size.toShort()); putShort(size.toShort()); putShort(1)
        } + le(2) { putShort(name.size.toShort()) } + name + le(4) { putInt(data.size) } + data)
    }

    private fun tilemapCelChunk(layer: Int, ids: IntArray, columns: Int, rows: Int): ByteArray {
        val raw = le(ids.size * 4) { ids.forEach(::putInt) }
        return chunk(0x2005, le(16 + 2 + 2 + 2 + 4 * 4 + 10) {
            putShort(layer.toShort()); putShort(0); putShort(0); put(255.toByte()); putShort(3); putShort(0); position(16)
            putShort(columns.toShort()); putShort(rows.toShort()); putShort(32)
            putInt(0x1fffffff); putInt(0x20000000); putInt(0x40000000); putInt(0x80000000.toInt())
        } + deflate(raw))
    }

    /** The cel cropped to its painted pixels, or null when the layer has none in this frame. */
    private fun celChunk(layer: Int, pixels: IntArray, width: Int, height: Int): ByteArray? {
        var left = width; var top = height; var right = -1; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) if (pixels[y * width + x] ushr 24 != 0) {
            if (x < left) left = x; if (x > right) right = x; if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < 0) return null
        val w = right - left + 1; val h = bottom - top + 1
        val raw = ByteArray(w * h * 4)
        var k = 0
        for (y in top..bottom) for (x in left..right) {
            val p = pixels[y * width + x]
            raw[k++] = (p ushr 16).toByte(); raw[k++] = (p ushr 8).toByte(); raw[k++] = p.toByte(); raw[k++] = (p ushr 24).toByte()
        }
        return chunk(0x2005, le(16 + 4) {
            putShort(layer.toShort()); putShort(left.toShort()); putShort(top.toShort()); put(255.toByte())
            putShort(2) // compressed image
            putShort(0); position(16); putShort(w.toShort()); putShort(h.toShort())
        } + deflate(raw))
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(bytes); deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }

    private fun chunk(type: Int, body: ByteArray) = le(6) { putInt(6 + body.size); putShort(type.toShort()) } + body

    private fun le(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()
}

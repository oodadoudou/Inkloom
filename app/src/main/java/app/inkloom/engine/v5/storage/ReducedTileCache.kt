package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.android.PixelMemoryPressure
import app.inkloom.engine.v5.android.PixelMemoryPressureCoordinator
import app.inkloom.engine.v5.android.PixelMemoryTrimResult
import app.inkloom.engine.v5.android.PixelMemoryTrimmable
import app.inkloom.engine.v5.surface.Argb8888TileBuffer
import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileBuffer
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.RgbaF16TileBuffer

/**
 * Saved tiles made smaller, for the small pictures of a layer or page (layer thumbnails, the
 * navigator, page previews), which are drawn again after every stroke.
 *
 * Each pixel is the mean of a square of the tile's own, colours and coverage alike. A tile is known by the
 * hash of its blob, which names its pixels for good: after a stroke only the tiles it touched are
 * read, an undo reads none, and a flat fill is one entry however many tiles it covers.
 */
internal class ReducedTileCache(private val maximumBytes: Long) : PixelMemoryTrimmable {
    /** [width] × [height] is the part of the tile inside its page; what lies outside does not count. */
    private data class Key(val hash: String, val format: PixelTileFormat, val factor: Int, val width: Int, val height: Int)

    /** An [IntArray] or [LongArray] in the tile's format; one element where every pixel is the same. */
    private class Entry(val pixels: Any) {
        val bytes: Long get() = OVERHEAD_BYTES + when (pixels) {
            is IntArray -> pixels.size * 4L
            is LongArray -> pixels.size * 8L
            else -> 0L
        }
    }

    private val entries = LinkedHashMap<Key, Entry>(256, .75f, true)
    private var bytes = 0L

    /** Tiles read to be made smaller, for tests. */
    var tilesRead = 0
        private set

    val retainedByteSize: Long @Synchronized get() = bytes

    // Later than the screen's own caches, which come back faster.
    override val memoryTrimPriority: Int get() = 60

    @Synchronized
    override fun trimPixelMemory(pressure: PixelMemoryPressure): PixelMemoryTrimResult {
        if (pressure == PixelMemoryPressure.UI_HIDDEN) return PixelMemoryTrimResult()
        val released = bytes
        entries.clear()
        bytes = 0L
        return PixelMemoryTrimResult(releasedCpuBytes = released)
    }

    /**
     * The tiles of [parsed] that touch [area] (its own pixels) as a surface [factor] times smaller;
     * its last column and row stand for what is left of the page there. [load] opens the surface
     * without the tiles it is told to skip.
     */
    fun surface(parsed: PixelTileArchiveCodec.Parsed, factor: Int, area: PixelRect,
                load: (skip: (PixelTileKey) -> Boolean) -> PixelTileSurfaceSnapshot): PixelTileSurface {
        val manifest = parsed.manifest
        val tile = manifest.tileSize
        require(factor >= 1 && tile % factor == 0) { "A $tile px tile cannot be made $factor times smaller" }
        val format = PixelTileFormat.fromManifestId(manifest.pixelFormat)
        val small = tile / factor
        class Shown(val key: PixelTileKey, val cache: Key) { var entry: Entry? = null }
        val shown = manifest.tiles.mapNotNull { info ->
            val left = info.column * tile
            val top = info.row * tile
            if (left >= area.right || top >= area.bottom || left + tile <= area.left || top + tile <= area.top) return@mapNotNull null
            Shown(PixelTileKey(info.column, info.row), Key(info.blobSha256, format, factor,
                minOf(tile, manifest.logicalWidth - left), minOf(tile, manifest.logicalHeight - top)))
        }
        val missing = synchronized(this) { shown.filter { part -> part.entry = entries[part.cache]; part.entry == null } }
        if (missing.isNotEmpty()) {
            val wanted = missing.mapTo(HashSet(missing.size * 2)) { it.key }
            val source = load { it !in wanted }
            // One flat fill is one blob: it is read once here too.
            val made = HashMap<Key, Entry>()
            missing.forEach { part ->
                part.entry = made.getOrPut(part.cache) { Entry(reduced(pixelsOf(source, part.key), tile, factor, part.cache.width, part.cache.height)) }
            }
            synchronized(this) {
                tilesRead += made.size
                made.forEach { (key, entry) -> entries.put(key, entry)?.let { bytes -= it.bytes }; bytes += entry.bytes }
                val eldest = entries.entries.iterator()
                while (bytes > maximumBytes && eldest.hasNext()) { bytes -= eldest.next().value.bytes; eldest.remove() }
            }
        }
        val output = PixelTileSurface(up(manifest.logicalWidth, factor), up(manifest.logicalHeight, factor), tile, pixelFormat = format)
        output.beginWrite("smaller copy").use { write ->
            shown.groupBy { PixelTileKey(it.key.column / factor, it.key.row / factor) }.forEach { (key, parts) ->
                val whole = PixelRect(0, 0, minOf(tile, output.logicalWidth - key.column * tile), minOf(tile, output.logicalHeight - key.row * tile))
                fun place(put: (pixels: Any, row: Int, at: Int, width: Int) -> Unit, stride: Int) = parts.forEach { part ->
                    val pixels = requireNotNull(part.entry).pixels
                    val at = (part.key.row % factor) * small * stride + (part.key.column % factor) * small
                    for (row in 0 until up(part.cache.height, factor)) put(pixels, row, at + row * stride, up(part.cache.width, factor))
                }
                if (format.isHighPrecision) write.editTileF16(key, whole) { target, stride ->
                    place({ pixels, row, at, width ->
                        pixels as LongArray
                        if (pixels.size == 1) target.fill(pixels[0], at, at + width) else System.arraycopy(pixels, row * width, target, at, width)
                    }, stride)
                } else write.editTile(key, whole) { target, stride ->
                    place({ pixels, row, at, width ->
                        pixels as IntArray
                        if (pixels.size == 1) target.fill(pixels[0], at, at + width) else System.arraycopy(pixels, row * width, target, at, width)
                    }, stride)
                }
            }
            write.commit().close()
        }
        return output
    }

    /** The tile's pixels; one only on disk is read past the tiles kept in memory, so it pushes none of those out. */
    private fun pixelsOf(source: PixelTileSurfaceSnapshot, key: PixelTileKey): PixelTileBuffer {
        val tile = requireNotNull(source.tilePixelsAt(key)) { "Tile $key was not loaded" }
        val backing = tile.backing
        return if (tile.isResident || backing == null) tile.buffer else backing.read(tile.format, tile.pixelCount)
    }

    private fun reduced(tile: PixelTileBuffer, stride: Int, factor: Int, width: Int, height: Int): Any {
        val columns = up(width, factor)
        val rows = up(height, factor)
        return when (tile) {
            is Argb8888TileBuffer -> {
                val out = IntArray(columns * rows)
                for (row in 0 until rows) for (column in 0 until columns) {
                    var a = 0; var r = 0; var g = 0; var b = 0
                    val right = minOf(width, (column + 1) * factor)
                    val bottom = minOf(height, (row + 1) * factor)
                    for (y in row * factor until bottom) for (at in y * stride + column * factor until y * stride + right) {
                        val c = tile.values[at]
                        a += c ushr 24; r += c ushr 16 and 255; g += c ushr 8 and 255; b += c and 255
                    }
                    val count = (right - column * factor) * (bottom - row * factor)
                    val half = count / 2
                    out[row * columns + column] = ((a + half) / count shl 24) or ((r + half) / count shl 16) or ((g + half) / count shl 8) or ((b + half) / count)
                }
                if (out.all { it == out[0] }) intArrayOf(out[0]) else out
            }
            is RgbaF16TileBuffer -> {
                val out = LongArray(columns * rows)
                for (row in 0 until rows) for (column in 0 until columns) {
                    var a = 0f; var r = 0f; var g = 0f; var b = 0f
                    val right = minOf(width, (column + 1) * factor)
                    val bottom = minOf(height, (row + 1) * factor)
                    for (y in row * factor until bottom) for (at in y * stride + column * factor until y * stride + right) {
                        val c = tile.values[at]
                        if (c == 0L) continue
                        r += PackedRgbaF16.premultipliedRed(c); g += PackedRgbaF16.premultipliedGreen(c)
                        b += PackedRgbaF16.premultipliedBlue(c); a += PackedRgbaF16.alpha(c)
                    }
                    val count = (right - column * factor) * (bottom - row * factor)
                    out[row * columns + column] = PackedRgbaF16.packPremultiplied(r / count, g / count, b / count, a / count)
                }
                if (out.all { it == out[0] }) longArrayOf(out[0]) else out
            }
            else -> error("Unknown tile pixels")
        }
    }

    companion object {
        /** Room for the small pictures of a few dozen layers, a twelfth of what the app may use at most. */
        val shared = ReducedTileCache(minOf(Runtime.getRuntime().maxMemory() / 12, 48L shl 20)).also(PixelMemoryPressureCoordinator::register)

        private const val OVERHEAD_BYTES = 120L
        private const val MAX_FACTOR = 32

        private fun up(size: Int, factor: Int) = (size + factor - 1) / factor

        /** The most a tile can be made smaller and still have a pixel for each one of a picture at this scale; 1 if not at all. */
        fun factorFor(scaleX: Float, scaleY: Float, tileSize: Int): Int {
            var factor = 1
            while (factor * 2 <= minOf(MAX_FACTOR, tileSize) && maxOf(scaleX, scaleY) * factor * 2 <= 1.0001f) factor *= 2
            return factor
        }
    }
}

package app.inkloom.ui

import java.io.File

/**
 * A least-recently-used map holding at most [maxBytes] of values. A value bigger than the whole
 * budget is never kept. Evicted values are only dropped, never recycled: one may still be on screen.
 */
internal class ByteBoundedLruCache<K : Any, V : Any>(private val maxBytes: Long, private val sizeOf: (V) -> Long) {
    init { require(maxBytes > 0) }
    private val entries = LinkedHashMap<K, V>(16, .75f, true)
    private var bytes = 0L

    @Synchronized operator fun get(key: K): V? = entries[key]

    /** Keeps [value] under [key], evicting the least recently used entries; false when it is too big to keep. */
    @Synchronized fun put(key: K, value: V): Boolean {
        entries.remove(key)?.let { bytes -= sizeOf(it) }
        val size = sizeOf(value)
        if (size > maxBytes) return false
        while (bytes + size > maxBytes && entries.isNotEmpty()) {
            val eldest = entries.entries.first()
            bytes -= sizeOf(eldest.value)
            entries.remove(eldest.key)
        }
        entries[key] = value
        bytes += size
        return true
    }

    @Synchronized fun retainedBytes(): Long = bytes

    /** Keys from least to most recently used. */
    @Synchronized fun keys(): List<K> = entries.keys.toList()
}

/**
 * What makes two thumbnails the same picture: the source with its settings, the pixel size it is
 * drawn at (rounded up to a few steps, so a tile and a grid cell share one render) and, for a file,
 * its length and modification time, so an image edited in place is drawn again.
 */
internal data class SourceThumbnailKey(val source: BrushSourcePreview, val side: Int, val fileVersion: Long) {
    companion object {
        private val SIDES = intArrayOf(64, 96, 128, 192, 256)

        fun side(pixels: Float): Int = SIDES.firstOrNull { it >= pixels } ?: SIDES.last()

        fun of(source: BrushSourcePreview, pixels: Float, version: (String) -> Long = ::fileVersion): SourceThumbnailKey =
            SourceThumbnailKey(source, side(pixels), source.path?.let(version) ?: 0L)

        fun fileVersion(path: String): Long = File(path).let { if (it.isFile) it.lastModified() * 31 + it.length() else -1L }
    }
}

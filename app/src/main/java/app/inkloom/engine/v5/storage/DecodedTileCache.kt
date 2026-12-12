package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.TilePixels
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

/**
 * Decoded tiles by the content hash of their blob.
 *
 * A published tile's pixels never change, so every surface read from the same blob can show one
 * array instead of decoding its own: the canvas, a layer thumbnail and the navigator all open the
 * same layers, and identical tiles of one flat fill are one blob. Entries are weak, so the cache
 * itself keeps nothing alive; a tile is found only while some surface still holds it.
 *
 * A blob's hash names its pixels wherever the file lies, so one cache serves every store: the
 * editor and its panels each open the document's tiles through a store of their own.
 */
internal class DecodedTileCache {
    companion object {
        val shared = DecodedTileCache()
    }

    private class Entry(
        pixels: TilePixels,
        val hash: String,
        val codec: String,
        val rawCrc32: String,
        queue: ReferenceQueue<TilePixels>,
    ) : WeakReference<TilePixels>(pixels, queue)

    private val entries = HashMap<String, Entry>()
    private val collected = ReferenceQueue<TilePixels>()

    /** The tile decoded from [hash] earlier, if it is still in use and was verified against the same [rawCrc32]. */
    @Synchronized
    fun find(hash: String, codec: String, rawCrc32: String): TilePixels? {
        drain()
        val entry = entries[hash] ?: return null
        return if (entry.codec == codec && entry.rawCrc32 == rawCrc32) entry.get() else null
    }

    /** [pixels] must be a tile that is never written again. */
    @Synchronized
    fun put(hash: String, codec: String, rawCrc32: String, pixels: TilePixels) {
        drain()
        if (entries[hash]?.get() == null) entries[hash] = Entry(pixels, hash, codec, rawCrc32, collected)
    }

    @get:Synchronized
    val size: Int get() { drain(); return entries.size }

    private fun drain() {
        while (true) {
            val entry = collected.poll() as? Entry ?: return
            if (entries[entry.hash] === entry) entries.remove(entry.hash)
        }
    }
}

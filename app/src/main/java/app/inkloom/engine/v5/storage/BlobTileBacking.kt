package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PixelTileBuffer
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.TileBacking
import java.io.File

/**
 * A tile's way back to the blob it was read from or saved to. While any tile depends on a blob,
 * the store's collection keeps the blob, whether a document still refers to it or not (an undo
 * step can hold pixels no saved document has any more).
 */
internal class BlobTileBacking(
    private val file: File,
    private val hash: String,
    private val rawCrc32: String,
    /** The blob's size, where the manifest gave it; -1 if not checked. */
    private val compressedBytes: Int = -1,
) : TileBacking {
    override fun read(format: PixelTileFormat, pixelCount: Int): PixelTileBuffer {
        val blob = file.readBytes()
        check(compressedBytes < 0 || blob.size == compressedBytes) { "Tile blob $hash has the wrong size" }
        return PixelTileArchiveCodec.readTile(blob, rawCrc32, format, pixelCount)
    }

    /** The blob as a manifest names it, if it lies in [directory] and is whole. */
    fun storedIn(directory: File): PixelTileArchiveCodec.StoredBlob? = if (compressedBytes < 0 || file.parentFile != directory ||
        file.length() != compressedBytes.toLong()) null else PixelTileArchiveCodec.StoredBlob(hash, rawCrc32, compressedBytes)

    override fun retain() = synchronized(users) { users[hash] = (users[hash] ?: 0) + 1 }

    override fun release() = synchronized(users) {
        val count = users[hash] ?: return@synchronized
        if (count <= 1) users.remove(hash) else users[hash] = count - 1
    }

    companion object {
        private val users = HashMap<String, Int>()

        fun inUse(hash: String): Boolean = synchronized(users) { hash in users }
    }
}

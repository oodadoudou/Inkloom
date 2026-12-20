package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.surface.PixelTileKey

/**
 * How much paint one stroke has laid at each pixel, in 16 bits, kept beside its pixels while it is
 * drawn. It follows the delta's checkpoints: each keeps the tiles as they were when it was opened.
 */
class StrokeCoverageTiles(private val tileSize: Int) {
    private val tiles = HashMap<PixelTileKey, ShortArray>()
    private val checkpoints = ArrayDeque<Pair<Long, HashMap<PixelTileKey, ShortArray?>>>()

    val byteSize: Long get() = tiles.size.toLong() * tileSize * tileSize * 2L

    /** The tile's values, to be changed in place; saved first for the newest checkpoint. */
    fun edit(key: PixelTileKey): ShortArray {
        val tile = tiles[key]
        checkpoints.lastOrNull()?.second?.let { saved -> if (key !in saved) saved[key] = tile?.copyOf() }
        return tile ?: ShortArray(tileSize * tileSize).also { tiles[key] = it }
    }

    fun openCheckpoint(id: Long) { checkpoints.addLast(id to HashMap()) }

    /** Back to when [id] was opened; it stays open, later ones are dropped. */
    fun rollbackToCheckpoint(id: Long) {
        check(checkpoints.any { it.first == id }) { "Unknown checkpoint" }
        while (true) {
            val (opened, saved) = checkpoints.last()
            saved.forEach { (key, tile) -> if (tile == null) tiles.remove(key) else tiles[key] = tile }
            saved.clear()
            if (opened == id) return
            checkpoints.removeLast()
        }
    }

    fun releaseOldestCheckpoint() { checkpoints.removeFirst() }

    companion object {
        /** A pixel the stroke has painted in full. */
        const val FULL: Short = -1
        fun value(stored: Short): Float = (stored.toInt() and 0xffff) / 65_535f
        fun stored(value: Float): Short = (value.coerceIn(0f, 1f) * 65_535f + .5f).toInt().toShort()
    }
}

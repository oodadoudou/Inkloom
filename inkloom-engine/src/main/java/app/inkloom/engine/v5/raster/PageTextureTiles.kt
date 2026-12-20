package app.inkloom.engine.v5.raster

/**
 * A texture that stays on the page, read once for each page pixel: the dabs of a stroke overlap, so
 * reading it for every dab repeats the same work many times. Keeps the [MAXIMUM_TILES] used last.
 */
class PageTextureTiles(private val tileSize: Int, private val source: Source) {
    fun interface Source { fun at(x: Int, y: Int): Float }

    private val tiles = object : LinkedHashMap<Long, Tile>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Tile>): Boolean = size > MAXIMUM_TILES
    }

    /** The part of the texture on one page tile, for one thread at a time. */
    @Synchronized fun tile(column: Int, row: Int): Tile =
        tiles.getOrPut(row.toLong() shl 32 or column.toLong()) { Tile(column * tileSize, row * tileSize) }

    inner class Tile internal constructor(private val left: Int, private val top: Int) {
        private val values = FloatArray(tileSize * tileSize).also { it.fill(Float.NaN) }

        /** The texture at the page pixel (x, y), which lies on this tile. */
        fun at(x: Int, y: Int): Float {
            val index = (y - top) * tileSize + x - left
            val known = values[index]
            if (!known.isNaN()) return known
            return source.at(x, y).also { values[index] = it }
        }
    }

    companion object { const val MAXIMUM_TILES = 32 }
}

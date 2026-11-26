package app.inkloom.pixel

import app.inkloom.document.PageTileset

/** Keeping a page's tileset and a layer's tiles in step: syncing, counting, removing and placing tiles. */
object Tilesets {
    fun tiles(set: PageTileset): List<IntArray> = set.tiles.map(TileCodec::decode)

    /** [tile] flipped left-right and/or top-bottom. */
    fun variant(tile: IntArray, size: Int, flipX: Boolean, flipY: Boolean) = IntArray(tile.size) { i ->
        val x = i % size; val y = i / size
        tile[(if (flipY) size - 1 - y else y) * size + (if (flipX) size - 1 - x else x)]
    }

    private fun same(a: IntArray, b: IntArray, size: Int) = listOf(false to false, true to false, false to true, true to true)
        .any { (fx, fy) -> variant(b, size, fx, fy).contentEquals(a) }

    /** Every painted cell of the layer, as (column, row) to its tile. */
    fun cells(pixels: IntArray, width: Int, height: Int, size: Int): List<Pair<Pair<Int, Int>, IntArray>> {
        val columns = (width + size - 1) / size; val rows = (height + size - 1) / size
        return (0 until rows).flatMap { row -> (0 until columns).mapNotNull { column ->
            val tile = IntArray(size * size) { i ->
                val x = column * size + i % size; val y = row * size + i / size
                if (x < width && y < height) pixels[y * width + x] else 0
            }
            if (tile.all { it ushr 24 == 0 }) null else (column to row) to tile
        } }
    }

    /** [set] with every tile of the layer it lacks added at the end (a flipped copy counts as present). */
    fun sync(set: PageTileset, pixels: IntArray, width: Int, height: Int): PageTileset {
        val known = tiles(set).toMutableList()
        cells(pixels, width, height, set.size).forEach { (_, tile) -> if (known.none { same(tile, it, set.size) }) known += tile }
        return set.copy(tiles = known.map(TileCodec::encode))
    }

    /** How many cells of the layer show each tile of [set], flipped or not. */
    fun usage(set: PageTileset, pixels: IntArray, width: Int, height: Int): IntArray {
        val known = tiles(set)
        val counts = IntArray(known.size)
        cells(pixels, width, height, set.size).forEach { (_, tile) -> known.indexOfFirst { same(tile, it, set.size) }.takeIf { it >= 0 }?.let { counts[it]++ } }
        return counts
    }

    /** The cells (column, row) showing tile [index], flipped or not. */
    fun cellsOf(set: PageTileset, index: Int, pixels: IntArray, width: Int, height: Int): List<Pair<Int, Int>> {
        val tile = tiles(set).getOrNull(index) ?: return emptyList()
        return cells(pixels, width, height, set.size).filter { (_, t) -> same(t, tile, set.size) }.map { it.first }
    }

    /**
     * The layer as Aseprite tile numbers, [columns] × [rows] row by row: 0 for an empty cell, the tile's
     * position + 1, and flip bits (0x20000000 left-right, 0x40000000 top-bottom). Null when a cell holds
     * something that is not a tile of [set].
     */
    fun ids(set: PageTileset, pixels: IntArray, width: Int, height: Int): IntArray? {
        val size = set.size; val known = tiles(set)
        val columns = (width + size - 1) / size; val rows = (height + size - 1) / size
        val out = IntArray(columns * rows)
        for ((cell, tile) in cells(pixels, width, height, size)) {
            val (column, row) = cell
            val found = known.withIndex().firstNotNullOfOrNull { (i, t) ->
                listOf(false to false, true to false, false to true, true to true).firstOrNull { (fx, fy) -> variant(t, size, fx, fy).contentEquals(tile) }
                    ?.let { (fx, fy) -> (i + 1) or (if (fx) 0x20000000 else 0) or (if (fy) 0x40000000 else 0) }
            } ?: return null
            out[row * columns + column] = found
        }
        return out
    }

    fun remove(set: PageTileset, index: Int): PageTileset = set.copy(tiles = set.tiles.filterIndexed { i, _ -> i != index })

    /** [set] without the tiles no cell of the layer uses. */
    fun cleanUp(set: PageTileset, pixels: IntArray, width: Int, height: Int): PageTileset {
        val counts = usage(set, pixels, width, height)
        return set.copy(tiles = set.tiles.filterIndexed { i, _ -> counts[i] > 0 })
    }
}

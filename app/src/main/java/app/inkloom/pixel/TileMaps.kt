package app.inkloom.pixel

/**
 * Pixel art read as a tile map: the picture cut into [size]-pixel tiles, identical tiles (also when
 * flipped) kept once in a tileset, and each layer a grid of tile numbers. Numbers follow Tiled's
 * format: 0 is an empty cell, tiles count from 1, and the top bits flag a flipped tile.
 */
object TileMaps {
    const val FLIP_H = 0x80000000.toInt()
    const val FLIP_V = 0x40000000

    class Tileset(val size: Int, val tiles: List<IntArray>)

    /** One layer as tile numbers, [columns] × [rows], row by row. */
    class Layer(val name: String, val columns: Int, val rows: Int, val cells: IntArray)

    class Map(val tileset: Tileset, val layers: List<Layer>)

    /** [layers] (name to straight ARGB, all [width] × [height]) cut into tiles of [size] sharing one tileset. */
    fun build(layers: List<Pair<String, IntArray>>, width: Int, height: Int, size: Int): Map {
        require(size in 1..256 && width > 0 && height > 0)
        val columns = (width + size - 1) / size; val rows = (height + size - 1) / size
        val tiles = ArrayList<IntArray>()
        val index = HashMap<String, Int>()
        fun key(tile: IntArray) = tile.joinToString(",")
        val built = layers.map { (name, pixels) ->
            val cells = IntArray(columns * rows)
            for (row in 0 until rows) for (column in 0 until columns) {
                val tile = cut(pixels, width, height, column * size, row * size, size)
                if (tile.all { it ushr 24 == 0 }) continue
                // The tile as stored, or flipped one way or both.
                val variants = listOf(tile to 0, flipH(tile, size) to FLIP_H, flipV(tile, size) to FLIP_V, flipV(flipH(tile, size), size) to (FLIP_H or FLIP_V))
                val found = variants.firstNotNullOfOrNull { (variant, flags) -> index[key(variant)]?.let { (it + 1) or flags } }
                cells[row * columns + column] = found ?: run {
                    tiles += tile; index[key(tile)] = tiles.lastIndex; tiles.size
                }
            }
            Layer(name, columns, rows, cells)
        }
        return Map(Tileset(size, tiles), built)
    }

    /** The tileset as one image, [perRow] tiles across. */
    fun tilesetImage(tileset: Tileset, perRow: Int = 16): Triple<IntArray, Int, Int> {
        val size = tileset.size
        val across = minOf(perRow, tileset.tiles.size.coerceAtLeast(1))
        val down = (tileset.tiles.size + across - 1) / across
        val w = across * size; val h = maxOf(1, down) * size
        val out = IntArray(w * h)
        tileset.tiles.forEachIndexed { i, tile ->
            val left = (i % across) * size; val top = (i / across) * size
            for (y in 0 until size) System.arraycopy(tile, y * size, out, (top + y) * w + left, size)
        }
        return Triple(out, w, h)
    }

    /** The map as Tiled's JSON map (.tmj), using the tileset image [image] of [imageWidth] × [imageHeight]. */
    fun tmj(map: Map, image: String, imageWidth: Int, imageHeight: Int): String {
        val size = map.tileset.size
        val first = map.layers.firstOrNull()
        val columns = first?.columns ?: 0; val rows = first?.rows ?: 0
        fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val layers = map.layers.mapIndexed { i, layer ->
            val data = layer.cells.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() }
            """{"id":${i + 1},"name":${quote(layer.name)},"type":"tilelayer","width":${layer.columns},"height":${layer.rows},"x":0,"y":0,"opacity":1,"visible":true,"data":[$data]}"""
        }.joinToString(",")
        val tileset = """{"firstgid":1,"name":"tiles","tilewidth":$size,"tileheight":$size,"tilecount":${map.tileset.tiles.size},""" +
            """"columns":${imageWidth / size},"image":${quote(image)},"imagewidth":$imageWidth,"imageheight":$imageHeight,"margin":0,"spacing":0}"""
        return """{"type":"map","version":"1.10","orientation":"orthogonal","renderorder":"right-down","infinite":false,""" +
            """"width":$columns,"height":$rows,"tilewidth":$size,"tileheight":$size,"nextlayerid":${map.layers.size + 1},"nextobjectid":1,""" +
            """"layers":[$layers],"tilesets":[$tileset]}"""
    }

    /**
     * Linked tiles: for a pixel at (x, y), the same spot in every other [size]-pixel tile that was
     * identical to its tile in [pixels] (empty tiles never count as copies). Painting through it
     * keeps repeated tiles the same.
     */
    class Links(pixels: IntArray, private val width: Int, private val height: Int, private val size: Int) {
        private val columns = (width + size - 1) / size
        private val groups: kotlin.collections.Map<Int, List<Int>>

        init {
            val rows = (height + size - 1) / size
            val byContent = HashMap<String, MutableList<Int>>()
            for (row in 0 until rows) for (column in 0 until columns) {
                val tile = cut(pixels, width, height, column * size, row * size, size)
                if (tile.all { it ushr 24 == 0 }) continue
                byContent.getOrPut(tile.joinToString(",")) { mutableListOf() } += row * columns + column
            }
            groups = byContent.values.filter { it.size > 1 }.flatMap { group -> group.map { it to group } }.toMap()
        }

        fun instances(x: Int, y: Int): List<Pair<Int, Int>> {
            val own = (y / size) * columns + x / size
            val group = groups[own] ?: return emptyList()
            return group.filter { it != own }.mapNotNull { other ->
                val ox = (other % columns) * size + x % size; val oy = (other / columns) * size + y % size
                (ox to oy).takeIf { ox < width && oy < height }
            }
        }
    }

    private fun cut(pixels: IntArray, width: Int, height: Int, left: Int, top: Int, size: Int) = IntArray(size * size) { i ->
        val x = left + i % size; val y = top + i / size
        if (x < width && y < height) pixels[y * width + x] else 0
    }

    private fun flipH(tile: IntArray, size: Int) = IntArray(tile.size) { i -> tile[(i / size) * size + (size - 1 - i % size)] }
    private fun flipV(tile: IntArray, size: Int) = IntArray(tile.size) { i -> tile[(size - 1 - i / size) * size + i % size] }
}

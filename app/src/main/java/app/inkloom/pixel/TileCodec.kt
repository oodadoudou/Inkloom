package app.inkloom.pixel

/**
 * Small tiles stored as text in the page: a palette of the tile's colours, then runs of palette
 * indices, Base64-encoded. Pixel-art tiles use few colours, so they stay short.
 */
object TileCodec {
    fun encode(tile: IntArray): String {
        val palette = tile.distinct()
        require(palette.size <= 256) { "A tile may have at most 256 colours" }
        val index = palette.withIndex().associate { (i, c) -> c to i }
        val out = java.io.ByteArrayOutputStream()
        val data = java.io.DataOutputStream(out)
        data.writeShort(tile.size); data.writeShort(palette.size); palette.forEach(data::writeInt)
        var i = 0
        while (i < tile.size) {
            var run = 1
            while (i + run < tile.size && tile[i + run] == tile[i] && run < 255) run++
            data.writeByte(run); data.writeByte(index.getValue(tile[i])); i += run
        }
        data.flush()
        return java.util.Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun decode(text: String): IntArray {
        val input = java.io.DataInputStream(java.util.Base64.getDecoder().decode(text).inputStream())
        val size = input.readUnsignedShort(); val count = input.readUnsignedShort()
        require(size in 1..65535 && count in 1..256) { "Damaged tile" }
        val palette = IntArray(count) { input.readInt() }
        val out = IntArray(size); var i = 0
        while (i < size) {
            val run = input.readUnsignedByte(); val colour = palette[input.readUnsignedByte()]
            require(run > 0 && i + run <= size) { "Damaged tile" }
            out.fill(colour, i, i + run); i += run
        }
        return out
    }
}

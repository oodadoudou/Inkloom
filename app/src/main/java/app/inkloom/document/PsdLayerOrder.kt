package app.inkloom.document

/**
 * PSD record order. Photoshop and CSP store records bottom to top, and a group as its hidden
 * divider (`lsct` 3), then its children, then its folder record (`lsct` 1 or 2). Inkloom before
 * this fix wrote the reverse: top first, the folder record before its children and the divider
 * after, with its Paper layer last. Those files are recognised and turned the right way up.
 */
internal object PsdLayerOrder {
    private const val OPEN = 1
    private const val CLOSED = 2
    private const val DIVIDER = 3

    /** [layers] as read, in standard order. */
    fun standard(layers: List<PsdRasterCodec.Layer>, width: Int, height: Int): List<PsdRasterCodec.Layer> =
        if (isLegacyInkloom(layers, width, height)) layers.asReversed() else layers

    /**
     * True for the old reversed order: a folder record closes a group no divider opened, or, with
     * no groups, Inkloom's full-canvas Paper layer sits on top of everything.
     */
    fun isLegacyInkloom(layers: List<PsdRasterCodec.Layer>, width: Int, height: Int): Boolean {
        var depth = 0
        layers.forEach { layer ->
            when (layer.section) {
                DIVIDER -> depth++
                OPEN, CLOSED -> if (depth == 0) return true else depth--
            }
        }
        val top = layers.lastOrNull() ?: return false
        return layers.size > 1 && layers.none { it.section != 0 } && top.name == PAPER &&
            top.left == 0 && top.top == 0 && top.width == width && top.height == height
    }

    /** One record of the group tree: a pixel layer, or a folder with its children bottom to top. */
    sealed interface Node {
        val layer: PsdRasterCodec.Layer
        data class Pixels(override val layer: PsdRasterCodec.Layer) : Node
        data class Group(override val layer: PsdRasterCodec.Layer, val children: List<Node>) : Node
    }

    /** The group tree of standard-order [layers], bottom to top; dividers are dropped. */
    fun tree(layers: List<PsdRasterCodec.Layer>): List<Node> {
        val open = mutableListOf(mutableListOf<Node>())
        layers.forEach { layer ->
            when (layer.section) {
                DIVIDER -> open += mutableListOf<Node>()
                OPEN, CLOSED -> {
                    require(open.size > 1) { "Unbalanced PSD groups" }
                    val children = open.removeAt(open.lastIndex)
                    open.last() += Node.Group(layer, children.toList())
                }
                else -> open.last() += Node.Pixels(layer)
            }
        }
        require(open.size == 1) { "Unbalanced PSD groups" }
        return open.single().toList()
    }

    const val PAPER = "Paper"
}

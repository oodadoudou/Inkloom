package app.inkloom.document

/** Layer storage is a bottom-to-top sibling sequence; parent links define actual compositing scope. */
data class LayerCompositingNode(val layer: InkLayer, val children: List<LayerCompositingNode> = emptyList())

object LayerCompositingTree {
    fun <T> project(layers: List<InkLayer>, paint: (InkLayer) -> T?, group: (InkLayer, List<T>) -> T): List<T> {
        fun projectNode(node: LayerCompositingNode): T? = if (node.layer.role == LayerRole.FOLDER)
            group(node.layer, node.children.mapNotNull(::projectNode)) else paint(node.layer)
        return roots(layers).mapNotNull(::projectNode)
    }

    /** Layer IDs in the order they are drawn, bottom to top, each folder's layers where the folder is. */
    fun drawOrder(layers: List<InkLayer>): List<String> {
        val order = mutableListOf<String>()
        fun walk(nodes: List<LayerCompositingNode>) { nodes.forEach { order += it.layer.id; walk(it.children) } }
        walk(roots(layers))
        return order
    }

    fun roots(layers: List<InkLayer>): List<LayerCompositingNode> {
        val children = layers.groupBy(InkLayer::parentId)
        fun nodes(parent: String?): List<LayerCompositingNode> = children[parent].orEmpty()
            .filter { it.role != LayerRole.BACKGROUND }
            .flatMap { layer -> if (layer.role != LayerRole.FOLDER) listOf(LayerCompositingNode(layer)) else folder(layer, nodes(layer.id)) }
        return nodes(null)
    }

    /**
     * A frame folder's children shown outside the frames leave the folder's mask: they composite
     * just above the folder (over the frame lines), and stay hidden while the folder is hidden.
     */
    private fun folder(layer: InkLayer, children: List<LayerCompositingNode>): List<LayerCompositingNode> {
        if (layer.frame == null) return listOf(LayerCompositingNode(layer, children))
        val (outside, inside) = children.partition { it.layer.outsideFrame && it.layer.frameBorderOf == null }
        val shown = if (layer.visible) outside else outside.map { it.copy(layer = it.layer.copy(visible = false)) }
        return listOf(LayerCompositingNode(layer, inside)) + shown
    }
}

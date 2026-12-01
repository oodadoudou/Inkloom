package app.inkloom.document

/**
 * CSP's Layer > Ruler/Frame > Combine frames on two or more frame border folders: merge the
 * frames into one frame in one folder ([BORDER]), keep the frames as they are in one folder
 * ([FOLDER_ONLY]), or leave the folders as they are inside one new common folder ([COMMON_FOLDER]).
 */
enum class FrameFolderCombine { BORDER, FOLDER_ONLY, COMMON_FOLDER }

internal object FrameFolderCombining {
    /**
     * [folderIds] of [page] combined [how]. The lowest folder keeps the frames and gathers the
     * other folders' layers (their border layers go); [gutter] closes the gaps when frames merge.
     */
    fun combine(assets: DocumentAssetService, page: InkPage, folderIds: Collection<String>, how: FrameFolderCombine, names: FrameNames,
                commonName: String, gutter: Float): PreparedPageGeometry {
        val folders = page.layers.filter { it.id in folderIds && it.frame != null }
        require(folders.size >= 2) { "Choose two or more frame border folders" }
        if (how == FrameFolderCombine.COMMON_FOLDER) return PreparedPageGeometry(PageGeometryEdit(page, commonFolder(page, folders, commonName))) {}
        val target = folders.first()
        val others = folders.drop(1)
        val frames = folders.flatMap { it.frame!!.frames }
        val merged = if (how == FrameFolderCombine.BORDER) listOf(FrameShapes.combine(frames, page.width, page.height, gutter)) else frames
        val gathered = gathered(page, target, others)
        val prepared = FrameBorderEdits.update(assets, gathered, target.id, target.frame!!.copy(frames = merged), names)
        return PreparedPageGeometry(PageGeometryEdit(page, prepared.edit.after), prepared::close)
    }

    /** [others]' layers moved into [target], below its border layer; [others] and their border layers removed. */
    private fun gathered(page: InkPage, target: InkLayer, others: List<InkLayer>): InkPage {
        val otherIds = others.mapTo(hashSetOf()) { it.id }
        val moving = page.layers.filter { layer -> others.any { inside(page.layers, layer, it.id) } && layer.frameBorderOf !in otherIds }
            .map { if (it.parentId in otherIds) it.copy(parentId = target.id) else it }
        val movingIds = moving.mapTo(hashSetOf()) { it.id }
        val kept = page.layers.filterNot { it.id in otherIds || it.id in movingIds || it.frameBorderOf in otherIds }
        val border = kept.indexOfFirst { it.frameBorderOf == target.id }
        val at = if (border >= 0) border else kept.indexOfLast { it.id == target.id || inside(kept, it, target.id) } + 1
        return page.copy(layers = kept.toMutableList().apply { addAll(at, moving) })
    }

    /** A new folder named [name] holding [folders] and their layers, where the lowest of them was. */
    private fun commonFolder(page: InkPage, folders: List<InkLayer>, name: String): InkPage {
        val blocks = page.layers.filter { layer -> folders.any { it.id == layer.id || inside(page.layers, layer, it.id) } }
        val blockIds = blocks.mapTo(hashSetOf()) { it.id }
        val folderIds = folders.mapTo(hashSetOf()) { it.id }
        val first = page.layers.indexOfFirst { it.id in blockIds }
        val names = page.layers.mapTo(hashSetOf()) { it.name }
        val common = InkLayer(name = generateSequence(1) { it + 1 }.map { "$name $it" }.first { it !in names }, role = LayerRole.FOLDER,
            parentId = folders.first().parentId)
        val rest = page.layers.filterNot { it.id in blockIds }
        val at = page.layers.take(first).count { it.id !in blockIds }
        val moved = listOf(common) + blocks.map { if (it.id in folderIds) it.copy(parentId = common.id) else it }
        return page.copy(layers = rest.toMutableList().apply { addAll(at, moved) })
    }

    private fun inside(layers: List<InkLayer>, layer: InkLayer, folderId: String): Boolean {
        var parent = layer.parentId
        while (parent != null) { if (parent == folderId) return true; parent = layers.firstOrNull { it.id == parent }?.parentId }
        return false
    }
}

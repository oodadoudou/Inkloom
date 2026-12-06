package app.inkloom.document

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * One light table layer (CSP's Animation cels palette): a layer or cel of the page, or an image file
 * kept by where it is ([fileUri]; it hides when the file is gone, as CSP's does). Moving, turning,
 * scaling and flipping it, its opacity and colour mode change only how it shows, never the source.
 * [x] and [y] move it in fractions of the page; [rotation] is in degrees about the page centre.
 */
@Serializable
data class LightTableLayer(
    val id: String = UUID.randomUUID().toString(),
    val layerId: String? = null,
    val fileUri: String? = null,
    val name: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val opacity: Float = LightTable.DEFAULT_OPACITY,
    val colorMode: AnimationColorMode = AnimationColorMode.COLOR,
    val colorArgb: Long = DEFAULT_LAYER_COLOR.darkArgb,
    /** CSP's sub colour: what the light parts become in Monochrome and Half color. */
    val subColorArgb: Long = 0xFFFFFFFFL,
    /** The Light table tool's Move center: where it turns and flips about (offsets like [x] and [y]); null is its own centre. */
    val pivotX: Float? = null,
    val pivotY: Float? = null,
) {
    /** Back where it was registered: no move, turn, scale or flip. */
    fun reset(): LightTableLayer = copy(x = 0f, y = 0f, rotation = 0f, scale = 1f, flipHorizontal = false, flipVertical = false, pivotX = null, pivotY = null)

    /** Turned by [degrees] about its pivot, on a page shown [width] × [height]. */
    fun turned(degrees: Float, width: Float, height: Float): LightTableLayer {
        val angle = ((rotation + degrees + 540f) % 360f) - 180f
        val px = pivotX ?: return copy(rotation = angle)
        val py = pivotY ?: return copy(rotation = angle)
        val a = Math.toRadians(degrees.toDouble()); val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
        val dx = (x - px) * width; val dy = (y - py) * height
        return copy(x = px + (dx * c - dy * s) / width, y = py + (dx * s + dy * c) / height, rotation = angle)
    }

    /** Flipped across its pivot, left to right ([horizontal]) or top to bottom. */
    fun flipped(horizontal: Boolean): LightTableLayer =
        if (horizontal) copy(flipHorizontal = !flipHorizontal, x = pivotX?.let { 2f * it - x } ?: x)
        else copy(flipVertical = !flipVertical, y = pivotY?.let { 2f * it - y } ?: y)
}

/**
 * CSP's light table for an animation folder: a cel-specific light table for each cel ([perCel]),
 * shown while that cel is the one being drawn, and a general light table shown under every cel.
 * [shown] is Enable light table. [layerIds] and [opacity] are the pins older files kept, which show
 * on the general light table.
 */
@Serializable
data class LightTable(
    val layerIds: List<String> = emptyList(),
    val opacity: Float = DEFAULT_OPACITY,
    val shown: Boolean = true,
    val general: List<LightTableLayer> = emptyList(),
    val perCel: Map<String, List<LightTableLayer>> = emptyMap(),
    val showCelSpecific: Boolean = true,
    val showGeneral: Boolean = true,
    /** CSP's Lock current animation cel as editing target: this cel's light table shows whichever cel is shown. */
    val lockedCel: String? = null,
) {
    /** The general light table, with older files' pins as its first layers. */
    val generalLayers: List<LightTableLayer>
        get() = layerIds.filter { id -> general.none { it.layerId == id } }
            .map { LightTableLayer(id = "pin-$it", layerId = it, opacity = opacity) } + general

    /** The table with older pins written out as general light table layers. */
    fun normalized(): LightTable = if (layerIds.isEmpty()) this else copy(layerIds = emptyList(), general = generalLayers)

    /** [layerId] pinned to the general light table, or unpinned when it is on it. */
    fun toggled(layerId: String): LightTable = normalized().let { table ->
        if (table.general.any { it.layerId == layerId }) table.copy(general = table.general.filterNot { it.layerId == layerId })
        else table.copy(general = table.general + LightTableLayer(layerId = layerId, opacity = opacity))
    }

    /** Every light table layer with its list: general first, then each cel's. */
    fun all(): List<LightTableLayer> = generalLayers + perCel.values.flatten()

    companion object {
        const val DEFAULT_OPACITY = .3f
        const val MIN_OPACITY = .05f
    }
}

/**
 * A light table layer to show, with the animation folder it belongs to and the layer it shows just
 * below in the stack: the cel being drawn, or the folder when no cel is shown.
 */
data class ShownLightTableLayer(val folderId: String, val layer: LightTableLayer, val anchorId: String = folderId)

object AnimationLightTable {
    /**
     * What every visible animation folder's light table shows under the cel being drawn: its
     * cel-specific light table, then its general one, each when shown. A layer that already shows on
     * the canvas, or is the cel being drawn, is left out; a layer in a hidden folder other than its
     * own animation folder stays hidden.
     */
    fun shown(layers: List<InkLayer>): List<ShownLightTableLayer> = buildList {
        layers.forEach { folder ->
            val animation = folder.animation ?: return@forEach
            val table = animation.lightTable
            if (!table.shown || !LayerHierarchy.effectiveVisible(layers, folder)) return@forEach
            val cels = animation.cels.mapTo(hashSetOf()) { it.layerId }
            val target = targetCel(animation)
            // At the cel being drawn's place in the stack, or the folder's when no cel shows.
            val anchor = animation.current ?: folder.id
            val listed = (if (table.showCelSpecific) target?.let { table.perCel[it] }.orEmpty() else emptyList()) +
                (if (table.showGeneral) table.generalLayers else emptyList())
            listed.forEach { entry ->
                val id = entry.layerId
                if (id == null) { if (entry.fileUri != null) add(ShownLightTableLayer(folder.id, entry, anchor)); return@forEach }
                if (id == animation.current) return@forEach
                val layer = layers.firstOrNull { it.id == id } ?: return@forEach
                if (!pinnable(layer) || LayerHierarchy.effectiveVisible(layers, layer)) return@forEach
                val parent = layer.parentId?.let { p -> layers.firstOrNull { it.id == p } }
                // A cel is hidden by the timeline, so its own visibility does not count; another layer must sit in a shown folder.
                if (id !in cels && parent != null && !LayerHierarchy.effectiveVisible(layers, parent)) return@forEach
                add(ShownLightTableLayer(folder.id, entry, anchor))
            }
        }
    }

    /** The cel whose light table shows: the locked cel, else the one being drawn. */
    fun targetCel(animation: AnimationFolder): String? = animation.lightTable.lockedCel ?: animation.current

    /** The layers on the light table of the cel being drawn and on the general one; they do not show as onion skin. */
    fun registeredLayers(animation: AnimationFolder): Set<String> {
        val table = animation.lightTable
        if (!table.shown) return emptySet()
        val listed = (if (table.showCelSpecific) targetCel(animation)?.let { table.perCel[it] }.orEmpty() else emptyList()) +
            (if (table.showGeneral) table.generalLayers else emptyList())
        return listed.mapNotNullTo(hashSetOf()) { it.layerId }
    }

    /** [layerId] pinned to or unpinned from the general light table of [folderId]. */
    fun toggle(page: InkPage, folderId: String, layerId: String): InkPage =
        AnimationEdits.update(page, folderId) { it.copy(lightTable = it.lightTable.toggled(layerId)) }

    /**
     * CSP's Register selected layer: [layerIds] go on the cel-specific light table of [celId], or the
     * general one without a cel. The cel itself and layers already there are skipped.
     */
    fun register(page: InkPage, folderId: String, celId: String?, layerIds: List<String>, look: LightTableLayer = LightTableLayer()): InkPage = edit(page, folderId, celId) { list ->
        list + layerIds.filter { id -> id != celId && list.none { it.layerId == id } && page.layers.any { it.id == id && pinnable(it) } }
            .map { id -> look.copy(id = java.util.UUID.randomUUID().toString(), layerId = id, name = page.layers.first { it.id == id }.name) }
    }

    /** CSP's Select and register file: the image at [uri] on the cel-specific light table of [celId], or the general one. */
    fun registerFile(page: InkPage, folderId: String, celId: String?, uri: String, name: String, look: LightTableLayer = LightTableLayer()): InkPage =
        edit(page, folderId, celId) { it + look.copy(id = java.util.UUID.randomUUID().toString(), fileUri = uri, name = name) }

    /**
     * CSP's Register onion skin images: the cels onion skin shows now go on the cel's own light table,
     * keeping their onion skin colour but not its opacity. Onion skin then stops showing them.
     */
    fun registerOnionSkin(page: InkPage, folderId: String): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId } ?: return page
        val animation = folder.animation ?: return page
        val skin = animation.onionSkin ?: return page
        val cel = targetCel(animation) ?: return page
        val onion = AnimationOnionSkin.cels(page.layers, page.transport.frame).filterKeys { id ->
            page.layers.firstOrNull { it.id == id }?.parentId == folderId
        }
        if (onion.isEmpty()) return page
        val index = AnimationOnionSkin.currentEntry(animation, page.transport.frame)
        return edit(page, folderId, cel) { list ->
            list + onion.keys.filter { id -> list.none { it.layerId == id } }.map { id ->
                val before = animation.cels.indexOfFirst { it.layerId == id } < index
                LightTableLayer(layerId = id, name = page.layers.first { it.id == id }.name, colorMode = skin.colorMode,
                    colorArgb = if (before) skin.previousArgb else skin.nextArgb)
            }
        }
    }

    /** CSP's Lock current animation cel as editing target, on or off. */
    fun toggleLock(page: InkPage, folderId: String): InkPage = update(page, folderId) { table ->
        val current = page.layers.firstOrNull { it.id == folderId }?.animation?.current
        table.copy(lockedCel = if (table.lockedCel != null) null else current)
    }

    /** CSP's Deregister selected image from light table; the layer or file it shows stays. */
    fun deregister(page: InkPage, folderId: String, entryId: String): InkPage = update(page, folderId) { table ->
        table.copy(general = table.general.filterNot { it.id == entryId },
            perCel = table.perCel.mapValues { (_, list) -> list.filterNot { it.id == entryId } }.filterValues { it.isNotEmpty() })
    }

    /** CSP's Deregister all images from light table: the cel's own light table and the general one. */
    fun deregisterAll(page: InkPage, folderId: String, celId: String?): InkPage = update(page, folderId) { table ->
        table.copy(general = emptyList(), perCel = if (celId == null) table.perCel else table.perCel - celId)
    }

    /** One light table layer changed: moved, turned, flipped, reset, its opacity or colour mode. */
    fun change(page: InkPage, folderId: String, entryId: String, change: (LightTableLayer) -> LightTableLayer): InkPage = update(page, folderId) { table ->
        fun List<LightTableLayer>.changed() = map { if (it.id == entryId) change(it) else it }
        table.copy(general = table.general.changed(), perCel = table.perCel.mapValues { (_, list) -> list.changed() })
    }

    /** CSP's opacity for All light table layers at once. */
    fun setAllOpacity(page: InkPage, folderId: String, opacity: Float): InkPage = update(page, folderId) { table ->
        val value = opacity.coerceIn(LightTable.MIN_OPACITY, 1f)
        table.copy(opacity = value, general = table.general.map { it.copy(opacity = value) },
            perCel = table.perCel.mapValues { (_, list) -> list.map { it.copy(opacity = value) } })
    }

    /** The layers that can be pinned: drawings on the page, not folders, the background or adjustments. */
    fun candidates(page: InkPage): List<InkLayer> =
        page.layers.filter(::pinnable)

    private fun update(page: InkPage, folderId: String, change: (LightTable) -> LightTable): InkPage =
        AnimationEdits.update(page, folderId) { it.copy(lightTable = change(it.lightTable.normalized())) }

    private fun edit(page: InkPage, folderId: String, celId: String?, change: (List<LightTableLayer>) -> List<LightTableLayer>): InkPage =
        update(page, folderId) { table ->
            if (celId == null) table.copy(general = change(table.general))
            else table.copy(perCel = table.perCel + (celId to change(table.perCel[celId].orEmpty())))
        }

    private fun pinnable(layer: InkLayer) = layer.role !in setOf(LayerRole.FOLDER, LayerRole.BACKGROUND, LayerRole.ADJUSTMENT)
}

package app.inkloom.document

import java.util.UUID

/** What Edit > Copy or Cut took besides pixels: page objects (text, balloons, shapes…) or vector lines. */
sealed interface ObjectClipboardContent {
    data class Elements(val elements: List<PageElement>) : ObjectClipboardContent
    data class VectorLines(val lines: List<VectorStroke>) : ObjectClipboardContent
}

/** Copying and pasting page objects and vector lines; positions are page fractions. */
object ObjectClipboard {
    /** How far a paste lands from what was copied, as the pixel paste does. */
    const val PASTE_OFFSET = .03f

    /**
     * What copying the object [id] of [page] takes: the object, and with a balloon the text inside
     * it (or with a text its balloon), so they paste together. Null when [id] is not on the page.
     */
    fun copied(page: InkPage, id: String): ObjectClipboardContent.Elements? {
        val element = page.elements.firstOrNull { it.id == id } ?: return null
        val partners = page.elements.filter { other ->
            (element is PageElement.Balloon && other.id == element.textId) ||
                (other is PageElement.Balloon && other.textId == element.id)
        }
        return ObjectClipboardContent.Elements(page.elements.filter { it === element || it in partners })
    }

    /**
     * [elements] as new objects for [page]: new ids, balloons still holding their texts, moved by
     * [dx], [dy]; each on its own layer when [page] has it unlocked, else on [activeLayerId].
     */
    fun pasted(elements: List<PageElement>, page: InkPage, activeLayerId: String, dx: Float = PASTE_OFFSET, dy: Float = PASTE_OFFSET): List<PageElement> {
        val usable = page.layers.filter { !it.locked }.mapTo(hashSetOf()) { it.id }
        val copies = elements.map { element ->
            val layer = element.layerId.takeIf { it in usable } ?: activeLayerId
            element.copied(UUID.randomUUID().toString(), layer, dx, dy)
        }
        return BalloonLinks.relinked(elements, copies)
    }

    private fun PageElement.copied(id: String, layer: String, dx: Float, dy: Float): PageElement {
        val nx = x + dx
        val ny = y + dy
        return when (this) {
            is PageElement.Text -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Sticky -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Shape -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Image -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Fill -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Link -> copy(id = id, layerId = layer, x = nx, y = ny)
            is PageElement.Balloon -> copy(id = id, layerId = layer, x = nx, y = ny)
        }
    }
}

object VectorLineClipboard {
    /** [content] with [lines] on top under new ids, moved by [dx], [dy] page fractions, and the new ids. */
    fun pasted(content: VectorLayerContent, lines: List<VectorStroke>, dx: Float, dy: Float): Pair<VectorLayerContent, Set<String>> {
        val moved = lines.map { line ->
            line.copy(id = UUID.randomUUID().toString(), points = line.points.mapIndexed { index, value ->
                when (index % 3) { 0 -> value + dx; 1 -> value + dy; else -> value }
            })
        }
        return content.copy(strokes = content.strokes + moved) to moved.mapTo(linkedSetOf()) { it.id }
    }
}

package app.inkloom.document

import app.inkloom.document.MaterialStore.Companion.withId
import java.util.UUID

/** A point on the visible page, in fractions of its width and height (0..1 inside the page). */
data class PagePoint(val x: Float, val y: Float) {
    val onPage: Boolean get() = x in 0f..1f && y in 0f..1f
    companion object { val CENTER = PagePoint(.5f, .5f) }
}

/**
 * Placing materials on a page: pictures and objects land centred on a point (where they were
 * dropped, or the middle of the page) on a new layer named after the material. Every result is a
 * new page, applied as one undo step.
 */
object MaterialPlacement {
    /** Objects a balloon or text material can hold. */
    private fun keeps(element: PageElement) = element is PageElement.Balloon || element is PageElement.Text ||
        element is PageElement.Shape || element is PageElement.Sticky || element is PageElement.Image

    /** The balloons, text and other objects on [layerId] as a material: a balloon material when there is a balloon. */
    fun registerObjects(page: InkPage, layerId: String, name: String): Material {
        val elements = page.elements.filter { it.layerId == layerId && keeps(it) }
        require(elements.any { it is PageElement.Balloon || it is PageElement.Text }) { "This layer has no balloons or text" }
        val kind = if (elements.any { it is PageElement.Balloon }) MaterialKind.BALLOON else MaterialKind.TEXT
        return Material(name = name, kind = kind, elements = elements, elementsPageWidth = page.width, elementsPageHeight = page.height)
    }

    /** An image or brush-tip material on a new layer, at most half the page wide, centred on [at]. */
    fun image(page: InkPage, material: Material, at: PagePoint = PagePoint.CENTER): InkPage {
        val path = requireNotNull(material.imageAssetPath) { "This material has no picture" }
        val visibleWidth = PageCropTransform.visibleWidth(page)
        val visibleHeight = PageCropTransform.visibleHeight(page)
        val width = minOf(material.imageWidth.toFloat().coerceAtLeast(1f), visibleWidth * .5f).coerceAtLeast(16f)
        val height = width * material.imageHeight.coerceAtLeast(1) / material.imageWidth.coerceAtLeast(1)
        val layer = InkLayer(name = material.name)
        val image = PageElement.Image(x = at.x - width / 2f / visibleWidth, y = at.y - height / 2f / visibleHeight,
            width = width, height = height, assetPath = path, layerId = layer.id)
        return page.copy(layers = page.layers + layer, elements = page.elements + PageCropTransform.unproject(image, page.crop))
    }

    /** A balloon or text material's objects on a new layer, scaled to the page and centred on [at]; balloons keep their text. */
    fun objects(page: InkPage, material: Material, at: PagePoint = PagePoint.CENTER, nextId: () -> String = { UUID.randomUUID().toString() }): InkPage {
        require(material.elements.isNotEmpty()) { "This material has no objects" }
        val sourceWidth = material.elementsPageWidth.takeIf { it > 0f } ?: page.width
        val sourceHeight = material.elementsPageHeight.takeIf { it > 0f } ?: page.height
        val visibleWidth = PageCropTransform.visibleWidth(page)
        val visibleHeight = PageCropTransform.visibleHeight(page)
        val scale = (visibleWidth / sourceWidth).takeIf { it.isFinite() && it > 0f } ?: 1f
        val left = material.elements.minOf { it.x * sourceWidth }
        val top = material.elements.minOf { it.y * sourceHeight }
        val right = material.elements.maxOf { it.x * sourceWidth + it.width }
        val bottom = material.elements.maxOf { it.y * sourceHeight + it.height }
        val centerX = (left + right) / 2f; val centerY = (top + bottom) / 2f
        val layer = InkLayer(id = nextId(), name = material.name)
        val copies = material.elements.map { element ->
            val x = (at.x * visibleWidth + (element.x * sourceWidth - centerX) * scale) / visibleWidth
            val y = (at.y * visibleHeight + (element.y * sourceHeight - centerY) * scale) / visibleHeight
            PageCropTransform.unproject(placed(scaled(element, scale).withId(nextId()), layer.id, x, y), page.crop)
        }
        return page.copy(layers = page.layers + layer, elements = page.elements + BalloonLinks.relinked(material.elements, copies))
    }

    private fun placed(element: PageElement, layerId: String, x: Float, y: Float): PageElement = when (element) {
        is PageElement.Text -> element.copy(x = x, y = y, layerId = layerId); is PageElement.Sticky -> element.copy(x = x, y = y, layerId = layerId)
        is PageElement.Shape -> element.copy(x = x, y = y, layerId = layerId); is PageElement.Image -> element.copy(x = x, y = y, layerId = layerId)
        is PageElement.Fill -> element.copy(x = x, y = y, layerId = layerId); is PageElement.Link -> element.copy(x = x, y = y, layerId = layerId)
        is PageElement.Balloon -> element.copy(x = x, y = y, layerId = layerId)
    }

    /** Sizes and line widths scaled by [scale]; positions are set afterwards. */
    private fun scaled(element: PageElement, scale: Float): PageElement {
        if (scale == 1f) return element
        val w = element.width * scale; val h = element.height * scale
        return when (element) {
            is PageElement.Text -> element.copy(width = w, height = h, textSize = (element.textSize * scale).coerceIn(4f, 2000f), edgeWidth = element.edgeWidth * scale)
            is PageElement.Balloon -> element.copy(width = w, height = h, lineWidth = element.lineWidth * scale)
            is PageElement.Shape -> element.copy(width = w, height = h, strokeWidth = element.strokeWidth * scale)
            is PageElement.Sticky -> element.copy(width = w, height = h)
            is PageElement.Image -> element.copy(width = w, height = h)
            is PageElement.Fill -> element.copy(width = w, height = h)
            is PageElement.Link -> element.copy(width = w, height = h)
        }
    }
}

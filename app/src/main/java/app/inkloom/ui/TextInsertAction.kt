package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageElement
import app.inkloom.document.TextInsertion
import app.inkloom.settings.TextDragOperation
import app.inkloom.settings.TextToolSettings
import kotlin.math.abs

/** Where the Text tool put a new text: a point, or with [width] and [height] (0..1 of the page) a text box dragged out. */
internal data class TextPlacement(val x: Float, val y: Float, val width: Float = 0f, val height: Float = 0f) {
    val box: Boolean get() = width > 0f && height > 0f
}

/** What a Text tool tap or drag does, as CSP's Drag setting says. */
internal sealed interface TextToolGesture {
    data class Place(val at: TextPlacement) : TextToolGesture
    data class Select(val id: String, val ids: Set<String> = setOf(id)) : TextToolGesture
    data object Ignore : TextToolGesture
}

/** The smallest drag (0..1 of the page) that makes a text box rather than a tap. */
private const val MIN_BOX = .01f

/** A tap from ([x0], [y0]) to the same point places text; a drag does what [settings]' Drag says on [page]. */
internal fun textToolGesture(settings: TextToolSettings, page: InkPage, x0: Float, y0: Float, x1: Float, y1: Float): TextToolGesture {
    val left = minOf(x0, x1); val top = minOf(y0, y1)
    val width = abs(x1 - x0); val height = abs(y1 - y0)
    if (width < MIN_BOX && height < MIN_BOX) return TextToolGesture.Place(TextPlacement(x1, y1))
    return when (settings.more.dragOperation) {
        TextDragOperation.CREATE_BOX -> TextToolGesture.Place(TextPlacement(left, top, width.coerceAtLeast(MIN_BOX), height.coerceAtLeast(MIN_BOX)))
        TextDragOperation.NONE -> TextToolGesture.Ignore
        TextDragOperation.SELECT_TEXT -> {
            val projected = PageCropTransform.project(page)
            val pageWidth = PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
            val pageHeight = PageCropTransform.visibleHeight(page).coerceAtLeast(1f)
            // Only texts on shown, unlocked layers can be picked, as the Object tool's area drag takes them.
            val open = page.layers.filter { app.inkloom.document.LayerHierarchy.effectiveVisible(page.layers, it) && !app.inkloom.document.LayerHierarchy.effectiveLocked(page.layers, it) }
                .mapTo(hashSetOf()) { it.id }
            projected.elements.filterIsInstance<PageElement.Text>().filter { it.layerId in open }.filter { text ->
                text.x < left + width && left < text.x + text.width / pageWidth && text.y < top + height && top < text.y + text.height / pageHeight
            }.takeIf { it.isNotEmpty() }?.let { hit -> TextToolGesture.Select(hit.last().id, hit.mapTo(linkedSetOf()) { it.id }) } ?: TextToolGesture.Ignore
        }
    }
}

/**
 * The text object the insert dialog saves for [typed] on [page]: a new text at [tap] in the Text
 * tool's settings (in the dragged box, wrapping, when there is one), or the selected text gaining
 * a line, as the tool's How to add says.
 */
internal fun insertedText(settings: TextToolSettings, page: InkPage, selectedId: String?, typed: String,
                          tap: TextPlacement?, colorArgb: Long, subArgb: Long = colorArgb,
                          expression: app.inkloom.document.LayerExpressionMode? = null,
                          layerId: String = app.inkloom.document.LayerIds.INK): PageElement {
    val projected = PageCropTransform.project(page)
    val selected = projected.elements.firstOrNull { it.id == selectedId } as? PageElement.Text
    val pageWidth = PageCropTransform.visibleWidth(page)
    val pageHeight = PageCropTransform.visibleHeight(page)
    val start = PageElement.Text(x = tap?.x ?: .18f, y = tap?.y ?: .2f, text = typed, layerId = layerId).let { text ->
        if (tap?.box == true) text.copy(width = tap.width * pageWidth, height = tap.height * pageHeight, wrap = true) else text
    }
    val fresh = settings.applied(start, colorArgb, subArgb, expression)
    val joined = TextInsertion.place(settings.howToAdd, selected, typed, fresh, tap?.x, tap?.y, pageWidth, pageHeight)
    val placed = settings.more.activeMixingFont?.let { mixing ->
        app.inkloom.document.MixingFonts.applied(joined, if (joined.id == fresh.id) 0 else joined.text.length - typed.length, mixing)
    } ?: joined
    return PageCropTransform.unproject(placed, page.crop)
}

/**
 * The balloon of [shape] the insert dialog saves for [typed] on [page]: at [tap] (or the default spot), on [layerId],
 * its text in the Text tool's settings; stored in whole-page fractions.
 */
internal fun insertedBalloon(settings: TextToolSettings, page: InkPage, shape: app.inkloom.document.BalloonShape, typed: String,
                             tap: TextPlacement?, colorArgb: Long, subArgb: Long, expression: app.inkloom.document.LayerExpressionMode?,
                             layerId: String): List<PageElement> =
    app.inkloom.document.BalloonLinks.create(shape, typed, tap?.x ?: .18f, tap?.y ?: .2f, PageCropTransform.visibleWidth(page),
        PageCropTransform.visibleHeight(page), layerId) { settings.applied(it, colorArgb, subArgb, expression) }
        .map { PageCropTransform.unproject(it, page.crop) }

/** What to store for the Text tool's [element]: typed at a point inside a balloon, it goes into the balloon. */
internal fun typedTextElements(page: InkPage, element: PageElement, tap: TextPlacement?): List<PageElement> =
    if (tap == null || tap.box || element !is PageElement.Text) listOf(element) else app.inkloom.document.BalloonLinks.typedInto(page, element)

package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageElement
import app.inkloom.document.TextInsertion
import app.inkloom.settings.TextToolSettings

/**
 * The text object the insert dialog saves for [typed] on [page]: a new text at [tap] in the Text
 * tool's settings, or the selected text gaining a line, as the tool's How to add says.
 */
internal fun insertedText(settings: TextToolSettings, page: InkPage, selectedId: String?, typed: String,
                          tap: Pair<Float, Float>?, colorArgb: Long): PageElement {
    val projected = PageCropTransform.project(page)
    val selected = projected.elements.firstOrNull { it.id == selectedId } as? PageElement.Text
    val fresh = settings.applied(PageElement.Text(x = tap?.first ?: .18f, y = tap?.second ?: .2f, text = typed), colorArgb)
    val placed = TextInsertion.place(settings.howToAdd, selected, typed, fresh, tap?.first, tap?.second,
        PageCropTransform.visibleWidth(page), PageCropTransform.visibleHeight(page))
    return PageCropTransform.unproject(placed, page.crop)
}

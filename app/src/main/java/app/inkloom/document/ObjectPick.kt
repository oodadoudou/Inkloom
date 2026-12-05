package app.inkloom.document

import app.inkloom.settings.ObjectSelectionMode

/**
 * CSP's Object tool picking page objects (texts, balloons, images) by Selection mode. A press on an
 * object that is not selected applies the mode at once, so a drag moves what it leaves selected; a
 * press on a selected object keeps the selection for a group move, and only its tap (a contact that
 * did not move) applies the mode to it.
 */
object ObjectPick {
    fun pressed(selected: Set<String>, id: String, mode: ObjectSelectionMode): Set<String> =
        if (id in selected) selected else mode.applied(selected, setOf(id))

    /** After a tap on [id] whose press left [selected] as it was. */
    fun tapped(selected: Set<String>, id: String, mode: ObjectSelectionMode): Set<String> = when (mode) {
        ObjectSelectionMode.NEW -> setOf(id)
        ObjectSelectionMode.ADD -> selected
        ObjectSelectionMode.REMOVE, ObjectSelectionMode.TOGGLE -> selected - id
    }

    /** Ids of [elements] whose bounds touch the page-fraction rectangle [left], [top], [right], [bottom], in page order. */
    fun inRectangle(elements: List<PageElement>, pageWidth: Float, pageHeight: Float, left: Float, top: Float, right: Float, bottom: Float): Set<String> {
        val l = minOf(left, right); val r = maxOf(left, right); val t = minOf(top, bottom); val b = maxOf(top, bottom)
        return elements.filterTo(linkedSetOf()) { element ->
            val corners = element.displayBounds(pageWidth, pageHeight)
            val x0 = corners.minOf { it.x } / pageWidth; val x1 = corners.maxOf { it.x } / pageWidth
            val y0 = corners.minOf { it.y } / pageHeight; val y1 = corners.maxOf { it.y } / pageHeight
            x0 <= r && x1 >= l && y0 <= b && y1 >= t
        }.mapTo(linkedSetOf()) { it.id }
    }
}

package app.inkloom.document

import app.inkloom.settings.TextAddMode

/** CSP's "How to add": typed text becomes a new text object or joins the selected one. */
object TextInsertion {
    /**
     * The text object to save for [typed]: [fresh] (a new text at the tap), or [selected] with
     * [typed] as a new last line when [mode] adds to it; AUTO adds only for a tap ([tapX], [tapY],
     * page fractions) inside the selected frame. Sizes are page units on a [pageWidth] × [pageHeight] page.
     */
    fun place(mode: TextAddMode, selected: PageElement.Text?, typed: String, fresh: PageElement.Text,
              tapX: Float?, tapY: Float?, pageWidth: Float, pageHeight: Float): PageElement.Text {
        val target = selected ?: return fresh
        val join = when (mode) {
            TextAddMode.NEW -> false
            TextAddMode.SELECTED -> true
            TextAddMode.AUTO -> tapX != null && tapY != null && inside(target, tapX, tapY, pageWidth, pageHeight)
        }
        return if (join) target.copy(text = if (target.text.isEmpty()) typed else target.text + "\n" + typed) else fresh
    }

    private fun inside(text: PageElement.Text, x: Float, y: Float, pageWidth: Float, pageHeight: Float): Boolean =
        x in text.x..(text.x + text.width / pageWidth.coerceAtLeast(1f)) && y in text.y..(text.y + text.height / pageHeight.coerceAtLeast(1f))
}

package app.inkloom.ui

import androidx.compose.ui.text.TextRange
import app.inkloom.document.PageElement
import app.inkloom.document.TextStyleSpans

/**
 * CSP's Manual kerning: the space after the selected characters, or at the caret (after the character
 * before it), in em of their size. Alt+Left / Alt+Right on a hardware keyboard narrows or widens it.
 */
internal object TextManualKerning {
    val RANGE = -.5f..1f

    /** The kern one Alt+arrow press adds (unmeasured in CSP). */
    const val KEY_STEP = .01f

    /** The characters whose following space [selection] kerns, as start until end, or null. */
    fun span(text: PageElement.Text, selection: TextRange): Pair<Int, Int>? {
        val from = if (selection.collapsed) selection.start - 1 else minOf(selection.start, selection.end)
        val to = if (selection.collapsed) selection.start else maxOf(selection.start, selection.end)
        return if (from < 0 || to > text.text.length || from >= to) null else from to to
    }

    fun kernAt(text: PageElement.Text, selection: TextRange): Float? = span(text, selection)?.let { (from, _) ->
        TextStyleSpans.valid(text.text, text.styles).lastOrNull { from in it.start until it.end }?.kern ?: 0f
    }

    fun withKern(text: PageElement.Text, selection: TextRange, kern: Float): PageElement.Text? = span(text, selection)?.let { (from, to) ->
        val k = kern.coerceIn(RANGE.start, RANGE.endInclusive)
        text.copy(styles = TextStyleSpans.apply(text.text, text.styles, from, to) { it.copy(kern = k.takeIf { v -> v != 0f }) })
    }

    /** [text] with the kern at [selection] moved by [steps] key presses, or null where nothing kerns. */
    fun nudged(text: PageElement.Text, selection: TextRange, steps: Int): PageElement.Text? {
        if (text.look.kerning) return null
        val kern = kernAt(text, selection) ?: return null
        return withKern(text, selection, Math.round((kern + steps * KEY_STEP) * 100f) / 100f)
    }
}

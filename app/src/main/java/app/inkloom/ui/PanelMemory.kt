package app.inkloom.ui

import android.content.Context
import app.inkloom.settings.SelectionMode

/** Expand / Shrink selected area and Select color gamut as last used. */
internal data class SelectionDialogMemory(
    val modifyWidth: Float = 5f,
    val modifyRounded: Boolean = true,
    val gamutMargin: Float = .1f,
    val gamutMode: SelectionMode = SelectionMode.REPLACE,
    val gamutReferMultiple: Boolean = false,
    /** Shrink: the canvas edge counts as the selection's edge. */
    val modifyFromPageEdge: Boolean = false,
    val modifyPreview: Boolean = true,
)

/** What palettes and dialogs last used, kept across a restart. */
internal class PanelMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("inkloom-panel-memory", Context.MODE_PRIVATE)

    /** The Intermediate color palette's four corners; null until one is set. */
    var intermediateCorners: List<Int>?
        get() = prefs.getString(CORNERS, null)?.split(',')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 4 }
        set(value) { prefs.edit().apply { if (value == null) remove(CORNERS) else putString(CORNERS, value.joinToString(",")) }.apply() }

    /** The intermediate colour bar's two end colours; null until one is set. */
    var intermediateEnds: List<Int>?
        get() = prefs.getString(ENDS, null)?.split(',')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 2 }
        set(value) { prefs.edit().apply { if (value == null) remove(ENDS) else putString(ENDS, value.joinToString(",")) }.apply() }

    var selectionDialogs: SelectionDialogMemory
        get() {
            val defaults = SelectionDialogMemory()
            return SelectionDialogMemory(
                prefs.getFloat(WIDTH, defaults.modifyWidth).takeIf { it.isFinite() && it > 0f } ?: defaults.modifyWidth,
                prefs.getBoolean(ROUNDED, defaults.modifyRounded),
                prefs.getFloat(MARGIN, defaults.gamutMargin).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: defaults.gamutMargin,
                SelectionMode.entries.firstOrNull { it.name == prefs.getString(MODE, null) } ?: defaults.gamutMode,
                prefs.getBoolean(REFER, defaults.gamutReferMultiple),
                prefs.getBoolean(PAGE_EDGE, defaults.modifyFromPageEdge),
                prefs.getBoolean(PREVIEW, defaults.modifyPreview),
            )
        }
        set(value) {
            prefs.edit().putFloat(WIDTH, value.modifyWidth).putBoolean(ROUNDED, value.modifyRounded).putFloat(MARGIN, value.gamutMargin)
                .putString(MODE, value.gamutMode.name).putBoolean(REFER, value.gamutReferMultiple)
                .putBoolean(PAGE_EDGE, value.modifyFromPageEdge).putBoolean(PREVIEW, value.modifyPreview).apply()
        }

    private companion object {
        const val CORNERS = "intermediateCorners"
        const val ENDS = "intermediateEnds"
        const val WIDTH = "selectionModifyWidth"
        const val PAGE_EDGE = "selectionModifyPageEdge"
        const val PREVIEW = "selectionModifyPreview"
        const val ROUNDED = "selectionModifyRounded"
        const val MARGIN = "colorGamutMargin"
        const val MODE = "colorGamutMode"
        const val REFER = "colorGamutReferMultiple"
    }
}

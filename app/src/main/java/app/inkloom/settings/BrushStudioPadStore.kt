package app.inkloom.settings

import android.content.Context

/**
 * Whether the Studio shows its drawing pad. While the Studio is a palette the canvas is the pad, so
 * it starts hidden on a tablet and shown on a phone, where the panel covers most of the page.
 */
interface BrushStudioPadStore {
    fun shown(): Boolean
    fun setShown(shown: Boolean)

    companion object {
        const val FILE = "inkloom_brush_studio_pad"
        private const val KEY = "shown"
        /** Android's tablet threshold, by the screen's smallest width. */
        const val TABLET_SMALLEST_WIDTH_DP = 600

        fun defaultShown(smallestWidthDp: Int): Boolean = smallestWidthDp < TABLET_SMALLEST_WIDTH_DP

        fun of(context: Context): BrushStudioPadStore {
            val preferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val fallback = defaultShown(context.resources.configuration.smallestScreenWidthDp)
            return object : BrushStudioPadStore {
                override fun shown(): Boolean = preferences.getBoolean(KEY, fallback)
                override fun setShown(shown: Boolean) { preferences.edit().putBoolean(KEY, shown).apply() }
            }
        }
    }
}

package app.inkloom.settings

import android.content.Context
import app.inkloom.brushpresetv5.BrushOptionGroup

/** The Studio category each brush was last left on, so it reopens there. */
interface BrushStudioCategoryStore {
    fun load(brushId: String): BrushOptionGroup?
    fun save(brushId: String, group: BrushOptionGroup)

    companion object {
        /** Null for anything that isn't a category name, so a stale record opens on Properties. */
        fun decode(stored: String?): BrushOptionGroup? = BrushOptionGroup.entries.firstOrNull { it.name == stored }

        fun of(context: Context): BrushStudioCategoryStore {
            val preferences = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            return object : BrushStudioCategoryStore {
                override fun load(brushId: String): BrushOptionGroup? =
                    if (brushId.isBlank()) null else decode(preferences.getString(brushId, null))

                override fun save(brushId: String, group: BrushOptionGroup) {
                    if (brushId.isBlank() || preferences.getString(brushId, null) == group.name) return
                    preferences.edit().putString(brushId, group.name).apply()
                }
            }
        }

        const val FILE = "inkloom_brush_studio_categories"
    }
}

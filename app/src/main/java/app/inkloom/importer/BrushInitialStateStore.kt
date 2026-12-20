package app.inkloom.importer

import android.content.Context
import app.inkloom.model.ImportedBrush

/** Each user brush's initial state: what Reset returns it to. A factory brush is its own. */
interface BrushInitialStates {
    fun initial(brushId: String): ImportedBrush?
    fun save(brush: ImportedBrush)
    fun forget(brushId: String)
}

/** Full snapshots kept apart from the library, as version history is, so the library stays small. */
class BrushInitialStateStore(context: Context) : BrushInitialStates {
    private val store = BrushMetadataStore(context, PREFERENCES, KEY)

    @Synchronized
    override fun initial(brushId: String): ImportedBrush? = store.load().firstOrNull { it.id == brushId }

    @Synchronized
    override fun save(brush: ImportedBrush) {
        store.save(store.load().filterNot { it.id == brush.id } + brush)
    }

    @Synchronized
    override fun forget(brushId: String) = forget(setOf(brushId))

    @Synchronized
    fun forget(brushIds: Set<String>) {
        val all = store.load()
        if (all.any { it.id in brushIds }) store.save(all.filterNot { it.id in brushIds })
    }

    private companion object {
        const val PREFERENCES = "inkloom_brush_initial_states"
        const val KEY = "snapshots"
    }
}

package app.inkloom.importer

import android.content.Context
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * A locked brush's state at lock time, as Clip Studio Paint's sub tool lock keeps it: [snapshot] is
 * the brush's record then (null when it was the factory brush itself), with its size and opacity.
 */
data class BrushLock(val snapshot: ImportedBrush?, val size: Float, val opacity: Float)

/** Locks keyed by the brush the user sees: a factory brush and its in-place record are one. */
interface BrushLocks {
    fun isLocked(visibleId: String): Boolean
    fun lock(visibleId: String): BrushLock?
    fun save(visibleId: String, lock: BrushLock)
    fun forget(visibleId: String)
}

/** Lock ids and values in preferences; user-brush snapshots kept apart, as initial states are. */
class BrushLockStore(context: Context) : BrushLocks {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val snapshots = BrushMetadataStore(context, SNAPSHOT_PREFERENCES, SNAPSHOT_KEY)

    private fun ids(): Set<String> = preferences.getStringSet(IDS, emptySet()).orEmpty()

    override fun isLocked(visibleId: String): Boolean = visibleId in ids()

    @Synchronized
    override fun lock(visibleId: String): BrushLock? {
        if (!isLocked(visibleId)) return null
        val snapshotId = preferences.getString(SNAPSHOT_ID + visibleId, null)
        val snapshot = snapshotId?.let { id -> snapshots.load().firstOrNull { it.id == id } }
        if (snapshotId != null && snapshot == null) return null
        return BrushLock(snapshot, preferences.getFloat(SIZE + visibleId, 0f), preferences.getFloat(OPACITY + visibleId, 1f))
    }

    @Synchronized
    override fun save(visibleId: String, lock: BrushLock) {
        val snapshot = lock.snapshot?.takeIf { it.format != BrushFormat.SYSTEM }
        snapshots.save(snapshots.load().filterNot { it.id == snapshot?.id || it.id == preferences.getString(SNAPSHOT_ID + visibleId, null) } +
            listOfNotNull(snapshot))
        preferences.edit()
            .putStringSet(IDS, ids() + visibleId)
            .putString(SNAPSHOT_ID + visibleId, snapshot?.id)
            .putFloat(SIZE + visibleId, lock.size)
            .putFloat(OPACITY + visibleId, lock.opacity)
            .apply()
    }

    @Synchronized
    override fun forget(visibleId: String) {
        if (!isLocked(visibleId)) return
        preferences.getString(SNAPSHOT_ID + visibleId, null)?.let { id ->
            snapshots.save(snapshots.load().filterNot { it.id == id })
        }
        preferences.edit()
            .putStringSet(IDS, ids() - visibleId)
            .remove(SNAPSHOT_ID + visibleId).remove(SIZE + visibleId).remove(OPACITY + visibleId)
            .apply()
    }

    private companion object {
        const val PREFERENCES = "inkloom_brush_locks"
        const val SNAPSHOT_PREFERENCES = "inkloom_brush_lock_snapshots"
        const val SNAPSHOT_KEY = "snapshots"
        const val IDS = "locked"
        const val SNAPSHOT_ID = "snapshot:"
        const val SIZE = "size:"
        const val OPACITY = "opacity:"
    }
}

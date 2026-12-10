package app.inkloom.engine.v5.raster

/** A saved point in a paint session: the delta checkpoint [id] plus the session's own [state]. */
class PaintCheckpoint(val id: Long, val state: Any)

/**
 * A paint session that can return to an earlier point of the same stroke, so the stroke's tail can
 * be repainted at pen-up inside the gesture-local delta. Checkpoints form a chain: [restore] keeps
 * the given checkpoint open and drops the later ones; [releaseOldestCheckpoint] forgets the first.
 */
interface CheckpointablePaintOpSession : PublishablePaintOpSession {
    /** False when this configuration keeps state that a checkpoint cannot capture. */
    val supportsCheckpoints: Boolean
    /** Bytes an open checkpoint can come to hold: a copy of each tile the stroke touches. */
    val checkpointedBytes: Long get() = 0L
    fun checkpoint(): PaintCheckpoint
    fun restore(checkpoint: PaintCheckpoint)
    fun releaseOldestCheckpoint()
}

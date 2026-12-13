package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.PixelTileKey
import java.util.concurrent.CancellationException

/**
 * How a long projection update runs away from the screen: published in batches, the tiles in
 * [order] first, stopping at the next batch once [cancelled].
 */
class ProjectionWork(
    val order: Comparator<PixelTileKey>? = null,
    val batchTiles: Int = 16,
    private val cancelled: () -> Boolean = { false },
    /** Tiles of one projection done so far, out of its total; called on the working thread. */
    val onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
) {
    fun checkCancelled() {
        if (cancelled()) throw CancellationException("Projection update cancelled")
    }
}

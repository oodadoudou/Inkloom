package app.inkloom.engine.v5.surface

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.engine.v5.composite.StrokeBlend
import app.inkloom.engine.v5.composite.WatercolorEdgeFilter

/** How the immutable active contribution is applied to its pinned committed layer. */
enum class ActiveStrokeDeltaBlend { SOURCE_OVER, DESTINATION_OUT, SOURCE_ATOP }

/**
 * Gesture-local sparse pixels that never contain or mutate the committed backdrop.
 *
 * The preview and publication consume the same immutable delta generations. Publication is the
 * only point at which the contribution is merged into document truth.
 */
class ActiveStrokeDeltaTileSurface(
    private val document: PixelTileSurface,
    private val label: String,
    val blend: ActiveStrokeDeltaBlend,
    /** Blending mode and watercolor edge applied when the delta lands; erasers ignore it. */
    composite: StrokeComposite = StrokeComposite.NORMAL,
) : AutoCloseable {
    val composite: StrokeComposite = if (blend == ActiveStrokeDeltaBlend.DESTINATION_OUT) StrokeComposite.NORMAL else composite
    private val pixelScratch = FloatArray(4)

    init {
        require(document.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) {
            "Realtime active deltas currently require premultiplied RGBA8"
        }
    }

    val backdropSnapshot: PixelTileSurfaceSnapshot = document.snapshot()
    private val deltaSurface = PixelTileSurface(
        logicalWidth = document.logicalWidth,
        logicalHeight = document.logicalHeight,
        tileSize = document.tileSize,
        surfaceId = "${document.surfaceId}:active:${nextSurfaceId()}",
        pixelFormat = document.pixelFormat,
    )
    private val transaction = deltaSurface.beginWrite(label)
    private var state = State.ACTIVE
    private val checkpoints = ArrayDeque<CheckpointLog>()
    private val tilePool = ArrayDeque<IntArray>()
    private var nextCheckpointId = 1L

    val transactionId: Long get() = transaction.id
    val logicalWidth: Int get() = document.logicalWidth
    val logicalHeight: Int get() = document.logicalHeight
    val tileSize: Int get() = document.tileSize
    val backdropGeneration: Long get() = backdropSnapshot.revision
    val touchedTileCount: Int get() = transaction.touchedTileCount
    val workingByteSize: Long get() = transaction.workingByteSize

    fun editTile(key: PixelTileKey, dirtyLocalRect: PixelRect, block: (IntArray, Int) -> Unit) {
        requireActive()
        checkpoints.lastOrNull()?.let { saveOnce(it, key) }
        transaction.editTile(key, dirtyLocalRect, block)
    }

    /**
     * Opens a checkpoint: from now on, the first edit of each tile saves the tile as it was, so
     * [rollbackToCheckpoint] can return the delta to this moment. Checkpoints chain.
     */
    fun openCheckpoint(): Long {
        requireActive()
        return CheckpointLog(nextCheckpointId++).also(checkpoints::addLast).id
    }

    /** Returns the delta to checkpoint [id]; that checkpoint stays open, later ones close. */
    fun rollbackToCheckpoint(id: Long) {
        requireActive()
        require(checkpoints.any { it.id == id }) { "Unknown checkpoint $id" }
        while (true) {
            val log = checkpoints.last()
            log.saved.forEach { (key, pixels) ->
                transaction.replacePremultipliedPixels(tileRect(key), pixels)
                tilePool.addLast(pixels)
            }
            log.saved.clear()
            if (log.id == id) break
            checkpoints.removeLast()
        }
    }

    /** Forgets the oldest checkpoint; the delta keeps its pixels. */
    fun releaseOldestCheckpoint() {
        val log = checkpoints.removeFirstOrNull() ?: return
        log.saved.values.forEach(tilePool::addLast)
        log.saved.clear()
    }

    val openCheckpointCount: Int get() = checkpoints.size

    private fun saveOnce(log: CheckpointLog, key: PixelTileKey) {
        if (log.saved.containsKey(key)) return
        val pixels = tilePool.removeLastOrNull() ?: IntArray(document.tileSize * document.tileSize)
        transaction.copyPremultipliedPixels(tileRect(key), pixels)
        log.saved[key] = pixels
    }

    private fun tileRect(key: PixelTileKey) = PixelRect(
        key.column * document.tileSize,
        key.row * document.tileSize,
        minOf((key.column + 1) * document.tileSize, document.logicalWidth),
        minOf((key.row + 1) * document.tileSize, document.logicalHeight),
    )

    private class CheckpointLog(val id: Long) {
        val saved = HashMap<PixelTileKey, IntArray>()
    }

    /** Samples the exact visible layer result without materializing a preview snapshot. */
    fun compositedPixelAt(x: Int, y: Int): Int {
        requireActive()
        val contribution = transaction.pixelAt(x, y)
        if (composite.mode != BrushBlendMode.NORMAL) {
            return StrokeBlend.composite(backdropSnapshot.pixelAt(x, y), contribution, composite.mode,
                blend == ActiveStrokeDeltaBlend.SOURCE_ATOP, pixelScratch)
        }
        return when (blend) {
            ActiveStrokeDeltaBlend.SOURCE_OVER -> sourceOver(backdropSnapshot.pixelAt(x, y), contribution)
            ActiveStrokeDeltaBlend.DESTINATION_OUT -> destinationOut(backdropSnapshot.pixelAt(x, y), contribution ushr 24)
            ActiveStrokeDeltaBlend.SOURCE_ATOP -> sourceAtop(backdropSnapshot.pixelAt(x, y), contribution)
        }
    }

    /** Transparent source/coverage contribution, never a copy of committed pixels. */
    fun previewSnapshot(): PixelTileSurfaceSnapshot {
        requireActive()
        // A plain paint stroke shows its working tiles as they are when it is large. Publishing
        // composites into those tiles, but by then the canvas shows the published layer instead;
        // an erase, a blend mode or a watercolor edge would show the change, so they keep copies.
        return transaction.previewSnapshot(shareWhenLarge = blend == ActiveStrokeDeltaBlend.SOURCE_OVER &&
            composite.mode == BrushBlendMode.NORMAL && composite.edge == null)
    }

    fun publish(): PixelTileTransactionRecord {
        requireActive()
        check(document.revision == backdropSnapshot.revision) {
            "Committed layer changed during active stroke"
        }
        val edgeSource = composite.edge?.let { transaction.previewSnapshot() }
        val frozen = transaction.freezeRgba8WorkingTiles()
        return try {
            if (edgeSource != null) applyWatercolorEdge(frozen, edgeSource, requireNotNull(composite.edge))
            val compositor = composite.mode.takeIf { it != BrushBlendMode.NORMAL }
                ?.let { StrokeBlend.compositor(it, blend == ActiveStrokeDeltaBlend.SOURCE_ATOP) }
            document.publishFrozenRgba8Tiles(
                label = label,
                tiles = frozen,
                adoptOnEmpty = blend == ActiveStrokeDeltaBlend.SOURCE_OVER,
                blendMode = blend.ordinal,
                compositor = compositor,
            ).also {
                state = State.PUBLISHED
            }
        } catch (failure: Throwable) {
            state = State.ROLLED_BACK
            throw failure
        }
    }

    /** Rewrites each frozen tile with its watercolor edge, reading neighbours from [source]. */
    private fun applyWatercolorEdge(tiles: List<FrozenRgba8Tile>, source: PixelTileSurfaceSnapshot, edge: WatercolorEdge) {
        val filter = WatercolorEdgeFilter(edge)
        val size = document.tileSize
        val output = IntArray(size * size)
        tiles.forEach { tile ->
            val region = tileRect(tile.key)
            if (region.isEmpty) return@forEach
            filter.render(source, region, output)
            for (row in 0 until region.height) {
                output.copyInto(tile.pixels, row * size, row * region.width, (row + 1) * region.width)
            }
        }
    }

    fun rollback() {
        requireActive()
        state = State.ROLLED_BACK
        transaction.cancel()
    }

    override fun close() {
        if (state == State.ACTIVE) rollback()
    }

    private fun requireActive() = check(state == State.ACTIVE) { "Active stroke delta is $state" }

    private enum class State { ACTIVE, PUBLISHED, ROLLED_BACK }

    private companion object {
        private var surfaceSequence = 0L

        @Synchronized fun nextSurfaceId(): Long = ++surfaceSequence

        fun sourceOver(destination: Int, source: Int): Int {
            val sourceAlpha = (source ushr 24) and 0xff
            if (sourceAlpha == 0) return destination
            if (sourceAlpha == 255) return source
            val inverse = 255 - sourceAlpha
            val destinationAlpha = (destination ushr 24) and 0xff
            return ((sourceAlpha + destinationAlpha * inverse / 255).coerceAtMost(255) shl 24) or
                ((((source ushr 16) and 0xff) + ((destination ushr 16) and 0xff) * inverse / 255).coerceAtMost(255) shl 16) or
                ((((source ushr 8) and 0xff) + ((destination ushr 8) and 0xff) * inverse / 255).coerceAtMost(255) shl 8) or
                (((source and 0xff) + (destination and 0xff) * inverse / 255).coerceAtMost(255))
        }

        fun destinationOut(destination: Int, coverageAlpha: Int): Int {
            val keep = 255 - coverageAlpha.coerceIn(0, 255)
            return ((((destination ushr 24) and 0xff) * keep / 255) shl 24) or
                ((((destination ushr 16) and 0xff) * keep / 255) shl 16) or
                ((((destination ushr 8) and 0xff) * keep / 255) shl 8) or
                ((destination and 0xff) * keep / 255)
        }

        fun sourceAtop(destination: Int, source: Int): Int {
            val destinationAlpha = destination ushr 24 and 0xff
            if (destinationAlpha == 0) return destination
            val sourceAlpha = source ushr 24 and 0xff
            if (sourceAlpha == 0) return destination
            val inverse = 255 - sourceAlpha
            return (destinationAlpha shl 24) or
                (((((source ushr 16) and 0xff) * destinationAlpha + ((destination ushr 16) and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha) shl 16) or
                (((((source ushr 8) and 0xff) * destinationAlpha + ((destination ushr 8) and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha) shl 8) or
                ((((source and 0xff) * destinationAlpha + (destination and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha))
        }

    }
}

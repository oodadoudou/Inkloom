package app.inkloom.engine.v5.surface

import app.inkloom.engine.v5.tools.NativeRasterOps
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** A logical pixel rectangle using an exclusive right/bottom edge. */
data class PixelRect(
    @JvmField val left: Int,
    @JvmField val top: Int,
    @JvmField val right: Int,
    @JvmField val bottom: Int,
) {
    init {
        require(right >= left) { "right must be >= left" }
        require(bottom >= top) { "bottom must be >= top" }
    }

    inline val width: Int get() = right - left
    inline val height: Int get() = bottom - top
    inline val isEmpty: Boolean get() = width == 0 || height == 0

    fun union(other: PixelRect): PixelRect = when {
        isEmpty -> other
        other.isEmpty -> this
        else -> PixelRect(
            left = minOf(left, other.left),
            top = minOf(top, other.top),
            right = maxOf(right, other.right),
            bottom = maxOf(bottom, other.bottom),
        )
    }

    fun intersect(other: PixelRect): PixelRect {
        val clippedLeft = maxOf(left, other.left)
        val clippedTop = maxOf(top, other.top)
        return PixelRect(
            left = clippedLeft,
            top = clippedTop,
            right = maxOf(clippedLeft, minOf(right, other.right)),
            bottom = maxOf(clippedTop, minOf(bottom, other.bottom)),
        )
    }
}

data class PixelTileKey(@JvmField val column: Int, @JvmField val row: Int)

/** Metadata for one immutable tile generation. Pixel storage is intentionally not exposed. */
class PixelTileInfo private constructor(
    val key: PixelTileKey,
    val generation: Long,
    private val source: PixelTileGeneration?,
    private val count: Int,
) {
    constructor(key: PixelTileKey, generation: Long, nonTransparentPixelCount: Int) : this(key, generation, null, nonTransparentPixelCount)

    /** Listing tiles does not read the ones still on disk; asking for this count does. */
    internal constructor(key: PixelTileKey, tile: PixelTileGeneration) : this(key, tile.id, tile, -1)

    val nonTransparentPixelCount: Int get() = source?.nonTransparentPixelCount ?: count

    operator fun component1() = key
    operator fun component2() = generation
    operator fun component3() = nonTransparentPixelCount

    override fun equals(other: Any?): Boolean = other is PixelTileInfo && key == other.key &&
        generation == other.generation && nonTransparentPixelCount == other.nonTransparentPixelCount

    override fun hashCode(): Int = (key.hashCode() * 31 + generation.hashCode()) * 31 + nonTransparentPixelCount

    override fun toString(): String = "PixelTileInfo(key=$key, generation=$generation, nonTransparentPixelCount=$nonTransparentPixelCount)"
}

data class PixelTileDeltaInfo(
    val key: PixelTileKey,
    val dirtyLocalRect: PixelRect,
    val beforeGeneration: Long?,
    val afterGeneration: Long?,
)

/**
 * One committed pixel edit. The record retains immutable before/after tile generations so applying
 * undo or redo only swaps touched tile references. Call [close] when a history entry is evicted.
 */
class PixelTileTransactionRecord constructor(
    val surfaceId: String,
    val transactionId: Long,
    val label: String,
    deltas: List<PixelTileDelta>,
) : AutoCloseable {
    private var retainedDeltas: List<PixelTileDelta> = deltas
    val changedTileCount: Int = deltas.size
    /** Tiles that share their pixels count once: a page-wide fill of one colour holds one tile of it. */
    val retainedByteSize: Long = java.util.IdentityHashMap<TilePixels, Unit>().let { counted ->
        deltas.sumOf { delta ->
            listOfNotNull(delta.before, delta.after).count { counted.put(it.tile, Unit) == null } *
                (delta.pixelCapacity.toLong() * delta.bytesPerPixel)
        }
    }
    val deltaInfo: List<PixelTileDeltaInfo> = deltas.map(PixelTileDelta::info)

    @Volatile
    private var closed = false

    val isClosed: Boolean get() = closed

    init { live.addAndGet(retainedByteSize) }

    @Synchronized
    override fun close() {
        if (!closed) live.addAndGet(-retainedByteSize)
        closed = true
        retainedDeltas = emptyList()
    }

    companion object {
        private val live = java.util.concurrent.atomic.AtomicLong()

        /** Bytes of tiles held by records not closed yet: the undo history's pixels, chiefly. */
        val liveRetainedBytes: Long get() = live.get()
    }

    fun requireOpen() {
        check(!closed) { "Tile transaction record has been released" }
    }

    @Synchronized
    fun deltas(): List<PixelTileDelta> {
        requireOpen()
        return retainedDeltas
    }
}

/**
 * One published state of a tile. Its pixels are a [TilePixels], which may leave memory and is
 * read back on use; generations sharing pixels share that object.
 */
class PixelTileGeneration(
    val id: Long,
    val tile: TilePixels,
    nonTransparentPixelCount: Int = -1,
) {
    constructor(id: Long, pixels: PixelTileBuffer, nonTransparentPixelCount: Int) :
        this(id, TilePixels(pixels, nonTransparentPixelCount), nonTransparentPixelCount)

    private val knownCount = nonTransparentPixelCount

    /** For a tile still on disk this reads its pixels the first time. */
    val nonTransparentPixelCount: Int get() = if (knownCount >= 0) knownCount else tile.nonTransparentPixelCount

    /** The pixels, read back first if they had left memory. Must not be modified or kept. */
    val pixels: PixelTileBuffer get() = tile.buffer

    override fun toString(): String = "PixelTileGeneration(id=$id, nonTransparentPixelCount=$nonTransparentPixelCount)"
}

data class PixelTileDelta(
    val key: PixelTileKey,
    val dirtyLocalRect: PixelRect,
    val before: PixelTileGeneration?,
    val after: PixelTileGeneration?,
    val pixelCapacity: Int,
    val bytesPerPixel: Int,
) {
    fun info(): PixelTileDeltaInfo = PixelTileDeltaInfo(
        key = key,
        dirtyLocalRect = dirtyLocalRect,
        beforeGeneration = before?.id,
        afterGeneration = after?.id,
    )
}

/**
 * Immutable view of a published surface generation. Tile arrays are shared internally but no
 * mutable references escape, so renderers can safely retain a snapshot while a later transaction
 * publishes new generations.
 */
class PixelTileSurfaceSnapshot constructor(
    val surfaceId: String,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val tileSize: Int,
    val pixelFormat: PixelTileFormat,
    val revision: Long,
    private val tiles: Map<PixelTileKey, PixelTileGeneration>,
) {
    /** Internal immutable views used by frame-time caches without allocating metadata lists. */
    val tileKeys: Set<PixelTileKey> get() = tiles.keys
    fun generationAt(key: PixelTileKey): Long? = tiles[key]?.id
    internal fun tileGeneration(key: PixelTileKey): PixelTileGeneration? = tiles[key]

    /** The pixels object of the tile at [key], without reading pixels that have left memory. */
    fun tilePixelsAt(key: PixelTileKey): TilePixels? = tiles[key]?.tile

    /**
     * Adds to [into] the tiles whose generation differs between [before] and this, both views of one
     * surface. It compares the tiles themselves: a preview of an open stroke keeps its surface's revision.
     */
    fun collectChangesSince(before: PixelTileSurfaceSnapshot, into: MutableSet<PixelTileKey>) {
        if (before === this || before.tiles === tiles) return
        tiles.forEach { (key, tile) ->
            val old = before.tiles[key]
            if (old !== tile && old?.id != tile.id) into += key
        }
        before.tiles.keys.forEach { key -> if (key !in tiles) into += key }
    }

    val tileCount: Int get() = tiles.size
    val retainedByteSize: Long get() = tiles.size.toLong() * tileSize * tileSize * pixelFormat.bytesPerPixel
    val tileInfo: List<PixelTileInfo> get() = tiles.map { (key, tile) ->
        PixelTileInfo(key, tile)
    }

    fun pixelAt(x: Int, y: Int): Int {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return 0
        val key = PixelTileKey(x / tileSize, y / tileSize)
        val tile = tiles[key] ?: return 0
        return tile.pixels.premultipliedArgbAt((y % tileSize) * tileSize + (x % tileSize))
    }

    /** Exact native half-float bits, including extended-range RGB; never converts through 8-bit. */
    fun packedF16At(x: Int, y: Int): Long {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16)
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return 0L
        val tile = tiles[PixelTileKey(x / tileSize, y / tileSize)] ?: return 0L
        return (tile.pixels as RgbaF16TileBuffer).values[(y % tileSize) * tileSize + x % tileSize]
    }

    fun linearPixelAt(x: Int, y: Int): LinearRgba {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return LinearRgba(0f, 0f, 0f, 0f)
        val key = PixelTileKey(x / tileSize, y / tileSize)
        val tile = tiles[key] ?: return LinearRgba(0f, 0f, 0f, 0f)
        return tile.pixels.premultipliedLinearAt((y % tileSize) * tileSize + (x % tileSize))
    }

    fun copyTilePixels(key: PixelTileKey): IntArray? {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "Surface stores $pixelFormat" }
        return (tiles[key]?.pixels as? Argb8888TileBuffer)?.values?.copyOf()
    }

    fun copyTileF16(key: PixelTileKey): LongArray? {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16) { "Surface stores $pixelFormat" }
        return (tiles[key]?.pixels as? RgbaF16TileBuffer)?.values?.copyOf()
    }

    /** Internal zero-copy read. The array is immutable and must not be retained or modified. */
    fun <T> readRgba8Tile(key: PixelTileKey, block: (IntArray) -> T): T? {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "Surface stores $pixelFormat" }
        val pixels = (tiles[key]?.pixels as? Argb8888TileBuffer)?.values ?: return null
        return block(pixels)
    }

    /** Internal zero-copy read. The array is immutable and must not be retained or modified. */
    fun <T> readF16Tile(key: PixelTileKey, block: (LongArray) -> T): T? {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16) { "Surface stores $pixelFormat" }
        val pixels = (tiles[key]?.pixels as? RgbaF16TileBuffer)?.values ?: return null
        return block(pixels)
    }

    /** Copies a logical rectangle without allocating or looking up a tile for every output pixel. */
    fun copyPremultipliedPixels(source: PixelRect): IntArray {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "ARGB copy requires an RGBA8 surface" }
        val clipped = source.intersect(PixelRect(0, 0, logicalWidth, logicalHeight))
        require(clipped == source && !source.isEmpty) { "Source rectangle must be inside the surface" }
        val output = IntArray(Math.multiplyExact(source.width, source.height))
        tiles.forEach { (key, tile) ->
            val tileLeft = key.column * tileSize
            val tileTop = key.row * tileSize
            val overlap = PixelRect(
                tileLeft,
                tileTop,
                minOf(tileLeft + tileSize, logicalWidth),
                minOf(tileTop + tileSize, logicalHeight),
            ).intersect(source)
            if (overlap.isEmpty) return@forEach
            for (y in overlap.top until overlap.bottom) {
                val sourceOffset = (y - tileTop) * tileSize + overlap.left - tileLeft
                val destinationOffset = (y - source.top) * source.width + overlap.left - source.left
                (tile.pixels as Argb8888TileBuffer).values.copyInto(
                    output,
                    destinationOffset,
                    sourceOffset,
                    sourceOffset + overlap.width,
                )
            }
        }
        return output
    }

    fun copyPremultipliedPixels(source: PixelRect, output: IntArray) {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "ARGB copy requires an RGBA8 surface" }
        require(source == source.intersect(PixelRect(0, 0, logicalWidth, logicalHeight)) && !source.isEmpty)
        require(output.size >= source.width * source.height)
        output.fill(0, 0, source.width * source.height)
        tiles.forEach { (key, tile) ->
            val tileLeft = key.column * tileSize
            val tileTop = key.row * tileSize
            val overlap = PixelRect(
                tileLeft, tileTop, minOf(tileLeft + tileSize, logicalWidth), minOf(tileTop + tileSize, logicalHeight),
            ).intersect(source)
            if (overlap.isEmpty) return@forEach
            copyPixelRows(
                (tile.pixels as Argb8888TileBuffer).values, output,
                (overlap.top - tileTop) * tileSize + overlap.left - tileLeft,
                (overlap.top - source.top) * source.width + overlap.left - source.left,
                overlap.width, overlap.height, tileSize, source.width,
            )
        }
    }

    fun copyPremultipliedF16(source: PixelRect): LongArray {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16) { "F16 copy requires a linear F16 surface" }
        val clipped = source.intersect(PixelRect(0, 0, logicalWidth, logicalHeight))
        require(clipped == source && !source.isEmpty) { "Source rectangle must be inside the surface" }
        val output = LongArray(Math.multiplyExact(source.width, source.height))
        tiles.forEach { (key, tile) ->
            val tileLeft = key.column * tileSize
            val tileTop = key.row * tileSize
            val overlap = PixelRect(
                tileLeft,
                tileTop,
                minOf(tileLeft + tileSize, logicalWidth),
                minOf(tileTop + tileSize, logicalHeight),
            ).intersect(source)
            if (overlap.isEmpty) return@forEach
            for (y in overlap.top until overlap.bottom) {
                val sourceOffset = (y - tileTop) * tileSize + overlap.left - tileLeft
                val destinationOffset = (y - source.top) * source.width + overlap.left - source.left
                (tile.pixels as RgbaF16TileBuffer).values.copyInto(
                    output,
                    destinationOffset,
                    sourceOffset,
                    sourceOffset + overlap.width,
                )
            }
        }
        return output
    }
}

/**
 * Authoritative sparse premultiplied-ARGB pixel storage.
 *
 * Reads never allocate. A transaction clones/allocates a tile only on its first write. Commit
 * publishes immutable tile generations atomically; cancel drops working copies. Transparent tiles
 * are implicit and are removed at commit. Exactly one write transaction may be active per surface,
 * while published snapshots remain readable without observing partial edits.
 */
class PixelTileSurface(
    @JvmField val logicalWidth: Int,
    @JvmField val logicalHeight: Int,
    @JvmField val tileSize: Int = DEFAULT_TILE_SIZE,
    val surfaceId: String = UUID.randomUUID().toString(),
    val pixelFormat: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888,
) {
    init {
        require(logicalWidth > 0) { "logicalWidth must be positive" }
        require(logicalHeight > 0) { "logicalHeight must be positive" }
        require(tileSize in SUPPORTED_TILE_SIZES) {
            "tileSize must be one of ${SUPPORTED_TILE_SIZES.sorted()}"
        }
    }

    private val monitor = Any()
    private val generations = linkedMapOf<PixelTileKey, PixelTileGeneration>()

    /**
     * From this many working bytes on, a transaction's previews reuse one buffer per tile instead
     * of copying every changed tile each frame. Such a preview is presentation only: an earlier
     * preview of the same transaction sees the later frames' pixels.
     */
    /**
     * See [preview]. A shared preview shows the working tiles themselves, so it also sees what
     * publishing later writes into them: only callers whose presentation ends before that may ask.
     */
    @Volatile var reusedPreviewBytes: Long = Runtime.getRuntime().maxMemory() / REUSED_PREVIEW_HEAP_SHARE
    private var activeTransactionId: Long? = null
    private var revisionValue = 0L
        set(value) { field = value; published = null }
    /** The last [snapshot], dropped with every change of [generations]; its list of tiles is long on a big page. */
    private var published: java.lang.ref.WeakReference<PixelTileSurfaceSnapshot>? = null

    val revision: Long get() = synchronized(monitor) { revisionValue }
    val tileCount: Int get() = synchronized(monitor) { generations.size }
    val retainedByteSize: Long
        get() = synchronized(monitor) {
            generations.size.toLong() * tileSize * tileSize * pixelFormat.bytesPerPixel
        }

    fun pixelAt(x: Int, y: Int): Int = synchronized(monitor) {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return@synchronized 0
        val key = PixelTileKey(x / tileSize, y / tileSize)
        generations[key]?.pixels?.premultipliedArgbAt((y % tileSize) * tileSize + (x % tileSize)) ?: 0
    }

    fun linearPixelAt(x: Int, y: Int): LinearRgba = synchronized(monitor) {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return@synchronized LinearRgba(0f, 0f, 0f, 0f)
        val key = PixelTileKey(x / tileSize, y / tileSize)
        generations[key]?.pixels?.premultipliedLinearAt((y % tileSize) * tileSize + (x % tileSize))
            ?: LinearRgba(0f, 0f, 0f, 0f)
    }

    /** The published tiles now; the same object until they change, while something still holds it. */
    fun snapshot(): PixelTileSurfaceSnapshot = synchronized(monitor) {
        published?.get() ?: PixelTileSurfaceSnapshot(
            surfaceId = surfaceId,
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            tileSize = tileSize,
            pixelFormat = pixelFormat,
            revision = revisionValue,
            tiles = generations.toMap(),
        ).also { published = java.lang.ref.WeakReference(it) }
    }

    /**
     * Immutable presentation snapshot of an active transaction. Published document generations
     * remain untouched; only the transaction's bounded working tiles are copied. Preview
     * generations use negative ids so generation-keyed render caches can never confuse them with
     * durable generations or with an earlier MOVE frame.
     */
    fun preview(transaction: PixelTileWriteTransaction, shareWhenLarge: Boolean = false): PixelTileSurfaceSnapshot = synchronized(monitor) {
        requireActive(transaction)
        val previewTiles = generations.toMutableMap()
        // A stroke this big would copy its whole working set every frame. When the caller allows,
        // the preview shows the working tiles themselves; otherwise it reuses one preview buffer
        // per tile and copies in only what changed since the last frame.
        val large = transaction.workingByteSize >= reusedPreviewBytes
        val share = large && shareWhenLarge
        val reuseBuffers = large && !shareWhenLarge
        transaction.workingTiles.forEach { (key, working) ->
            val previewGeneration = if (working.previewVersion == working.mutationVersion) {
                working.cachedPreviewGeneration
            } else {
                val pixels = when {
                    share -> working.pixels
                    reuseBuffers -> working.refreshedPreviewBuffer(tileSize)
                    else -> working.pixels.copyBuffer()
                }
                working.previewDirtyRect = null
                val nonTransparent = pixels.nonTransparentPixelCount()
                val generation = if (nonTransparent == 0) null else PixelTileGeneration(
                    id = previewGenerationIds.getAndDecrement(),
                    pixels = pixels,
                    nonTransparentPixelCount = nonTransparent,
                )
                working.cachedPreviewGeneration = generation
                working.previewVersion = working.mutationVersion
                generation
            }
            if (previewGeneration == null) previewTiles.remove(key) else previewTiles[key] = previewGeneration
        }
        PixelTileSurfaceSnapshot(
            surfaceId = surfaceId,
            logicalWidth = logicalWidth,
            logicalHeight = logicalHeight,
            tileSize = tileSize,
            pixelFormat = pixelFormat,
            revision = revisionValue,
            tiles = previewTiles,
        )
    }

    fun beginWrite(label: String): PixelTileWriteTransaction {
        require(label.isNotBlank()) { "A tile transaction needs a diagnostic label" }
        return synchronized(monitor) {
            check(activeTransactionId == null) { "Only one write transaction may be active" }
            val id = transactionIds.incrementAndGet()
            activeTransactionId = id
            PixelTileWriteTransaction(this, id, label)
        }
    }

    /** Applies a previously committed record as an atomic undo or redo reference swap. */
    fun apply(record: PixelTileTransactionRecord, direction: HistoryDirection) {
        record.requireOpen()
        require(record.surfaceId == surfaceId) { "Transaction belongs to another surface" }
        synchronized(monitor) {
            check(activeTransactionId == null) { "Cannot apply history while a write is active" }
            val deltas = record.deltas()
            requireCurrentGenerations(record, deltas, direction)
            deltas.forEach { delta ->
                val generation = when (direction) {
                    HistoryDirection.UNDO -> delta.before
                    HistoryDirection.REDO -> delta.after
                }
                if (generation == null) generations.remove(delta.key)
                else generations[delta.key] = generation
            }
            if (deltas.isNotEmpty()) revisionValue++
        }
    }

    /**
     * Takes [source]'s tiles wherever [adopt] says, sharing their immutable pixels: a save can
     * keep the live layer's tiles instead of copying them. Not a history step.
     */
    fun adoptTiles(source: PixelTileSurfaceSnapshot, adopt: (PixelTileKey) -> Boolean) = synchronized(monitor) {
        require(source.logicalWidth == logicalWidth && source.logicalHeight == logicalHeight &&
            source.tileSize == tileSize && source.pixelFormat == pixelFormat) { "Tiles come from a differently shaped surface" }
        check(activeTransactionId == null) { "Cannot adopt tiles while a write is active" }
        var changed = false
        for (row in 0 until (logicalHeight + tileSize - 1) / tileSize) for (column in 0 until (logicalWidth + tileSize - 1) / tileSize) {
            val key = PixelTileKey(column, row)
            if (!adopt(key)) continue
            val tile = source.tileGeneration(key)
            changed = (if (tile == null) generations.remove(key) else generations.put(key, tile)) != tile || changed
        }
        if (changed) revisionValue++
    }

    /**
     * Shows [source]'s tiles at [keys] here without copying them: the pixels are shared, under
     * generations of this surface's own, so nothing that follows this surface's generations can
     * mistake one source's tile for another's. A projection whose whole content at a tile is one
     * layer, drawn as it is, needs no second copy of that tile. Not a history step.
     */
    fun shareTiles(source: PixelTileSurfaceSnapshot, keys: Collection<PixelTileKey>) = synchronized(monitor) {
        require(source.logicalWidth == logicalWidth && source.logicalHeight == logicalHeight &&
            source.tileSize == tileSize && source.pixelFormat == pixelFormat) { "Tiles come from a differently shaped surface" }
        check(activeTransactionId == null) { "Cannot share tiles while a write is active" }
        var changed = false
        keys.forEach { key ->
            val tile = source.tileGeneration(key) ?: return@forEach
            if (generations[key]?.tile === tile.tile) return@forEach
            generations[key] = PixelTileGeneration(generationIds.incrementAndGet(), tile.tile, tile.nonTransparentPixelCount)
            changed = true
        }
        if (changed) revisionValue++
    }

    /**
     * Where this surface's tile holds exactly what [source]'s does, it takes [source]'s tile in
     * place of its own equal copy: what a filter leaves as it was costs no second tile. Returns
     * how many tiles are now shared; a differently shaped [source] shares none. Not a history step.
     */
    fun shareTilesEqualTo(source: PixelTileSurfaceSnapshot): Int = synchronized(monitor) {
        if (source.logicalWidth != logicalWidth || source.logicalHeight != logicalHeight ||
            source.tileSize != tileSize || source.pixelFormat != pixelFormat) return@synchronized 0
        check(activeTransactionId == null) { "Cannot share tiles while a write is active" }
        var shared = 0
        generations.entries.forEach { entry ->
            val theirs = source.tileGeneration(entry.key) ?: return@forEach
            val mine = entry.value
            if (mine.tile === theirs.tile) { shared++; return@forEach }
            if (!mine.pixels.contentEquals(theirs.pixels)) return@forEach
            entry.setValue(PixelTileGeneration(generationIds.incrementAndGet(), theirs.tile, theirs.nonTransparentPixelCount))
            published = null
            shared++
        }
        shared
    }

    /** The tiles now published, read without the lock; null if a write got in the way. */
    internal fun tilesForResidency(): List<TilePixels>? = try {
        generations.values.toTypedArray().map { it.tile }
    } catch (_: RuntimeException) {
        null
    }

    /** Lets [TileResidency] follow every tile now published here; it may then page some out. */
    private fun trackPublished() {
        val tiles = synchronized(monitor) { generations.values.map { it.tile } }
        tiles.forEach { TileResidency.track(it, trim = false) }
        TileResidency.trimIfOver()
    }

    fun publishedTile(key: PixelTileKey): PixelTileGeneration? = synchronized(monitor) {
        generations[key]
    }

    fun commit(transaction: PixelTileWriteTransaction): PixelTileTransactionRecord =
        commitLocked(transaction).also { TileResidency.trimIfOver() }

    private fun commitLocked(transaction: PixelTileWriteTransaction): PixelTileTransactionRecord =
        synchronized(monitor) {
            requireActive(transaction)
            val deltas = transaction.workingTiles.mapNotNull { (key, working) ->
                val before = working.before
                // Pixels that left memory are not read back only to find a tile written whole unchanged.
                if (before != null && (!working.overwritten || before.tile.isResident) && before.pixels.contentEquals(working.pixels)) return@mapNotNull null

                val nonTransparent = working.shared?.nonTransparentPixelCount ?: working.pixels.nonTransparentPixelCount()
                if (before == null && nonTransparent == 0) return@mapNotNull null
                val after = if (nonTransparent == 0) null else PixelTileGeneration(
                    id = generationIds.incrementAndGet(),
                    tile = working.shared ?: TilePixels(working.pixels, nonTransparent),
                    nonTransparentPixelCount = nonTransparent,
                )
                PixelTileDelta(
                    key = key,
                    dirtyLocalRect = working.dirtyRect ?: fullTileRect(),
                    before = before,
                    after = after,
                    pixelCapacity = tileSize * tileSize,
                    bytesPerPixel = pixelFormat.bytesPerPixel,
                )
            }
            deltas.forEach { delta ->
                if (delta.after == null) generations.remove(delta.key)
                else generations[delta.key] = delta.after
            }
            deltas.forEach { delta -> delta.after?.let { TileResidency.track(it.tile, trim = false) } }
            activeTransactionId = null
            transaction.markCommitted()
            if (deltas.isNotEmpty()) revisionValue++
            PixelTileTransactionRecord(surfaceId, transaction.id, transaction.label, deltas)
        }

    /**
     * Publishes ownership-transferred active-stroke tiles in one atomic document transaction.
     * Source-over pixels may be adopted when the destination tile is empty; every other case is
     * composited into a private generation so undo/redo snapshots remain immutable.
     */
    fun publishFrozenRgba8Tiles(
        label: String,
        tiles: List<FrozenRgba8Tile>,
        adoptOnEmpty: Boolean,
        blendMode: Int,
        compositor: StrokePixelCompositor? = null,
    ): PixelTileTransactionRecord =
        publishFrozenRgba8TilesLocked(label, tiles, adoptOnEmpty, blendMode, compositor).also { TileResidency.trimIfOver() }

    private fun publishFrozenRgba8TilesLocked(
        label: String,
        tiles: List<FrozenRgba8Tile>,
        adoptOnEmpty: Boolean,
        blendMode: Int,
        compositor: StrokePixelCompositor?,
    ): PixelTileTransactionRecord = synchronized(monitor) {
        require(pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        require(blendMode in 0..2)
        check(activeTransactionId == null) { "Cannot publish an active delta while a write is active" }
        val transactionId = transactionIds.incrementAndGet()
        val deltas = tiles.mapNotNull { tile ->
            val before = generations[tile.key]
            val afterPixels: IntArray
            val nonTransparent: Int
            if (compositor != null) {
                afterPixels = tile.pixels
                val backdrop = (before?.pixels as? Argb8888TileBuffer)?.values
                val result = materializeWith(compositor, afterPixels, backdrop, tileSize, tile.dirtyRect)
                if (result and NativeRasterOps.MATERIALIZE_CHANGED_FLAG == 0) return@mapNotNull null
                nonTransparent = result and NativeRasterOps.MATERIALIZE_CHANGED_FLAG.inv()
            } else if (adoptOnEmpty && before == null) {
                if (tile.nonTransparentPixelCount == 0) return@mapNotNull null
                afterPixels = tile.pixels
                nonTransparent = tile.nonTransparentPixelCount
            } else {
                if (before == null) return@mapNotNull null
                afterPixels = tile.pixels
                val backdrop = (before.pixels as Argb8888TileBuffer).values
                val nativeResult = NativeRasterOps.materializePremultipliedTile(
                    contribution = afterPixels,
                    backdrop = backdrop,
                    stride = tileSize,
                    left = tile.dirtyRect.left,
                    top = tile.dirtyRect.top,
                    right = tile.dirtyRect.right,
                    bottom = tile.dirtyRect.bottom,
                    blendMode = blendMode,
                )
                val result = if (nativeResult >= 0) nativeResult else materializeReference(
                    afterPixels,
                    backdrop,
                    tileSize,
                    tile.dirtyRect,
                    blendMode,
                )
                if (result and NativeRasterOps.MATERIALIZE_CHANGED_FLAG == 0) return@mapNotNull null
                nonTransparent = result and NativeRasterOps.MATERIALIZE_CHANGED_FLAG.inv()
            }
            val after = if (nonTransparent == 0) null else PixelTileGeneration(
                id = generationIds.incrementAndGet(),
                pixels = Argb8888TileBuffer(afterPixels),
                nonTransparentPixelCount = nonTransparent,
            )
            PixelTileDelta(
                key = tile.key,
                dirtyLocalRect = tile.dirtyRect,
                before = before,
                after = after,
                pixelCapacity = tileSize * tileSize,
                bytesPerPixel = pixelFormat.bytesPerPixel,
            )
        }
        deltas.forEach { delta ->
            if (delta.after == null) generations.remove(delta.key) else generations[delta.key] = delta.after
        }
        deltas.forEach { delta -> delta.after?.let { TileResidency.track(it.tile, trim = false) } }
        if (deltas.isNotEmpty()) revisionValue++
        PixelTileTransactionRecord(surfaceId, transactionId, label, deltas)
    }

    /** Composites [contribution] onto [backdrop] (null = transparent) in place with a stroke blend. */
    private fun materializeWith(
        compositor: StrokePixelCompositor,
        contribution: IntArray,
        backdrop: IntArray?,
        stride: Int,
        dirtyRect: PixelRect,
    ): Int {
        var changed = false
        var nonTransparent = 0
        for (y in 0 until contribution.size / stride) for (x in 0 until stride) {
            val index = y * stride + x
            val before = backdrop?.get(index) ?: 0
            val after = if (x >= dirtyRect.left && x < dirtyRect.right && y >= dirtyRect.top && y < dirtyRect.bottom) {
                compositor.composite(before, contribution[index])
            } else before
            contribution[index] = after
            if (after != before) changed = true
            if (after ushr 24 != 0) nonTransparent++
        }
        return (if (changed) NativeRasterOps.MATERIALIZE_CHANGED_FLAG else 0) or nonTransparent
    }

    private fun materializeReference(
        contribution: IntArray,
        backdrop: IntArray,
        stride: Int,
        dirtyRect: PixelRect,
        blendMode: Int,
    ): Int {
        var changed = false
        var nonTransparent = 0
        contribution.indices.forEach { index ->
            val x = index % stride
            val y = index / stride
            val before = backdrop[index]
            val after = if (x in dirtyRect.left until dirtyRect.right && y in dirtyRect.top until dirtyRect.bottom) {
                compositePixel(before, contribution[index], blendMode)
            } else before
            contribution[index] = after
            changed = changed || after != before
            if (after ushr 24 != 0) nonTransparent++
        }
        return (if (changed) NativeRasterOps.MATERIALIZE_CHANGED_FLAG else 0) or nonTransparent
    }

    private fun compositePixel(destination: Int, source: Int, blendMode: Int): Int {
        val sourceAlpha = source ushr 24 and 0xff
        return when (blendMode) {
            0 -> {
                if (sourceAlpha == 0) destination else if (sourceAlpha == 255) source else {
                    val inverse = 255 - sourceAlpha
                    val destinationAlpha = destination ushr 24 and 0xff
                    ((sourceAlpha + destinationAlpha * inverse / 255).coerceAtMost(255) shl 24) or
                        ((((source ushr 16) and 0xff) + ((destination ushr 16) and 0xff) * inverse / 255).coerceAtMost(255) shl 16) or
                        ((((source ushr 8) and 0xff) + ((destination ushr 8) and 0xff) * inverse / 255).coerceAtMost(255) shl 8) or
                        (((source and 0xff) + (destination and 0xff) * inverse / 255).coerceAtMost(255))
                }
            }
            1 -> {
                val keep = 255 - sourceAlpha
                ((((destination ushr 24) and 0xff) * keep / 255) shl 24) or
                    ((((destination ushr 16) and 0xff) * keep / 255) shl 16) or
                    ((((destination ushr 8) and 0xff) * keep / 255) shl 8) or
                    ((destination and 0xff) * keep / 255)
            }
            else -> {
                val destinationAlpha = destination ushr 24 and 0xff
                if (destinationAlpha == 0 || sourceAlpha == 0) destination else {
                    val inverse = 255 - sourceAlpha
                    (destinationAlpha shl 24) or
                        (((((source ushr 16) and 0xff) * destinationAlpha + ((destination ushr 16) and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha) shl 16) or
                        (((((source ushr 8) and 0xff) * destinationAlpha + ((destination ushr 8) and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha) shl 8) or
                        ((((source and 0xff) * destinationAlpha + (destination and 0xff) * inverse) / 255).coerceAtMost(destinationAlpha))
                }
            }
        }
    }

    fun cancel(transaction: PixelTileWriteTransaction) {
        synchronized(monitor) {
            requireActive(transaction)
            activeTransactionId = null
            transaction.markCancelled()
        }
    }

    fun requireLogicalCoordinate(x: Int, y: Int) {
        require(x in 0 until logicalWidth && y in 0 until logicalHeight) {
            "Pixel ($x,$y) is outside ${logicalWidth}x$logicalHeight"
        }
    }

    fun keyFor(x: Int, y: Int): PixelTileKey =
        PixelTileKey(x / tileSize, y / tileSize)

    fun localIndex(x: Int, y: Int): Int =
        (y % tileSize) * tileSize + (x % tileSize)

    fun fullTileRect(): PixelRect = PixelRect(0, 0, tileSize, tileSize)

    private fun requireActive(transaction: PixelTileWriteTransaction) {
        check(activeTransactionId == transaction.id) { "Write transaction is no longer active" }
    }

    private fun requireCurrentGenerations(
        record: PixelTileTransactionRecord,
        deltas: List<PixelTileDelta>,
        direction: HistoryDirection,
    ) {
        deltas.forEach { delta ->
            val expected = when (direction) {
                HistoryDirection.UNDO -> delta.after
                HistoryDirection.REDO -> delta.before
            }
            check(generations[delta.key]?.id == expected?.id) {
                "Tile ${delta.key} changed since transaction ${record.transactionId}"
            }
        }
    }

    enum class HistoryDirection { UNDO, REDO }

    companion object {
        const val DEFAULT_TILE_SIZE = 128
        val SUPPORTED_TILE_SIZES: Set<Int> = setOf(64, 128, 256)

        private val transactionIds = AtomicLong(0L)
        private val generationIds = AtomicLong(0L)
        private val previewGenerationIds = AtomicLong(-1L)
        /** A twelfth of the heap: 16 MB of tiles at the default 192 MB, a full A4 page at 300 dpi is 35 MB. */
        private const val REUSED_PREVIEW_HEAP_SHARE = 12L
        private const val MAX_RESTORED_GENERATION = Long.MAX_VALUE / 2L

        /**
         * Restores published tiles from a verified persistence boundary, taking the pixels objects
         * as they are (their pixels may be on disk): an already read tile is not read again.
         */
        fun restoreTiles(
            logicalWidth: Int,
            logicalHeight: Int,
            tileSize: Int,
            surfaceId: String,
            revision: Long,
            pixelFormat: PixelTileFormat,
            tiles: Map<PixelTileKey, TilePixels>,
            tileGenerations: Map<PixelTileKey, Long> = emptyMap(),
        ): PixelTileSurface {
            require(revision >= 0L) { "revision must not be negative" }
            val surface = PixelTileSurface(logicalWidth, logicalHeight, tileSize, surfaceId, pixelFormat)
            synchronized(surface.monitor) {
                tiles.forEach { (key, tile) ->
                    require(tile.pixelCount == tileSize * tileSize && tile.format == pixelFormat) { "Tile $key has invalid pixel capacity" }
                    require(key.column * tileSize in 0 until logicalWidth && key.row * tileSize in 0 until logicalHeight) {
                        "Tile $key is outside the logical surface"
                    }
                    // A tile still on disk is not read here: it was saved because it had paint.
                    if (tile.knownNonTransparentPixelCount == 0) return@forEach
                    val restoredGeneration = tileGenerations[key]?.also { id ->
                        require(id in 0L..MAX_RESTORED_GENERATION) { "Tile $key has an invalid generation" }
                        generationIds.updateAndGet { current -> maxOf(current, id) }
                    } ?: generationIds.incrementAndGet()
                    surface.generations[key] = PixelTileGeneration(restoredGeneration, tile, tile.knownNonTransparentPixelCount)
                }
                surface.revisionValue = revision
            }
            surface.trackPublished()
            return surface
        }

        /** Restores immutable published tiles from a verified persistence boundary. */
        fun restore(
            logicalWidth: Int,
            logicalHeight: Int,
            tileSize: Int,
            surfaceId: String,
            revision: Long,
            tiles: Map<PixelTileKey, IntArray>,
            tileGenerations: Map<PixelTileKey, Long> = emptyMap(),
            copyTiles: Boolean = true,
        ): PixelTileSurface {
            require(revision >= 0L) { "revision must not be negative" }
            val surface = PixelTileSurface(logicalWidth, logicalHeight, tileSize, surfaceId)
            synchronized(surface.monitor) {
                tiles.forEach { (key, pixels) ->
                    require(pixels.size == tileSize * tileSize) { "Tile $key has invalid pixel capacity" }
                    val tileLeft = key.column * tileSize
                    val tileTop = key.row * tileSize
                    require(tileLeft in 0 until logicalWidth && tileTop in 0 until logicalHeight) {
                        "Tile $key is outside the logical surface"
                    }
                    val buffer = Argb8888TileBuffer(if (copyTiles) pixels.copyOf() else pixels)
                    val nonTransparent = buffer.nonTransparentPixelCount()
                    if (nonTransparent > 0) {
                        val restoredGeneration = tileGenerations[key]?.also { id ->
                            require(id in 0L..MAX_RESTORED_GENERATION) { "Tile $key has an invalid generation" }
                            generationIds.updateAndGet { current -> maxOf(current, id) }
                        } ?: generationIds.incrementAndGet()
                        surface.generations[key] = PixelTileGeneration(
                            id = restoredGeneration,
                            pixels = buffer,
                            nonTransparentPixelCount = nonTransparent,
                        )
                    }
                }
                surface.revisionValue = revision
            }
            surface.trackPublished()
            return surface
        }

        fun restoreF16(
            logicalWidth: Int,
            logicalHeight: Int,
            tileSize: Int,
            surfaceId: String,
            revision: Long,
            tiles: Map<PixelTileKey, LongArray>,
            tileGenerations: Map<PixelTileKey, Long> = emptyMap(),
            copyTiles: Boolean = true,
        ): PixelTileSurface {
            require(revision >= 0L) { "revision must not be negative" }
            val surface = PixelTileSurface(
                logicalWidth,
                logicalHeight,
                tileSize,
                surfaceId,
                PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16,
            )
            synchronized(surface.monitor) {
                tiles.forEach { (key, pixels) ->
                    require(pixels.size == tileSize * tileSize) { "Tile $key has invalid pixel capacity" }
                    val tileLeft = key.column * tileSize
                    val tileTop = key.row * tileSize
                    require(tileLeft in 0 until logicalWidth && tileTop in 0 until logicalHeight) {
                        "Tile $key is outside the logical surface"
                    }
                    val buffer = RgbaF16TileBuffer(if (copyTiles) pixels.copyOf() else pixels)
                    val nonTransparent = buffer.nonTransparentPixelCount()
                    if (nonTransparent > 0) {
                        val restoredGeneration = tileGenerations[key]?.also { id ->
                            require(id in 0L..MAX_RESTORED_GENERATION) { "Tile $key has an invalid generation" }
                            generationIds.updateAndGet { current -> maxOf(current, id) }
                        } ?: generationIds.incrementAndGet()
                        surface.generations[key] = PixelTileGeneration(
                            id = restoredGeneration,
                            pixels = buffer,
                            nonTransparentPixelCount = nonTransparent,
                        )
                    }
                }
                surface.revisionValue = revision
            }
            surface.trackPublished()
            return surface
        }
    }
}

data class WorkingPixelTile(
    val before: PixelTileGeneration?,
    val pixels: PixelTileBuffer,
    var dirtyRect: PixelRect? = null,
    var mutationVersion: Long = 0L,
    var previewVersion: Long = -1L,
    var cachedPreviewGeneration: PixelTileGeneration? = null,
    /** The reused preview copy of [pixels], and the tile-local area written since it was last refreshed. */
    var previewBuffer: PixelTileBuffer? = null,
    var previewDirtyRect: PixelRect? = null,
    /** Set when [pixels] are these published ones, shared with other tiles: they are copied before anything writes to them. */
    val shared: TilePixels? = null,
    /** Every pixel is written anew: [pixels] did not start as a copy of [before]'s. */
    val overwritten: Boolean = false,
) {
    /** [previewBuffer] brought up to date: a full copy the first time, then only [previewDirtyRect]. */
    fun refreshedPreviewBuffer(tileSize: Int): PixelTileBuffer {
        val target = previewBuffer ?: return pixels.copyBuffer().also { previewBuffer = it }
        previewDirtyRect?.let { pixels.copyRectInto(target, it, tileSize) }
        return target
    }
}

/** Ownership-transferred active-stroke pixels. [pixels] must not be mutated after publication. */
data class FrozenRgba8Tile(
    val key: PixelTileKey,
    val dirtyRect: PixelRect,
    val pixels: IntArray,
    val nonTransparentPixelCount: Int,
)

/** Mutable working set for one [PixelTileSurface] transaction. */
class PixelTileWriteTransaction constructor(
    private val surface: PixelTileSurface,
    val id: Long,
    val label: String,
) : AutoCloseable {
    val workingTiles = linkedMapOf<PixelTileKey, WorkingPixelTile>()
    private var state = State.ACTIVE
    private var mutationVersion = 0L
    private var previewVersion = -1L
    private var cachedPreview: PixelTileSurfaceSnapshot? = null

    val touchedTileCount: Int get() = workingTiles.size
    val workingByteSize: Long
        get() = workingTiles.values.count { it.shared == null }.toLong() * surface.tileSize * surface.tileSize * surface.pixelFormat.bytesPerPixel

    /** Freezes this gesture-local transaction and transfers ownership of its RGBA8 tile arrays. */
    fun freezeRgba8WorkingTiles(): List<FrozenRgba8Tile> {
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        requireActive()
        val frozen = workingTiles.map { (key, working) ->
            FrozenRgba8Tile(
                key = key,
                dirtyRect = working.dirtyRect ?: surface.fullTileRect(),
                pixels = (working.pixels as Argb8888TileBuffer).values.let { if (working.shared == null) it else it.copyOf() },
                nonTransparentPixelCount = working.cachedPreviewGeneration?.nonTransparentPixelCount
                    ?: working.pixels.nonTransparentPixelCount(),
            )
        }
        surface.cancel(this)
        return frozen
    }

    fun pixelAt(x: Int, y: Int): Int {
        surface.requireLogicalCoordinate(x, y)
        requireActive()
        val key = surface.keyFor(x, y)
        return workingTiles[key]?.pixels?.premultipliedArgbAt(surface.localIndex(x, y))
            ?: surface.publishedTile(key)?.pixels?.premultipliedArgbAt(surface.localIndex(x, y))
            ?: 0
    }

    fun linearPixelAt(x: Int, y: Int): LinearRgba {
        surface.requireLogicalCoordinate(x, y)
        requireActive()
        val key = surface.keyFor(x, y)
        return workingTiles[key]?.pixels?.premultipliedLinearAt(surface.localIndex(x, y))
            ?: surface.publishedTile(key)?.pixels?.premultipliedLinearAt(surface.localIndex(x, y))
            ?: LinearRgba(0f, 0f, 0f, 0f)
    }

    fun setPixel(x: Int, y: Int, premultipliedArgb: Int) {
        surface.requireLogicalCoordinate(x, y)
        requireActive()
        val key = surface.keyFor(x, y)
        val tile = writableTile(key)
        val index = surface.localIndex(x, y)
        when (val pixels = tile.pixels) {
            is Argb8888TileBuffer -> pixels.values[index] = premultipliedArgb
            is RgbaF16TileBuffer -> pixels.values[index] = PackedRgbaF16.fromPremultipliedArgb8888(premultipliedArgb)
        }
        val localX = x % surface.tileSize
        val localY = y % surface.tileSize
        markDirty(tile, PixelRect(localX, localY, localX + 1, localY + 1))
    }

    fun setLinearPixel(x: Int, y: Int, straightLinearColor: LinearRgba) {
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16) {
            "Linear pixel writes require an F16 surface"
        }
        surface.requireLogicalCoordinate(x, y)
        requireActive()
        val tile = writableTile(surface.keyFor(x, y))
        (tile.pixels as RgbaF16TileBuffer).values[surface.localIndex(x, y)] =
            PackedRgbaF16.packStraight(straightLinearColor)
        val localX = x % surface.tileSize
        val localY = y % surface.tileSize
        markDirty(tile, PixelRect(localX, localY, localX + 1, localY + 1))
    }

    /**
     * Copies the transaction's current pixels for [source] without publishing partial edits.
     * Working tile generations win over the immutable surface snapshot, allowing a tool to sample
     * pigment deposited earlier in the same gesture.
     */
    fun copyPremultipliedPixels(source: PixelRect): IntArray {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "ARGB copy requires an RGBA8 surface" }
        val logicalBounds = PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight)
        require(source == source.intersect(logicalBounds) && !source.isEmpty) {
            "Source rectangle must be inside the surface"
        }
        val output = IntArray(Math.multiplyExact(source.width, source.height))
        val firstColumn = source.left / surface.tileSize
        val lastColumn = (source.right - 1) / surface.tileSize
        val firstRow = source.top / surface.tileSize
        val lastRow = (source.bottom - 1) / surface.tileSize
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val key = PixelTileKey(column, row)
            val pixels = (workingTiles[key]?.pixels ?: surface.publishedTile(key)?.pixels ?: continue) as Argb8888TileBuffer
            val tileLeft = column * surface.tileSize
            val tileTop = row * surface.tileSize
            val overlap = PixelRect(
                tileLeft,
                tileTop,
                minOf(tileLeft + surface.tileSize, surface.logicalWidth),
                minOf(tileTop + surface.tileSize, surface.logicalHeight),
            ).intersect(source)
            for (y in overlap.top until overlap.bottom) {
                val tileOffset = (y - tileTop) * surface.tileSize + overlap.left - tileLeft
                val outputOffset = (y - source.top) * source.width + overlap.left - source.left
                pixels.values.copyInto(output, outputOffset, tileOffset, tileOffset + overlap.width)
            }
        }
        return output
    }

    fun copyPremultipliedPixels(source: PixelRect, output: IntArray) {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        require(source == source.intersect(PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight)) && !source.isEmpty)
        require(output.size >= source.width * source.height)
        output.fill(0, 0, source.width * source.height)
        val firstColumn = source.left / surface.tileSize
        val lastColumn = (source.right - 1) / surface.tileSize
        val firstRow = source.top / surface.tileSize
        val lastRow = (source.bottom - 1) / surface.tileSize
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val key = PixelTileKey(column, row)
            val pixels = (workingTiles[key]?.pixels ?: surface.publishedTile(key)?.pixels ?: continue) as Argb8888TileBuffer
            val tileLeft = column * surface.tileSize
            val tileTop = row * surface.tileSize
            val overlap = PixelRect(
                tileLeft, tileTop,
                minOf(tileLeft + surface.tileSize, surface.logicalWidth),
                minOf(tileTop + surface.tileSize, surface.logicalHeight),
            ).intersect(source)
            copyPixelRows(
                pixels.values, output,
                (overlap.top - tileTop) * surface.tileSize + overlap.left - tileLeft,
                (overlap.top - source.top) * source.width + overlap.left - source.left,
                overlap.width, overlap.height, surface.tileSize, source.width,
            )
        }
    }

    /** Replaces [destination] from a premultiplied row-major buffer using tile-row copies. */
    fun replacePremultipliedPixels(
        destination: PixelRect,
        pixels: IntArray,
        rowStride: Int = destination.width,
    ) {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "ARGB replacement requires an RGBA8 surface" }
        val logicalBounds = PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight)
        require(destination == destination.intersect(logicalBounds) && !destination.isEmpty) {
            "Destination rectangle must be inside the surface"
        }
        require(rowStride >= destination.width) { "Row stride is smaller than the destination width" }
        require(pixels.size >= (destination.height - 1) * rowStride + destination.width) {
            "Source buffer is too small for the destination"
        }
        val firstColumn = destination.left / surface.tileSize
        val lastColumn = (destination.right - 1) / surface.tileSize
        val firstRow = destination.top / surface.tileSize
        val lastRow = (destination.bottom - 1) / surface.tileSize
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val key = PixelTileKey(column, row)
            val tileLeft = column * surface.tileSize
            val tileTop = row * surface.tileSize
            val overlap = PixelRect(
                tileLeft,
                tileTop,
                minOf(tileLeft + surface.tileSize, surface.logicalWidth),
                minOf(tileTop + surface.tileSize, surface.logicalHeight),
            ).intersect(destination)
            val dirtyLocal = PixelRect(
                overlap.left - tileLeft,
                overlap.top - tileTop,
                overlap.right - tileLeft,
                overlap.bottom - tileTop,
            )
            editTile(key, dirtyLocal) { tilePixels, tileStride ->
                copyPixelRows(
                    pixels, tilePixels,
                    (overlap.top - destination.top) * rowStride + overlap.left - destination.left,
                    (overlap.top - tileTop) * tileStride + overlap.left - tileLeft,
                    overlap.width, overlap.height, rowStride, tileStride,
                )
            }
        }
    }

    /** Bounded immutable presentation state; never publishes or changes undo history. */
    fun previewSnapshot(shareWhenLarge: Boolean = false): PixelTileSurfaceSnapshot {
        requireActive()
        cachedPreview?.takeIf { previewVersion == mutationVersion }?.let { return it }
        return surface.preview(this, shareWhenLarge).also { preview ->
            cachedPreview = preview
            previewVersion = mutationVersion
        }
    }

    /**
     * Mutates a tile-local rectangle. The array is valid only during [block] and must not be
     * retained. Edge tiles still use a full fixed-size allocation; writes outside logical bounds
     * are rejected by the clipped rectangle.
     */
    fun editTile(
        key: PixelTileKey,
        dirtyLocalRect: PixelRect = surface.fullTileRect(),
        block: (pixels: IntArray, rowStride: Int) -> Unit,
    ) {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "Int tile editing requires an RGBA8 surface" }
        editTileBuffer(key, dirtyLocalRect) { buffer ->
            block((buffer as Argb8888TileBuffer).values, surface.tileSize)
        }
    }

    /** [editTile] for a tile whose every pixel is made anew: it starts empty, and what was there is not read. */
    fun overwriteTile(key: PixelTileKey, dirtyLocalRect: PixelRect, block: (pixels: IntArray, rowStride: Int) -> Unit) {
        startOver(key)
        editTile(key, dirtyLocalRect, block)
    }

    fun overwriteTileF16(key: PixelTileKey, dirtyLocalRect: PixelRect, block: (pixels: LongArray, rowStride: Int) -> Unit) {
        startOver(key)
        editTileF16(key, dirtyLocalRect, block)
    }

    private fun startOver(key: PixelTileKey) {
        requireActive()
        clippedToTile(key, surface.fullTileRect())
        workingTiles[key] = WorkingPixelTile(before = workingTiles[key]?.before ?: surface.publishedTile(key),
            pixels = emptyPixelTileBuffer(surface.pixelFormat, surface.tileSize * surface.tileSize), overwritten = true)
    }

    /**
     * [editTile] for several tiles as one step. With [together] [block] may run for several tiles
     * at the same time, each tile on one thread, so it may write only to the tile it is given.
     */
    fun editTiles(
        dirtyLocalRects: Map<PixelTileKey, PixelRect>,
        together: Boolean,
        block: (key: PixelTileKey, pixels: IntArray, rowStride: Int) -> Unit,
    ) {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) { "Int tile editing requires an RGBA8 surface" }
        val edits = dirtyLocalRects.map { (key, dirty) -> Triple(key, clippedToTile(key, dirty), writableTile(key)) }
        TileWorkers.forEach(edits, together) { (key, _, tile) -> block(key, (tile.pixels as Argb8888TileBuffer).values, surface.tileSize) }
        edits.forEach { (_, dirty, tile) -> markDirty(tile, dirty) }
    }

    fun editTileF16(
        key: PixelTileKey,
        dirtyLocalRect: PixelRect = surface.fullTileRect(),
        block: (pixels: LongArray, rowStride: Int) -> Unit,
    ) {
        requireActive()
        require(surface.pixelFormat == PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16) {
            "F16 tile editing requires a linear F16 surface"
        }
        editTileBuffer(key, dirtyLocalRect) { buffer ->
            block((buffer as RgbaF16TileBuffer).values, surface.tileSize)
        }
    }

    private fun editTileBuffer(
        key: PixelTileKey,
        dirtyLocalRect: PixelRect,
        block: (PixelTileBuffer) -> Unit,
    ) {
        val clippedDirty = clippedToTile(key, dirtyLocalRect)
        val tile = writableTile(key)
        block(tile.pixels)
        markDirty(tile, clippedDirty)
    }

    private fun clippedToTile(key: PixelTileKey, dirtyLocalRect: PixelRect): PixelRect {
        val logicalTileRect = PixelRect(
            left = key.column * surface.tileSize,
            top = key.row * surface.tileSize,
            right = (key.column + 1) * surface.tileSize,
            bottom = (key.row + 1) * surface.tileSize,
        ).intersect(PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))
        require(!logicalTileRect.isEmpty) { "Tile $key is outside the logical surface" }
        val validLocalRect = PixelRect(
            0,
            0,
            logicalTileRect.width,
            logicalTileRect.height,
        )
        val clippedDirty = dirtyLocalRect.intersect(validLocalRect)
        require(!clippedDirty.isEmpty) { "Dirty rectangle does not intersect tile $key" }
        return clippedDirty
    }

    fun commit(): PixelTileTransactionRecord {
        requireActive()
        return surface.commit(this)
    }

    fun cancel() {
        requireActive()
        surface.cancel(this)
    }

    override fun close() {
        if (state == State.ACTIVE) cancel()
    }

    fun markCommitted() {
        state = State.COMMITTED
        workingTiles.clear()
        cachedPreview = null
    }

    fun markCancelled() {
        state = State.CANCELLED
        workingTiles.clear()
        cachedPreview = null
    }

    /**
     * Makes [pixels] the whole of the tile at [key], without a copy: any number of tiles may hold
     * the same ones, so an area of one colour takes no more memory than one tile of it.
     */
    fun setSharedTile(key: PixelTileKey, pixels: TilePixels) {
        requireActive()
        require(pixels.format == surface.pixelFormat && pixels.pixelCount == surface.tileSize * surface.tileSize) { "Shared tile has another shape" }
        val rect = clippedToTile(key, surface.fullTileRect())
        val before = workingTiles[key]?.before ?: surface.publishedTile(key)
        val tile = WorkingPixelTile(before = before, pixels = pixels.buffer, shared = pixels)
        workingTiles[key] = tile
        markDirty(tile, rect)
    }

    private fun writableTile(key: PixelTileKey): WorkingPixelTile {
        val existing = workingTiles[key]
        if (existing != null && existing.shared == null) return existing
        if (existing != null) return WorkingPixelTile(before = existing.before, pixels = existing.pixels.copyBuffer(),
            dirtyRect = existing.dirtyRect).also { workingTiles[key] = it }
        val before = surface.publishedTile(key)
        return WorkingPixelTile(
            before = before,
            pixels = before?.pixels?.copyBuffer() ?: emptyPixelTileBuffer(surface.pixelFormat, surface.tileSize * surface.tileSize),
        ).also { workingTiles[key] = it }
    }

    private fun markDirty(tile: WorkingPixelTile, rect: PixelRect) {
        tile.dirtyRect = tile.dirtyRect?.union(rect) ?: rect
        tile.previewDirtyRect = tile.previewDirtyRect?.union(rect) ?: rect
        tile.mutationVersion++
        tile.cachedPreviewGeneration = null
        mutationVersion++
        cachedPreview = null
    }

    private fun requireActive() {
        check(state == State.ACTIVE) { "Write transaction is $state" }
    }

    private enum class State { ACTIVE, COMMITTED, CANCELLED }
}

/** Native Android bulk copy; the JVM reference preserves the identical scanline contract. */
private fun copyPixelRows(
    source: IntArray, destination: IntArray, sourceOffset: Int, destinationOffset: Int,
    width: Int, height: Int, sourceStride: Int, destinationStride: Int,
) {
    if (NativeRasterOps.copyPixelRows(source, destination, sourceOffset, destinationOffset,
            width, height, sourceStride, destinationStride)) return
    for (row in 0 until height) {
        val start = sourceOffset + row * sourceStride
        source.copyInto(destination, destinationOffset + row * destinationStride, start, start + width)
    }
}

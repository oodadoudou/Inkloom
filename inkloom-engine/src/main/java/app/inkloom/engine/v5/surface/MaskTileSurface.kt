package app.inkloom.engine.v5.surface

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class MaskComposeMode { REPLACE, ADD, SUBTRACT, INTERSECT }

data class MaskTileInfo(
    val key: PixelTileKey,
    val generation: Long,
    val nonZeroAlphaCount: Int,
)

data class MaskTileDeltaInfo(
    val key: PixelTileKey,
    val dirtyLocalRect: PixelRect,
    val beforeGeneration: Long?,
    val afterGeneration: Long?,
)

data class MaskTileGeneration(
    val id: Long,
    val alpha: ByteArray,
    val nonZeroAlphaCount: Int,
)

data class MaskTileDelta(
    val key: PixelTileKey,
    val dirtyLocalRect: PixelRect,
    val before: MaskTileGeneration?,
    val after: MaskTileGeneration?,
    val tileCapacity: Int,
)

/**
 * One shared, read-only alpha array per tile size and value, for every tile that holds one alpha
 * everywhere (padding included). A page-wide selection is then stored by its edge tiles only: a
 * fully selected tile costs a reference, not [tileSize]² bytes, in the surface, its copies and
 * every undo snapshot. Published tile arrays are never written, so sharing them is safe.
 */
object UniformMaskTiles {
    private val arrays = ConcurrentHashMap<Int, ByteArray>()

    fun of(tileSize: Int, alpha: Int): ByteArray {
        require(alpha in 0..255)
        return arrays.getOrPut(tileSize * 256 + alpha) { ByteArray(tileSize * tileSize) { alpha.toByte() } }
    }

    /** The alpha of a shared uniform array, or -1 for any other array. */
    fun alphaOf(array: ByteArray, tileSize: Int): Int {
        if (array.size != tileSize * tileSize || array.isEmpty()) return -1
        val alpha = array[0].toInt() and 0xff
        return if (arrays[tileSize * 256 + alpha] === array) alpha else -1
    }

    /** The one alpha [array] holds everywhere, or -1; reads the whole array only when it is uniform. */
    fun scan(array: ByteArray, tileSize: Int): Int {
        alphaOf(array, tileSize).let { if (it >= 0) return it }
        if (array.isEmpty()) return -1
        val first = array[0]
        for (index in 1 until array.size) if (array[index] != first) return -1
        return first.toInt() and 0xff
    }
}

/** Immutable document-coordinate alpha. Missing tiles resolve to [defaultAlpha]. */
class MaskTileSurfaceSnapshot constructor(
    val surfaceId: String,
    val logicalWidth: Int,
    val logicalHeight: Int,
    val tileSize: Int,
    val revision: Long,
    val defaultAlpha: Int,
    private val tiles: Map<PixelTileKey, MaskTileGeneration>,
) {
    private val thresholdCache = mutableMapOf<Int, MaskTileSurfaceSnapshot>()

    /** Display-only mask expression. The source mask and its editable alpha stay unchanged. */
    fun thresholded(cutoff: Int): MaskTileSurfaceSnapshot = synchronized(thresholdCache) {
        require(cutoff in 0..255)
        thresholdCache[cutoff]?.let { return@synchronized it }
        fun expressed(alpha: Int): Int = if (alpha > 0 && alpha >= cutoff) 255 else 0
        val default = expressed(defaultAlpha)
        val mapped = tiles.mapNotNull { (key, tile) ->
            val uniform = UniformMaskTiles.alphaOf(tile.alpha, tileSize)
            val alpha = if (uniform >= 0) UniformMaskTiles.of(tileSize, expressed(uniform))
                else ByteArray(tile.alpha.size) { index -> expressed(tile.alpha[index].toInt() and 0xff).toByte() }
            if (alpha.all { (it.toInt() and 0xff) == default }) null
            else key to MaskTileGeneration(tile.id, alpha, alpha.count { it.toInt() != 0 })
        }.toMap()
        MaskTileSurfaceSnapshot("$surfaceId:threshold:$cutoff", logicalWidth, logicalHeight,
            tileSize, revision, default, mapped).also { thresholdCache[cutoff] = it }
    }

    /** Internal immutable generation lookup used by frame-time caches. */
    fun generationAt(key: PixelTileKey): Long? = tiles[key]?.id

    /** Adds to [into] this mask's tiles whose generation differs from [before]'s, a view of the same surface. */
    fun collectChangesSince(before: MaskTileSurfaceSnapshot, into: MutableSet<PixelTileKey>) {
        if (before === this || before.tiles === tiles) return
        tiles.forEach { (key, tile) ->
            val old = before.tiles[key]
            if (old !== tile && old?.id != tile.id) into += key
        }
        before.tiles.keys.forEach { key -> if (key !in tiles) into += key }
    }

    val isEmpty: Boolean get() = defaultAlpha == 0 && tiles.isEmpty()
    val tileCount: Int get() = tiles.size
    /** Bytes of the tiles with their own alpha; shared uniform tiles hold none. */
    val retainedByteSize: Long get() = tiles.values.count { UniformMaskTiles.alphaOf(it.alpha, tileSize) < 0 }.toLong() * tileSize * tileSize
    val tileInfo: List<MaskTileInfo> get() = tiles.map { (key, tile) ->
        MaskTileInfo(key, tile.id, tile.nonZeroAlphaCount)
    }

    fun alphaAt(x: Int, y: Int): Int {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return 0
        val key = PixelTileKey(x / tileSize, y / tileSize)
        return tiles[key]?.alpha?.get((y % tileSize) * tileSize + x % tileSize)?.toInt()?.and(0xff) ?: defaultAlpha
    }

    fun copyTileAlpha(key: PixelTileKey): ByteArray? = tiles[key]?.alpha?.copyOf()

    /** The published alpha of [key] without a copy, or null for a missing tile. Read-only: never write into it. */
    fun tileAlpha(key: PixelTileKey): ByteArray? = tiles[key]?.alpha

    /** The one alpha [key] holds everywhere ([defaultAlpha] for a missing tile), or -1 when it varies. */
    fun uniformAlphaAt(key: PixelTileKey): Int = tiles[key]?.let { UniformMaskTiles.alphaOf(it.alpha, tileSize) } ?: defaultAlpha

    /**
     * Exact non-zero bounds without materializing the logical page. An implicit non-zero default
     * necessarily covers the page edge even when explicit tiles punch holes into the interior.
     */
    fun nonZeroBounds(): PixelRect? {
        if (defaultAlpha > 0) return PixelRect(0, 0, logicalWidth, logicalHeight)
        var left = logicalWidth
        var top = logicalHeight
        var right = 0
        var bottom = 0
        var found = false
        tiles.forEach { (key, generation) ->
            if (generation.nonZeroAlphaCount == 0) return@forEach
            val tileLeft = key.column * tileSize
            val tileTop = key.row * tileSize
            val tileRight = minOf(tileLeft + tileSize, logicalWidth)
            val tileBottom = minOf(tileTop + tileSize, logicalHeight)
            if (UniformMaskTiles.alphaOf(generation.alpha, tileSize) > 0) {
                left = minOf(left, tileLeft); top = minOf(top, tileTop)
                right = maxOf(right, tileRight); bottom = maxOf(bottom, tileBottom)
                found = true
                return@forEach
            }
            for (y in tileTop until tileBottom) {
                val rowOffset = (y - tileTop) * tileSize
                for (x in tileLeft until tileRight) {
                    if (generation.alpha[rowOffset + x - tileLeft].toInt().and(0xff) == 0) continue
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x + 1)
                    bottom = maxOf(bottom, y + 1)
                    found = true
                }
            }
        }
        return if (found) PixelRect(left, top, right, bottom) else null
    }

    fun copyAlpha(source: PixelRect): ByteArray {
        requireInside(source, logicalWidth, logicalHeight)
        val output = ByteArray(Math.multiplyExact(source.width, source.height)) { defaultAlpha.toByte() }
        copyAlpha(source, output, destinationOffset = 0, destinationRowStride = source.width)
        return output
    }

    /** Copies a bounded ROI into caller-owned scratch storage to keep frame loops allocation-free. */
    fun copyAlpha(
        source: PixelRect,
        output: ByteArray,
        destinationOffset: Int,
        destinationRowStride: Int,
    ) {
        requireInside(source, logicalWidth, logicalHeight)
        require(destinationOffset >= 0)
        require(destinationRowStride >= source.width)
        val required = if (source.isEmpty) destinationOffset else
            destinationOffset + (source.height - 1) * destinationRowStride + source.width
        require(required <= output.size) { "Destination alpha buffer is too small" }
        for (y in 0 until source.height) {
            output.fill(
                defaultAlpha.toByte(),
                destinationOffset + y * destinationRowStride,
                destinationOffset + y * destinationRowStride + source.width,
            )
        }
        if (source.isEmpty) return
        val firstColumn = source.left / tileSize
        val lastColumn = (source.right - 1) / tileSize
        val firstRow = source.top / tileSize
        val lastRow = (source.bottom - 1) / tileSize
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val alpha = tiles[PixelTileKey(column, row)]?.alpha ?: continue
            val tileLeft = column * tileSize
            val tileTop = row * tileSize
            val overlap = logicalTileRect(column, row, tileSize, logicalWidth, logicalHeight).intersect(source)
            for (y in overlap.top until overlap.bottom) {
                val sourceOffset = (y - tileTop) * tileSize + overlap.left - tileLeft
                val rowOffset = destinationOffset + (y - source.top) * destinationRowStride + overlap.left - source.left
                alpha.copyInto(output, rowOffset, sourceOffset, sourceOffset + overlap.width)
            }
        }
    }
}

/**
 * Authoritative sparse one-byte alpha surface for document selections and masks.
 *
 * Published generations are immutable. One transaction clones only the tiles it writes and
 * publishes all changed generations atomically. An 8K empty selection therefore allocates no
 * page-sized pixel plane, and dirty-ROI consumers can sample a bounded rectangle directly.
 */
class MaskTileSurface(
    val logicalWidth: Int,
    val logicalHeight: Int,
    val tileSize: Int = DEFAULT_TILE_SIZE,
    val surfaceId: String = UUID.randomUUID().toString(),
    initialDefaultAlpha: Int = 0,
) {
    init {
        require(logicalWidth > 0) { "logicalWidth must be positive" }
        require(logicalHeight > 0) { "logicalHeight must be positive" }
        require(tileSize in SUPPORTED_TILE_SIZES) { "Unsupported mask tile size: $tileSize" }
        require(initialDefaultAlpha in 0..255) { "initialDefaultAlpha must be 0..255" }
    }

    private val monitor = Any()
    private val generations = linkedMapOf<PixelTileKey, MaskTileGeneration>()
    private var activeTransactionId: Long? = null
    private var revisionValue = 0L
    private var previewRevisionValue = 0L
    private var defaultAlphaValue = initialDefaultAlpha

    val revision: Long get() = synchronized(monitor) { revisionValue }
    val tileCount: Int get() = synchronized(monitor) { generations.size }
    /** Bytes of the tiles with their own alpha; shared uniform tiles hold none. */
    val retainedByteSize: Long get() = synchronized(monitor) {
        generations.values.count { UniformMaskTiles.alphaOf(it.alpha, tileSize) < 0 }.toLong() * tileSize * tileSize
    }
    val defaultAlpha: Int get() = synchronized(monitor) { defaultAlphaValue }
    val isEmpty: Boolean get() = synchronized(monitor) { defaultAlphaValue == 0 && generations.isEmpty() }

    fun alphaAt(x: Int, y: Int): Int = synchronized(monitor) {
        if (x !in 0 until logicalWidth || y !in 0 until logicalHeight) return@synchronized 0
        generations[keyFor(x, y)]?.alpha?.get(localIndex(x, y))?.toInt()?.and(0xff) ?: defaultAlphaValue
    }

    fun snapshot(): MaskTileSurfaceSnapshot = synchronized(monitor) {
        MaskTileSurfaceSnapshot(
            surfaceId,
            logicalWidth,
            logicalHeight,
            tileSize,
            revisionValue,
            defaultAlphaValue,
            generations.toMap(),
        )
    }

    fun beginWrite(label: String): MaskTileWriteTransaction {
        require(label.isNotBlank()) { "A mask transaction needs a diagnostic label" }
        return synchronized(monitor) {
            check(activeTransactionId == null) { "Only one mask write transaction may be active" }
            val id = transactionIds.incrementAndGet()
            activeTransactionId = id
            MaskTileWriteTransaction(this, id, label)
        }
    }

    fun apply(record: MaskTileTransactionRecord, direction: HistoryDirection) {
        record.requireOpen()
        require(record.surfaceId == surfaceId) { "Transaction belongs to another mask surface" }
        synchronized(monitor) {
            check(activeTransactionId == null) { "Cannot apply mask history while a write is active" }
            val deltas = record.deltas()
            val expectedDefault = if (direction == HistoryDirection.UNDO) record.afterDefaultAlpha else record.beforeDefaultAlpha
            check(defaultAlphaValue == expectedDefault) { "Mask default alpha changed after this transaction" }
            deltas.forEach { delta ->
                val expected = if (direction == HistoryDirection.UNDO) delta.after else delta.before
                check(generations[delta.key]?.id == expected?.id) { "Mask tile ${delta.key} changed after this transaction" }
            }
            deltas.forEach { delta ->
                val generation = if (direction == HistoryDirection.UNDO) delta.before else delta.after
                if (generation == null) generations.remove(delta.key) else generations[delta.key] = generation
            }
            defaultAlphaValue = if (direction == HistoryDirection.UNDO) record.beforeDefaultAlpha else record.afterDefaultAlpha
            if (deltas.isNotEmpty() || record.beforeDefaultAlpha != record.afterDefaultAlpha) revisionValue++
        }
    }

    fun publishedTile(key: PixelTileKey): MaskTileGeneration? = synchronized(monitor) { generations[key] }
    fun publishedKeys(): Set<PixelTileKey> = synchronized(monitor) { generations.keys.toSet() }
    fun publishedDefaultAlpha(): Int = synchronized(monitor) { defaultAlphaValue }

    fun preview(transaction: MaskTileWriteTransaction): MaskTileSurfaceSnapshot = synchronized(monitor) {
        requireActive(transaction)
        val previewRevision = --previewRevisionValue
        val previewTiles = generations.toMutableMap()
        transaction.workingTiles.forEach { (key, working) ->
            val uniform = UniformMaskTiles.scan(working.alpha, tileSize)
            if (uniform == transaction.workingDefaultAlpha) previewTiles.remove(key) else {
                val cached = working.previewGeneration?.takeIf { working.previewVersion == working.contentVersion }
                // A shared array is never written, so the preview may hold it as it is.
                val alpha = if (uniform >= 0) UniformMaskTiles.of(tileSize, uniform) else if (working.shared) working.alpha else working.alpha.copyOf()
                val generation = cached ?: MaskTileGeneration(previewRevision, alpha,
                    if (uniform >= 0) (if (uniform == 0) 0 else alpha.size) else alpha.count { it.toInt() != 0 }).also {
                    working.previewGeneration = it
                    working.previewVersion = working.contentVersion
                }
                previewTiles[key] = generation
            }
        }
        MaskTileSurfaceSnapshot(
            surfaceId,
            logicalWidth,
            logicalHeight,
            tileSize,
            previewRevision,
            transaction.workingDefaultAlpha,
            previewTiles,
        )
    }

    fun commit(transaction: MaskTileWriteTransaction): MaskTileTransactionRecord = synchronized(monitor) {
        requireActive(transaction)
        val afterDefaultAlpha = transaction.workingDefaultAlpha
        val deltas = transaction.workingTiles.mapNotNull { (key, working) ->
            val before = working.before
            val uniform = UniformMaskTiles.scan(working.alpha, tileSize)
            val equalsBefore = before != null && (before.alpha === working.alpha ||
                (uniform >= 0 && UniformMaskTiles.scan(before.alpha, tileSize) == uniform) || before.alpha.contentEquals(working.alpha))
            val equalsAfterDefault = uniform == afterDefaultAlpha
            if (equalsBefore && !equalsAfterDefault) return@mapNotNull null
            if (before == null && equalsAfterDefault) return@mapNotNull null
            // A tile with one alpha everywhere is stored as the shared array for that alpha.
            val alpha = if (uniform >= 0) UniformMaskTiles.of(tileSize, uniform) else working.alpha
            val nonZero = if (uniform >= 0) (if (uniform == 0) 0 else alpha.size) else alpha.count { it.toInt() != 0 }
            val after = if (equalsAfterDefault) null else MaskTileGeneration(
                generationIds.incrementAndGet(),
                alpha,
                nonZero,
            )
            MaskTileDelta(key, working.dirtyRect ?: fullTileRect(), before, after, tileSize * tileSize)
        }
        deltas.forEach { delta ->
            if (delta.after == null) generations.remove(delta.key) else generations[delta.key] = delta.after
        }
        val beforeDefaultAlpha = defaultAlphaValue
        defaultAlphaValue = afterDefaultAlpha
        activeTransactionId = null
        transaction.markCommitted()
        if (deltas.isNotEmpty() || beforeDefaultAlpha != afterDefaultAlpha) revisionValue++
        MaskTileTransactionRecord(
            surfaceId,
            transaction.id,
            transaction.label,
            beforeDefaultAlpha,
            afterDefaultAlpha,
            deltas,
        )
    }

    fun cancel(transaction: MaskTileWriteTransaction) = synchronized(monitor) {
        requireActive(transaction)
        activeTransactionId = null
        transaction.markCancelled()
    }

    fun requireCoordinate(x: Int, y: Int) {
        require(x in 0 until logicalWidth && y in 0 until logicalHeight) {
            "Mask pixel ($x,$y) is outside ${logicalWidth}x$logicalHeight"
        }
    }

    fun keyFor(x: Int, y: Int) = PixelTileKey(x / tileSize, y / tileSize)
    fun localIndex(x: Int, y: Int) = (y % tileSize) * tileSize + x % tileSize
    fun fullTileRect() = PixelRect(0, 0, tileSize, tileSize)

    private fun requireActive(transaction: MaskTileWriteTransaction) {
        check(activeTransactionId == transaction.id) { "Mask write transaction is no longer active" }
    }

    enum class HistoryDirection { UNDO, REDO }

    companion object {
        const val DEFAULT_TILE_SIZE = 128
        /** Tiles of selections and of the masks made for them, so they compose tile for tile, sharing alpha. */
        const val SELECTION_TILE_SIZE = 256
        val SUPPORTED_TILE_SIZES: Set<Int> = setOf(64, 128, 256)
        private val transactionIds = AtomicLong(0L)
        private val generationIds = AtomicLong(0L)
    }
}

class MaskTileTransactionRecord constructor(
    val surfaceId: String,
    val transactionId: Long,
    val label: String,
    val beforeDefaultAlpha: Int,
    val afterDefaultAlpha: Int,
    deltas: List<MaskTileDelta>,
) : AutoCloseable {
    private var retainedDeltas = deltas
    val changedTileCount: Int = deltas.size
    val retainedByteSize: Long = deltas.sumOf { delta ->
        delta.tileCapacity.toLong() * ((if (delta.before == null) 0 else 1) + (if (delta.after == null) 0 else 1))
    }
    val deltaInfo: List<MaskTileDeltaInfo> = deltas.map { delta ->
        MaskTileDeltaInfo(delta.key, delta.dirtyLocalRect, delta.before?.id, delta.after?.id)
    }
    private var closed = false

    override fun close() = synchronized(this) {
        closed = true
        retainedDeltas = emptyList()
    }

    fun requireOpen() = check(!closed) { "Mask transaction record has been released" }
    fun deltas(): List<MaskTileDelta> = synchronized(this) { requireOpen(); retainedDeltas }
}

/** A tile being written. While [shared], [alpha] is a published or uniform array, read-only until first written. */
data class WorkingMaskTile(
    val before: MaskTileGeneration?,
    var alpha: ByteArray,
    var shared: Boolean = false,
    var dirtyRect: PixelRect? = null,
    var contentVersion: Long = 0,
    var previewVersion: Long = -1,
    var previewGeneration: MaskTileGeneration? = null,
)

class MaskTileWriteTransaction constructor(
    private val surface: MaskTileSurface,
    val id: Long,
    val label: String,
) : AutoCloseable {
    val workingTiles = linkedMapOf<PixelTileKey, WorkingMaskTile>()
    var workingDefaultAlpha: Int = surface.publishedDefaultAlpha()
        private set
    private var state = State.ACTIVE

    val touchedTileCount: Int get() = workingTiles.size
    /** Bytes of the tiles this transaction has its own copy of; shared ones hold none. */
    val workingByteSize: Long get() = workingTiles.values.count { !it.shared }.toLong() * surface.tileSize * surface.tileSize

    /** Immutable transaction preview for renderers; document truth remains unpublished. */
    fun previewSnapshot(): MaskTileSurfaceSnapshot { requireActive(); return surface.preview(this) }

    fun alphaAt(x: Int, y: Int): Int {
        surface.requireCoordinate(x, y)
        requireActive()
        return (workingTiles[surface.keyFor(x, y)]?.alpha?.get(surface.localIndex(x, y))
            ?: surface.publishedTile(surface.keyFor(x, y))?.alpha?.get(surface.localIndex(x, y))
            ?: workingDefaultAlpha.toByte()).toInt().and(0xff)
    }

    fun setAlpha(x: Int, y: Int, alpha: Int) {
        surface.requireCoordinate(x, y)
        require(alpha in 0..255) { "alpha must be 0..255" }
        requireActive()
        val tile = mutableTile(surface.keyFor(x, y))
        tile.alpha[surface.localIndex(x, y)] = alpha.toByte()
        markDirty(tile, PixelRect(x % surface.tileSize, y % surface.tileSize, x % surface.tileSize + 1, y % surface.tileSize + 1))
    }

    fun clear() = fill(0)

    /** Replaces the entire logical mask in O(number of explicit tiles), not O(canvas pixels). */
    fun fill(alpha: Int) {
        require(alpha in 0..255) { "alpha must be 0..255" }
        requireActive()
        val uniform = UniformMaskTiles.of(surface.tileSize, alpha)
        (surface.publishedKeys() + workingTiles.keys).forEach { key -> share(workingTile(key), uniform) }
        workingDefaultAlpha = alpha
    }

    /** Inverts the implicit default and only the explicit deviation tiles; a uniform tile stays shared. */
    fun invert() {
        requireActive()
        (surface.publishedKeys() + workingTiles.keys).forEach { key ->
            val tile = workingTile(key)
            val uniform = UniformMaskTiles.alphaOf(tile.alpha, surface.tileSize)
            if (uniform >= 0) share(tile, UniformMaskTiles.of(surface.tileSize, 255 - uniform)) else {
                val source = tile.alpha
                own(tile, ByteArray(source.size) { index -> (255 - source[index].toInt().and(0xff)).toByte() })
            }
        }
        workingDefaultAlpha = 255 - workingDefaultAlpha
    }

    fun replaceAlpha(destination: PixelRect, alpha: ByteArray, rowStride: Int = destination.width) {
        composeAlpha(destination, alpha, rowStride, MaskComposeMode.REPLACE)
    }

    /**
     * Composes a bounded row-major alpha buffer; no page-sized intermediate is created. A tile the
     * incoming alpha leaves as it is is not touched, and a whole tile that ends with one alpha is
     * stored as the shared array for it, so a page-wide producer holds only its edge tiles.
     */
    fun composeAlpha(
        destination: PixelRect,
        alpha: ByteArray,
        rowStride: Int = destination.width,
        mode: MaskComposeMode,
    ) {
        requireActive()
        requireInside(destination, surface.logicalWidth, surface.logicalHeight)
        if (destination.isEmpty) return
        require(rowStride >= destination.width) { "rowStride is smaller than destination width" }
        require(alpha.size >= (destination.height - 1) * rowStride + destination.width) { "Alpha buffer is too small" }
        val size = surface.tileSize
        val firstColumn = destination.left / size
        val lastColumn = (destination.right - 1) / size
        val firstRow = destination.top / size
        val lastRow = (destination.bottom - 1) / size
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val key = PixelTileKey(column, row)
            val tileLeft = column * size
            val tileTop = row * size
            val overlap = logicalTileRect(column, row, size, surface.logicalWidth, surface.logicalHeight).intersect(destination)
            var low = 255
            var high = 0
            for (y in overlap.top until overlap.bottom) {
                val start = (y - destination.top) * rowStride + overlap.left - destination.left
                for (index in start until start + overlap.width) {
                    val value = alpha[index].toInt() and 0xff
                    if (value < low) low = value
                    if (value > high) high = value
                }
                if (low == 0 && high == 255) break
            }
            if (high == 0 && (mode == MaskComposeMode.ADD || mode == MaskComposeMode.SUBTRACT)) continue
            if (low == 255 && mode == MaskComposeMode.INTERSECT) continue
            val whole = overlap.width == size && overlap.height == size
            if (whole && low == high) {
                val tile = workingTile(key)
                val target = UniformMaskTiles.alphaOf(tile.alpha, size)
                val result = when {
                    mode == MaskComposeMode.REPLACE -> low
                    target >= 0 -> compose(target, low, mode)
                    mode == MaskComposeMode.ADD && low == 255 -> 255
                    mode == MaskComposeMode.INTERSECT && low == 0 -> 0
                    mode == MaskComposeMode.SUBTRACT && low == 255 -> 0
                    else -> -1
                }
                if (result >= 0) { share(tile, UniformMaskTiles.of(size, result)); continue }
            }
            val dirty = PixelRect(overlap.left - tileLeft, overlap.top - tileTop, overlap.right - tileLeft, overlap.bottom - tileTop)
            editTile(key, dirty) { target, targetStride ->
                if (mode == MaskComposeMode.REPLACE) {
                    for (y in overlap.top until overlap.bottom) {
                        val sourceIndex = (y - destination.top) * rowStride + overlap.left - destination.left
                        val targetIndex = (y - tileTop) * targetStride + overlap.left - tileLeft
                        alpha.copyInto(target, targetIndex, sourceIndex, sourceIndex + overlap.width)
                    }
                    return@editTile
                }
                for (y in overlap.top until overlap.bottom) {
                    var sourceIndex = (y - destination.top) * rowStride + overlap.left - destination.left
                    var targetIndex = (y - tileTop) * targetStride + overlap.left - tileLeft
                    repeat(overlap.width) {
                        val sourceAlpha = alpha[sourceIndex++].toInt().and(0xff)
                        val destinationAlpha = target[targetIndex].toInt().and(0xff)
                        target[targetIndex++] = compose(destinationAlpha, sourceAlpha, mode).toByte()
                    }
                }
            }
            // A whole tile written over several calls (bands) is folded back to a shared array once it is one alpha.
            val tile = workingTiles.getValue(key)
            if (!tile.shared && tile.dirtyRect == surface.fullTileRect()) {
                val uniform = UniformMaskTiles.scan(tile.alpha, size)
                if (uniform >= 0) share(tile, UniformMaskTiles.of(size, uniform))
            }
        }
    }

    /**
     * Composes another sparse mask without expanding either logical surface into a page buffer.
     * Tiles whose result needs no pixels read (a uniform side, or a side that passes the other
     * through) share arrays instead of copying them, so replacing a selection keeps every tile it
     * does not change and an undo snapshot holds only the changed ones.
     */
    fun composeSurface(source: MaskTileSurfaceSnapshot, mode: MaskComposeMode) {
        requireActive()
        require(source.logicalWidth == surface.logicalWidth && source.logicalHeight == surface.logicalHeight) {
            "Mask surface geometry must match"
        }
        val destinationDefault = workingDefaultAlpha
        val resultDefault = compose(destinationDefault, source.defaultAlpha, mode)
        if (source.tileSize != surface.tileSize) {
            composeResampledSurface(source, mode, destinationDefault, resultDefault)
            return
        }
        val size = surface.tileSize
        val keys = linkedSetOf<PixelTileKey>().apply {
            addAll(surface.publishedKeys())
            addAll(workingTiles.keys)
            addAll(source.tileInfo.map(MaskTileInfo::key))
        }
        keys.forEach { key ->
            val sourceAlpha = source.tileAlpha(key)
            val sourceUniform = if (sourceAlpha == null) source.defaultAlpha else UniformMaskTiles.alphaOf(sourceAlpha, size)
            val existing = workingTiles[key]?.alpha ?: surface.publishedTile(key)?.alpha
            val targetUniform = if (existing == null) destinationDefault else UniformMaskTiles.alphaOf(existing, size)
            val add = mode == MaskComposeMode.ADD
            val subtract = mode == MaskComposeMode.SUBTRACT
            val intersect = mode == MaskComposeMode.INTERSECT
            // The source leaves a varying target as it is.
            if (targetUniform < 0 && ((sourceUniform == 0 && (add || subtract)) || (sourceUniform == 255 && intersect))) return@forEach
            val plain: ByteArray? = when {
                sourceUniform >= 0 && targetUniform >= 0 -> UniformMaskTiles.of(size, compose(targetUniform, sourceUniform, mode))
                mode == MaskComposeMode.REPLACE -> sourceAlpha
                sourceUniform == 255 && add -> UniformMaskTiles.of(size, 255)
                sourceUniform == 0 && intersect -> UniformMaskTiles.of(size, 0)
                sourceUniform == 255 && subtract -> UniformMaskTiles.of(size, 0)
                targetUniform == 0 && add -> sourceAlpha
                targetUniform == 255 && intersect -> sourceAlpha
                targetUniform == 0 && (subtract || intersect) -> UniformMaskTiles.of(size, 0)
                else -> null
            }
            val tile = workingTile(key)
            if (plain != null) { share(tile, plain); return@forEach }
            val result = ByteArray(size * size)
            for (index in result.indices) {
                result[index] = compose(
                    existing?.get(index)?.toInt()?.and(0xff) ?: destinationDefault,
                    sourceAlpha?.get(index)?.toInt()?.and(0xff) ?: source.defaultAlpha,
                    mode,
                ).toByte()
            }
            own(tile, result)
        }
        workingDefaultAlpha = resultDefault
    }

    /** Tile size is storage geometry, not document geometry. Selection producers are free to use
     * a different sparse granularity from the document-owned mask, so compose through document
     * coordinates whenever those granularities differ, a tile's area at a time. */
    private fun composeResampledSurface(
        source: MaskTileSurfaceSnapshot,
        mode: MaskComposeMode,
        destinationDefault: Int,
        resultDefault: Int,
    ) {
        val size = surface.tileSize
        val keys = linkedSetOf<PixelTileKey>().apply {
            addAll(surface.publishedKeys())
            addAll(workingTiles.keys)
            source.tileInfo.forEach { info ->
                val sourceBounds = logicalTileRect(
                    info.key.column,
                    info.key.row,
                    source.tileSize,
                    source.logicalWidth,
                    source.logicalHeight,
                )
                if (!sourceBounds.isEmpty) {
                    val firstColumn = sourceBounds.left / size
                    val lastColumn = (sourceBounds.right - 1) / size
                    val firstRow = sourceBounds.top / size
                    val lastRow = (sourceBounds.bottom - 1) / size
                    for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                        add(PixelTileKey(column, row))
                    }
                }
            }
        }
        keys.forEach { key ->
            val existing = workingTiles[key]?.alpha ?: surface.publishedTile(key)?.alpha
            val logical = logicalTileRect(key.column, key.row, size, surface.logicalWidth, surface.logicalHeight)
            val incoming = source.copyAlpha(logical)
            val result = ByteArray(size * size) { resultDefault.toByte() }
            for (y in 0 until logical.height) for (x in 0 until logical.width) {
                val index = y * size + x
                result[index] = compose(
                    existing?.get(index)?.toInt()?.and(0xff) ?: destinationDefault,
                    incoming[y * logical.width + x].toInt() and 0xff,
                    mode,
                ).toByte()
            }
            own(workingTile(key), result)
        }
        workingDefaultAlpha = resultDefault
    }

    fun copyAlpha(source: PixelRect): ByteArray {
        requireActive()
        requireInside(source, surface.logicalWidth, surface.logicalHeight)
        val output = ByteArray(Math.multiplyExact(source.width, source.height)) { workingDefaultAlpha.toByte() }
        if (source.isEmpty) return output
        val firstColumn = source.left / surface.tileSize
        val lastColumn = (source.right - 1) / surface.tileSize
        val firstRow = source.top / surface.tileSize
        val lastRow = (source.bottom - 1) / surface.tileSize
        for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
            val key = PixelTileKey(column, row)
            val tile = workingTiles[key]?.alpha ?: surface.publishedTile(key)?.alpha ?: continue
            val tileLeft = column * surface.tileSize
            val tileTop = row * surface.tileSize
            val overlap = logicalTileRect(column, row, surface.tileSize, surface.logicalWidth, surface.logicalHeight).intersect(source)
            for (y in overlap.top until overlap.bottom) {
                val tileOffset = (y - tileTop) * surface.tileSize + overlap.left - tileLeft
                val outputOffset = (y - source.top) * source.width + overlap.left - source.left
                tile.copyInto(output, outputOffset, tileOffset, tileOffset + overlap.width)
            }
        }
        return output
    }

    fun editTile(key: PixelTileKey, dirtyLocalRect: PixelRect = surface.fullTileRect(), block: (ByteArray, Int) -> Unit) {
        requireActive()
        val logical = logicalTileRect(key.column, key.row, surface.tileSize, surface.logicalWidth, surface.logicalHeight)
        require(!logical.isEmpty) { "Tile $key is outside the logical surface" }
        val clipped = dirtyLocalRect.intersect(PixelRect(0, 0, logical.width, logical.height))
        require(!clipped.isEmpty) { "Dirty rectangle does not intersect tile $key" }
        val tile = mutableTile(key)
        block(tile.alpha, surface.tileSize)
        markDirty(tile, clipped)
    }

    fun commit(): MaskTileTransactionRecord { requireActive(); return surface.commit(this) }
    fun cancel() { requireActive(); surface.cancel(this) }
    override fun close() { if (state == State.ACTIVE) cancel() }

    fun markCommitted() { state = State.COMMITTED; workingTiles.clear() }
    fun markCancelled() { state = State.CANCELLED; workingTiles.clear() }

    /** The tile being written, sharing its published (or default) alpha until something writes into it. */
    private fun workingTile(key: PixelTileKey): WorkingMaskTile = workingTiles.getOrPut(key) {
        val before = surface.publishedTile(key)
        WorkingMaskTile(before, before?.alpha ?: UniformMaskTiles.of(surface.tileSize, workingDefaultAlpha), shared = true)
    }

    /** The tile with its own alpha, copied from what it shared on first write. */
    private fun mutableTile(key: PixelTileKey): WorkingMaskTile = workingTile(key).also { tile ->
        if (tile.shared) { tile.alpha = tile.alpha.copyOf(); tile.shared = false }
    }

    private fun share(tile: WorkingMaskTile, alpha: ByteArray) {
        tile.alpha = alpha
        tile.shared = true
        markDirty(tile, surface.fullTileRect())
    }

    private fun own(tile: WorkingMaskTile, alpha: ByteArray) {
        tile.alpha = alpha
        tile.shared = false
        markDirty(tile, surface.fullTileRect())
    }

    private fun markDirty(tile: WorkingMaskTile, rect: PixelRect) {
        tile.contentVersion++
        tile.dirtyRect = tile.dirtyRect?.union(rect) ?: rect
    }

    private fun requireActive() = check(state == State.ACTIVE) { "Mask transaction is $state" }
    private enum class State { ACTIVE, COMMITTED, CANCELLED }
}

private fun compose(destination: Int, source: Int, mode: MaskComposeMode): Int = when (mode) {
    MaskComposeMode.REPLACE -> source
    MaskComposeMode.ADD -> source + ((destination * (255 - source) + 127) / 255)
    MaskComposeMode.SUBTRACT -> (destination * (255 - source) + 127) / 255
    MaskComposeMode.INTERSECT -> (destination * source + 127) / 255
}

private fun logicalTileRect(column: Int, row: Int, tileSize: Int, width: Int, height: Int): PixelRect {
    val left = column * tileSize
    val top = row * tileSize
    val right = minOf(left + tileSize, width).coerceAtLeast(left)
    val bottom = minOf(top + tileSize, height).coerceAtLeast(top)
    return PixelRect(left, top, right, bottom)
}

private fun requireInside(rect: PixelRect, width: Int, height: Int) {
    require(rect == rect.intersect(PixelRect(0, 0, width, height))) { "Mask rectangle is outside the logical surface" }
}

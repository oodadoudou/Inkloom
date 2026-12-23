package app.inkloom.engine.v5.surface

import java.io.File
import java.io.FileOutputStream
import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/** Where a tile's pixels are read back from once they have left memory. */
interface TileBacking {
    fun read(format: PixelTileFormat, pixelCount: Int): PixelTileBuffer

    /** The tile now depends on this copy. */
    fun retain() {}

    /** The tile is gone for good; nothing will read this copy again. */
    fun release() {}
}

/**
 * One tile's pixels, which may leave memory and come back.
 *
 * Published pixels never change, so a tile with a copy on disk ([backing]) can drop its buffer at
 * any time and read it back on the next use. A tile without one never drops it: it is first
 * written to the swap area, and only a written copy lets it go. Every generation that shows these
 * pixels (a layer, its undo record, a composite showing it as it is, the decode cache) holds this
 * object, so paging it out frees the memory for all of them at once.
 */
class TilePixels private constructor(
    val format: PixelTileFormat,
    val pixelCount: Int,
    @Volatile private var resident: PixelTileBuffer?,
    nonTransparentPixelCount: Int,
) {
    constructor(buffer: PixelTileBuffer, nonTransparentPixelCount: Int = buffer.nonTransparentPixelCount()) :
        this(buffer.format, buffer.size, buffer, nonTransparentPixelCount)

    val byteSize: Long = pixelCount.toLong() * format.bytesPerPixel

    @Volatile private var knownCount: Int = nonTransparentPixelCount

    /** Pixels that are not fully transparent; read from the pixels the first time for a tile opened on disk. */
    val nonTransparentPixelCount: Int
        get() = knownCount.takeIf { it >= 0 } ?: buffer.nonTransparentPixelCount().also { knownCount = it }

    /** The count if it is known without reading the pixels, else -1. */
    val knownNonTransparentPixelCount: Int get() = knownCount

    @Volatile private var opaque: Boolean? = null

    /**
     * Whether nothing below shows through anywhere. Told from what is known or in memory; pixels on
     * disk are read for it only with [read], else the answer is no.
     */
    fun isOpaque(read: Boolean): Boolean {
        opaque?.let { return it }
        if (knownCount in 0 until pixelCount) return false.also { opaque = it }
        val pixels = resident ?: if (read) buffer else return false
        return pixels.isOpaque().also { opaque = it }
    }

    @Volatile var backing: TileBacking? = null
        private set

    /** When the pixels were last read, on [TileResidency]'s clock. */
    @JvmField internal var lastUse: Long = TileResidency.clock

    /** Guarded by [TileResidency]. */
    internal var entry: TileResidency.Entry? = null

    /** The pixels, read back first if they had left memory. Must not be modified. */
    val buffer: PixelTileBuffer
        get() {
            lastUse = TileResidency.clock
            return resident ?: reload()
        }

    val isResident: Boolean get() = resident != null

    companion object {
        /**
         * A tile whose pixels are only on disk: nothing is read until they are used. Tiles kept
         * on disk are never empty, so it counts as painted until read.
         */
        fun onDisk(format: PixelTileFormat, pixelCount: Int, backing: TileBacking): TilePixels =
            TilePixels(format, pixelCount, null, -1).also { tile ->
                backing.retain()
                tile.backing = backing
                TileResidency.track(tile, trim = false)
            }
    }

    internal fun residentOrNull(): PixelTileBuffer? = resident

    private fun reload(): PixelTileBuffer {
        val read = synchronized(this) {
            resident?.let { return it }
            val read = checkNotNull(backing) { "Tile pixels left memory without a copy" }.read(format, pixelCount)
            require(read.format == format && read.size == pixelCount) { "A tile came back in another shape" }
            resident = read
            TileResidency.cameBack(this)
            read
        }
        // The caller holds the buffer it was given, even if this tile leaves memory again at once.
        TileResidency.trimIfOver()
        return read
    }

    /** Records a copy of these pixels on disk. False if there is one already; [backing] is then not kept. */
    fun attachBacking(backing: TileBacking): Boolean {
        TileResidency.track(this, trim = false)
        synchronized(this) {
            if (this.backing != null) return false
            backing.retain()
            this.backing = backing
            TileResidency.backed(this, backing)
        }
        return true
    }

    /** Drops the buffer if it can be read back. */
    internal fun pageOut(): Boolean = synchronized(this) {
        if (backing == null || resident == null) return false
        resident = null
        TileResidency.wentOut(this)
        true
    }
}

/**
 * Keeps the tiles in memory under a budget, paging out the least recently used ones.
 *
 * A tile with a copy on disk is dropped where the budget is found exceeded; a tile without one is
 * written to the swap area on a background thread first. Tiles of the [protect]ed surface (the
 * layer being painted) stay. Without [configure] nothing is ever swapped; tiles already on disk
 * still page out.
 */
object TileResidency {
    /** Advances with every tile that is made or read back, so recent use ranks after older use. */
    @JvmField @Volatile var clock: Long = 0L

    internal class Entry(tile: TilePixels, val bytes: Long, queue: ReferenceQueue<TilePixels>) :
        WeakReference<TilePixels>(tile, queue) {
        var resident = true
        var backing: TileBacking? = null
    }

    private val lock = Any()
    private val entries = Collections.newSetFromMap(IdentityHashMap<Entry, Boolean>())
    private val collected = ReferenceQueue<TilePixels>()
    private val residentBytes = AtomicLong()

    @Volatile var budgetBytes: Long = Runtime.getRuntime().maxMemory() / 2
    @Volatile private var swap: TileSwap? = null
    @Volatile private var protectedSurface: WeakReference<PixelTileSurface>? = null
    private val swapping = AtomicBoolean()
    private val swapper = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "tile-swap").apply { isDaemon = true }
    }

    /** Bytes of tracked tiles now in memory. */
    val residentByteCount: Long get() = residentBytes.get()

    /** Tiles followed, for tests and diagnostics. */
    val trackedTileCount: Int get() = synchronized(lock) { drain(); entries.size }

    @Volatile private var swapRoot: File? = null

    /**
     * The first time in a process, [swapDirectory] is emptied: nothing in it outlives the process
     * that wrote it. Later calls with the same directory only change the budget, so an activity
     * made again (rotation, theme) cannot delete swap files its tiles still need.
     */
    @Synchronized
    fun configure(swapDirectory: File, budgetBytes: Long) {
        this.budgetBytes = budgetBytes
        // One swap area per process: tiles already written keep the one they were written to.
        if (swapRoot != null) return
        swapDirectory.deleteRecursively()
        swap = TileSwap(File(swapDirectory, System.nanoTime().toString()))
        swapRoot = swapDirectory.absoluteFile
    }

    /** The surface whose tiles stay in memory, as long as they fit in half the budget. */
    fun protect(surface: PixelTileSurface?) {
        protectedSurface = surface?.let(::WeakReference)
    }

    fun track(tile: TilePixels, trim: Boolean = true) {
        synchronized(lock) {
            drain()
            if (tile.entry != null) return@synchronized
            val entry = Entry(tile, tile.byteSize, collected)
            entry.resident = tile.isResident
            entry.backing = tile.backing
            tile.entry = entry
            entries += entry
            if (entry.resident) residentBytes.addAndGet(entry.bytes)
        }
        clock++
        if (trim) trimIfOver()
    }

    internal fun backed(tile: TilePixels, backing: TileBacking) = synchronized(lock) { tile.entry?.backing = backing }

    internal fun cameBack(tile: TilePixels) {
        synchronized(lock) {
            val entry = tile.entry ?: return
            if (!entry.resident) { entry.resident = true; residentBytes.addAndGet(entry.bytes) }
        }
        clock++
    }

    internal fun wentOut(tile: TilePixels) = synchronized(lock) {
        val entry = tile.entry ?: return@synchronized
        if (entry.resident) { entry.resident = false; residentBytes.addAndGet(-entry.bytes) }
    }

    fun trimIfOver() {
        if (residentBytes.get() > budgetBytes) trim(budgetBytes * 3 / 4)
    }

    /**
     * Pages out tiles, least recently used first, until [targetBytes] are left. Tiles already on
     * disk go at once; the rest are written to the swap area in the background.
     */
    fun trim(targetBytes: Long = budgetBytes * 3 / 4) {
        if (residentBytes.get() <= targetBytes) return
        var waitingForSwap = false
        for (tile in candidates()) {
            if (residentBytes.get() <= targetBytes) break
            if (tile.backing == null) waitingForSwap = true else tile.pageOut()
        }
        if (waitingForSwap && residentBytes.get() > targetBytes) swapLater(targetBytes)
    }

    /**
     * For work that makes more tiles than memory holds: returns once those in memory are within the
     * budget again, waiting for the swap area to be written where they have no other copy.
     */
    fun makeRoom() {
        if (residentBytes.get() <= budgetBytes) return
        trim()
        if (residentBytes.get() > budgetBytes && swap != null) runCatching { swapper.submit {}.get() }
    }

    private val readers = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) { runnable ->
        Thread(runnable, "tile-read").apply { isDaemon = true }
    }

    /**
     * Reads [tiles] back from disk on several threads at once and returns when all are in. A
     * tile that cannot be read is left out; it fails again where it is used.
     */
    fun readAhead(tiles: Collection<TilePixels>) {
        val waiting = tiles.filterNot(TilePixels::isResident)
        if (waiting.isEmpty()) return
        if (waiting.size == 1) { runCatching { waiting.single().buffer }; return }
        waiting.map { tile -> readers.submit { tile.buffer } }.forEach { runCatching { it.get() } }
    }

    /** The system asks for memory: running low keeps half the budget, critical keeps only what cannot go. */
    fun onTrimMemory(level: Int) {
        when {
            level >= 15 /* TRIM_MEMORY_RUNNING_CRITICAL */ -> trim(0L)
            level >= 10 /* TRIM_MEMORY_RUNNING_LOW */ -> trim(budgetBytes / 2)
        }
    }

    /** Makes every swap write fail, as a full disk would; for tests. */
    @Volatile var failSwapWritesForTests: Boolean = false

    /** Waits for the swap writer; for tests. */
    fun awaitSwap() {
        swapper.submit {}.get()
    }

    private fun swapLater(targetBytes: Long) {
        val swap = swap ?: return
        if (!swapping.compareAndSet(false, true)) return
        swapper.execute {
            try {
                for (tile in candidates()) {
                    if (residentBytes.get() <= targetBytes) break
                    if (tile.backing == null) {
                        val pixels = tile.residentOrNull() ?: continue
                        // Only a copy that was written in full lets the tile go.
                        val copy = swap.write(pixels) ?: continue
                        if (!tile.attachBacking(copy)) copy.release()
                    }
                    tile.pageOut()
                }
            } finally {
                swapping.set(false)
            }
        }
    }

    /** Resident tiles, least recently used first, without the protected surface's. */
    private fun candidates(): List<TilePixels> {
        val tiles = synchronized(lock) {
            drain()
            entries.mapNotNull { entry -> if (entry.resident) entry.get() else null }
        }
        val kept = protectedTiles()
        clock++
        // Use times are read once: they change while sorting.
        return tiles.filter { it !in kept }.map { it to it.lastUse }.sortedBy { it.second }.map { it.first }
    }

    /**
     * Read without the surface's lock: a trim can run where another surface's lock is held. If
     * the layer is being written at that moment, this pass keeps nothing for it.
     */
    private fun protectedTiles(): Set<TilePixels> {
        val tiles = protectedSurface?.get()?.tilesForResidency() ?: return emptySet()
        val kept = Collections.newSetFromMap(IdentityHashMap<TilePixels, Boolean>())
        var bytes = 0L
        for (tile in tiles) {
            bytes += tile.byteSize
            if (bytes > budgetBytes / 2) return emptySet()
            kept += tile
        }
        return kept
    }

    private fun drain() {
        while (true) {
            val entry = collected.poll() as? Entry ?: return
            entries -= entry
            if (entry.resident) residentBytes.addAndGet(-entry.bytes)
            entry.backing?.release()
        }
    }
}

/** Swap files for tiles that have no other copy on disk. Each file is deleted with its tile. */
internal class TileSwap(private val directory: File) {
    private val names = AtomicLong()

    /** A copy of [pixels], or null if it could not be written whole. */
    fun write(pixels: PixelTileBuffer): TileBacking? {
        val file = File(directory, "${names.incrementAndGet()}.tile")
        return try {
            check(!TileResidency.failSwapWritesForTests) { "Swap writes fail for this test" }
            directory.mkdirs()
            val raw = TileBytes.encode(pixels)
            val crc = CRC32().apply { update(raw) }.value
            FileOutputStream(file).use { it.write(TileBytes.deflate(raw)) }
            SwapBacking(file, crc, raw.size)
        } catch (failure: Exception) {
            file.delete()
            null
        }
    }

    private class SwapBacking(private val file: File, private val crc: Long, private val rawBytes: Int) : TileBacking {
        override fun read(format: PixelTileFormat, pixelCount: Int): PixelTileBuffer {
            val raw = TileBytes.inflate(file.readBytes(), rawBytes)
            check(CRC32().apply { update(raw) }.value == crc) { "Swapped tile ${file.name} is damaged" }
            return TileBytes.decode(raw, format, pixelCount)
        }

        override fun release() {
            file.delete()
        }
    }
}

/** Little-endian tile bytes, as the tile archive stores them. */
object TileBytes {
    fun encode(pixels: PixelTileBuffer): ByteArray = when (pixels) {
        is Argb8888TileBuffer -> ByteArray(pixels.values.size * 4).also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(pixels.values)
        }
        is RgbaF16TileBuffer -> ByteArray(pixels.values.size * 8).also {
            ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer().put(pixels.values)
        }
    }

    fun decode(raw: ByteArray, format: PixelTileFormat, pixelCount: Int): PixelTileBuffer {
        require(raw.size == pixelCount * format.bytesPerPixel) { "Tile bytes do not fill a tile" }
        return when (format) {
            PixelTileFormat.PREMULTIPLIED_SRGB_8888 -> Argb8888TileBuffer(
                IntArray(pixelCount).also { ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(it) },
            )
            PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16 -> RgbaF16TileBuffer(
                LongArray(pixelCount).also { ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer().get(it) },
            )
        }
    }

    fun deflate(raw: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_SPEED)
        try {
            deflater.setInput(raw)
            deflater.finish()
            val output = java.io.ByteArrayOutputStream(raw.size / 4 + 64)
            val chunk = ByteArray(16 * 1024)
            while (!deflater.finished()) output.write(chunk, 0, deflater.deflate(chunk))
            return output.toByteArray()
        } finally {
            deflater.end()
        }
    }

    fun inflate(compressed: ByteArray, rawBytes: Int): ByteArray {
        val inflater = Inflater()
        try {
            inflater.setInput(compressed)
            val raw = ByteArray(rawBytes)
            var filled = 0
            while (filled < rawBytes) {
                val read = inflater.inflate(raw, filled, rawBytes - filled)
                if (read == 0) check(!inflater.needsInput() && !inflater.finished()) { "Tile bytes end early" }
                filled += read
            }
            check(inflater.finished() || inflater.remaining == 0) { "Tile bytes run on" }
            return raw
        } finally {
            inflater.end()
        }
    }
}

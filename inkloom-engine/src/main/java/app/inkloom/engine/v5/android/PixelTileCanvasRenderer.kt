package app.inkloom.engine.v5.android

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import java.util.LinkedHashMap
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Draws an immutable sparse surface projection without first materializing a page-sized bitmap.
 *
 * Android bitmaps are retained per immutable tile generation. A document transaction therefore
 * invalidates only the tiles whose generation changed, while pan/zoom merely changes their target
 * rectangles. This is the Android edge adapter for the V5 tile renderer; document truth remains in
 * [PixelTileSurfaceSnapshot].
 *
 * Between [beginFrame] and [endFrame] it draws for the screen: only the tiles in the visible window,
 * from bitmaps of a half, a quarter or an eighth of the resolution when the page is shown that much
 * smaller. What is visible then never needs more bitmaps than the screen has pixels for, however
 * large the page, and is not let go before the frame is done.
 */
class PixelTileCanvasRenderer(
    private val maximumCacheBytes: Long = DEFAULT_CACHE_BYTES,
) : AutoCloseable, PixelMemoryTrimmable {
    init {
        require(maximumCacheBytes > 0L) { "maximumCacheBytes must be positive" }
    }

    private data class CacheKey(
        val surfaceId: String,
        val pixelFormat: PixelTileFormat,
        val tileKey: PixelTileKey,
        /** The bitmap has one pixel for 2^level tile pixels each way. */
        val level: Int,
    )

    private class CachedTile(
        val bitmap: Bitmap,
        val generation: Long,
        /** Tile pixels to one bitmap pixel, each way. */
        val texel: Int = 1,
    ) {
        /** The last [frame] this was drawn in. */
        var frame = 0L
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

        fun close() {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private val cache = LinkedHashMap<CacheKey, CachedTile>(16, .75f, true)
    private val shaderPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { isAntiAlias = false }

    /** Pixel art: each source pixel shows as a hard square at any zoom instead of being smoothed. */
    var nearestNeighbor: Boolean = false
        @Synchronized set(value) { field = value; shaderPaint.isFilterBitmap = !value }
    private val shaderMatrix = Matrix()
    private var retainedBytes = 0L
    // Only conversion work is reused. Bitmap.createBitmap copies these pixels synchronously;
    // immutable cached bitmaps and document generations never retain this mutable array.
    private var conversionScratch = IntArray(0)
    // The frame being drawn for the screen: its number, what the window shows of the canvas, and how
    // many screen pixels one canvas unit takes.
    private var frame = 0L
    private var frameOpen = false
    private val frameWindow = RectF()
    private var frameScale = 0f
    private var levelNanos = 0L

    /** The last frame showed some tiles at another resolution than its zoom asks for: draw again to finish. */
    var refinementPending: Boolean = false
        private set

    private val memoryRegistration = PixelMemoryPressureCoordinator.register(this)

    override val memoryTrimPriority: Int get() = 10

    /** How many bytes of tile bitmaps are kept from frame to frame. */
    val cacheCapacityBytes: Long get() = maximumCacheBytes

    /**
     * The most bytes of tile bitmaps one frame can take for a surface of [surfaceBytes] on a screen of
     * [screenPixels], whatever the zoom: reduced bitmaps have at most two pixels to a screen pixel each way.
     */
    fun largestFrameBytes(surfaceBytes: Long, format: PixelTileFormat, screenPixels: Long): Long =
        if (nearestNeighbor || format != PixelTileFormat.PREMULTIPLIED_SRGB_8888) surfaceBytes
        else minOf(surfaceBytes, screenPixels * 4L * format.bytesPerPixel)

    val retainedBitmapByteSize: Long get() = retainedBytes
    val retainedConversionByteSize: Long get() = conversionScratch.size.toLong() * Int.SIZE_BYTES
    val retainedByteSize: Long get() = retainedBitmapByteSize + retainedConversionByteSize
    val retainedTileCount: Int get() = cache.size
    var lastCandidateTileCount: Int = 0
        private set
    var lastDrawnTileCount: Int = 0
        private set

    /**
     * Starts drawing a frame for the screen: [window] is what shows of the canvas, in the canvas's
     * own units, each [screenPixelsPerUnit] pixels on screen.
     */
    @Synchronized
    fun beginFrame(window: RectF, screenPixelsPerUnit: Float) {
        frame++
        frameOpen = true
        frameWindow.set(window)
        frameScale = screenPixelsPerUnit.takeIf { it.isFinite() && it > 0f } ?: 0f
        levelNanos = 0L
        refinementPending = false
    }

    @Synchronized
    fun endFrame() {
        frameOpen = false
        trimToBytes(maximumCacheBytes)
    }

    @Synchronized
    fun draw(
        canvas: Canvas,
        snapshot: PixelTileSurfaceSnapshot,
        destination: RectF,
    ) {
        lastCandidateTileCount = 0
        lastDrawnTileCount = 0
        if (destination.isEmpty || snapshot.tileCount == 0) return
        val clip = canvas.clipBounds
        val visibleDestination = RectF(destination).apply {
            if (!intersect(RectF(clip))) return
            if (frameOpen && !intersect(frameWindow)) return
        }
        val scaleX = destination.width() / snapshot.logicalWidth
        val scaleY = destination.height() / snapshot.logicalHeight
        if (!scaleX.isFinite() || !scaleY.isFinite() || scaleX <= 0f || scaleY <= 0f) return
        val visibleSource = PixelRect(
            left = floor((visibleDestination.left - destination.left) / scaleX).toInt().coerceIn(0, snapshot.logicalWidth),
            top = floor((visibleDestination.top - destination.top) / scaleY).toInt().coerceIn(0, snapshot.logicalHeight),
            right = ceil((visibleDestination.right - destination.left) / scaleX).toInt().coerceIn(0, snapshot.logicalWidth),
            bottom = ceil((visibleDestination.bottom - destination.top) / scaleY).toInt().coerceIn(0, snapshot.logicalHeight),
        )
        if (visibleSource.isEmpty) return
        val level = levelFor(snapshot, minOf(scaleX, scaleY))

        val firstColumn = visibleSource.left / snapshot.tileSize
        val lastColumn = (visibleSource.right - 1) / snapshot.tileSize
        val firstRow = visibleSource.top / snapshot.tileSize
        val lastRow = (visibleSource.bottom - 1) / snapshot.tileSize
        fun drawCandidate(key: PixelTileKey, generation: Long) {
            lastCandidateTileCount++
            val fullTile = tileBounds(snapshot, key)
            val source = fullTile.intersect(visibleSource)
            if (source.isEmpty) return
            lastDrawnTileCount++
            val cached = tileFor(snapshot, key, generation, fullTile, level)
            val fullTarget = RectF(
                destination.left + fullTile.left * scaleX,
                destination.top + fullTile.top * scaleY,
                destination.left + fullTile.right * scaleX,
                destination.top + fullTile.bottom * scaleY,
            )
            // A CLAMP shader supplies a real edge texel to Skia's linear filter. drawBitmap and
            // child RenderNode paths both use transparent DECAL pixels just outside an isolated
            // tile; at fractional zoom those samples exposed the paper as a regular 128 px grid.
            // Rect edges are deliberately not anti-aliased so adjacent tile coverage is exact.
            shaderMatrix.reset()
            shaderMatrix.setScale(scaleX * cached.texel, scaleY * cached.texel)
            shaderMatrix.postTranslate(fullTarget.left, fullTarget.top)
            cached.shader.setLocalMatrix(shaderMatrix)
            shaderPaint.shader = cached.shader
            canvas.drawRect(fullTarget, shaderPaint)
            shaderPaint.shader = null
        }

        val coordinateCount = (lastColumn - firstColumn + 1L) * (lastRow - firstRow + 1L)
        if (snapshot.tileCount.toLong() < coordinateCount) {
            // A zoomed-out sparse page may expose thousands of empty coordinates. Iterate the
            // immutable allocated-key view and reject off-clip keys instead of probing every hole.
            snapshot.tileKeys.forEach { key ->
                if (key.column in firstColumn..lastColumn && key.row in firstRow..lastRow) {
                    snapshot.generationAt(key)?.let { generation -> drawCandidate(key, generation) }
                }
            }
        } else {
            // A small damage clip is cheaper to query directly than scanning all document tiles.
            for (row in firstRow..lastRow) for (column in firstColumn..lastColumn) {
                val key = PixelTileKey(column, row)
                val generation = snapshot.generationAt(key)
                if (generation == null) lastCandidateTileCount++ else drawCandidate(key, generation)
            }
        }
    }

    /** Removes cached generations for a surface that is no longer displayed. */
    @Synchronized
    fun releaseSurface(surfaceId: String) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.surfaceId == surfaceId) {
                retainedBytes -= entry.value.bitmap.allocationByteCount.toLong()
                entry.value.close()
                iterator.remove()
            }
        }
    }

    @Synchronized
    override fun close() {
        memoryRegistration.close()
        clearCache()
    }

    @Synchronized
    override fun trimPixelMemory(pressure: PixelMemoryPressure): PixelMemoryTrimResult {
        val beforeCpu = retainedByteSize
        when (pressure) {
            PixelMemoryPressure.UI_HIDDEN -> Unit
            PixelMemoryPressure.MODERATE -> {
                conversionScratch = IntArray(0)
                trimToBytes((maximumCacheBytes / 4L).coerceAtLeast(1L))
            }
            PixelMemoryPressure.CRITICAL -> clearCache()
        }
        return PixelMemoryTrimResult(
            releasedCpuBytes = (beforeCpu - retainedByteSize).coerceAtLeast(0L),
            releasedGpuBytes = 0L,
        )
    }

    private fun tileFor(
        snapshot: PixelTileSurfaceSnapshot,
        key: PixelTileKey,
        generation: Long,
        bounds: PixelRect,
        level: Int,
    ): CachedTile {
        val cacheKey = CacheKey(snapshot.surfaceId, snapshot.pixelFormat, key, level)
        cached(cacheKey, generation)?.let { return it }
        // A zoom that changes the resolution would build every visible tile again in one frame:
        // past its share of the frame, the bitmap at hand stands in and a later frame builds the rest.
        if (frameOpen && levelNanos > LEVEL_NANOS_PER_FRAME) for (other in 0..COARSEST_LEVEL) {
            if (other == level) continue
            cached(CacheKey(snapshot.surfaceId, snapshot.pixelFormat, key, other), generation)?.let { refinementPending = true; return it }
        }
        val started = System.nanoTime()
        for (other in 0..COARSEST_LEVEL) removeOtherGeneration(CacheKey(snapshot.surfaceId, snapshot.pixelFormat, key, other), generation)
        if (level > 0) {
            val bitmap = PixelTileBitmapAdapter.renderReduced(snapshot, key, bounds, level)
            if (bitmap != null) return keep(cacheKey, CachedTile(bitmap, generation, 1 shl level)).also { levelNanos += System.nanoTime() - started }
        }
        val scratch = if (snapshot.pixelFormat == PixelTileFormat.PREMULTIPLIED_SRGB_8888) {
            val required = Math.multiplyExact(bounds.width, bounds.height)
            if (conversionScratch.size < required) conversionScratch = IntArray(required)
            conversionScratch
        } else null
        val bitmap = PixelTileBitmapAdapter.render(snapshot, bounds, conversionScratch = scratch)
        return keep(cacheKey, CachedTile(bitmap, generation)).also { levelNanos += System.nanoTime() - started }
    }

    /** The bitmap kept under [key], if it shows [generation]. */
    private fun cached(key: CacheKey, generation: Long): CachedTile? =
        cache[key]?.takeIf { it.generation == generation && !it.bitmap.isRecycled }?.also { if (frameOpen) it.frame = frame }

    private fun keep(key: CacheKey, tile: CachedTile): CachedTile {
        if (frameOpen) tile.frame = frame
        cache.put(key, tile)?.let { old ->
            retainedBytes -= old.bitmap.allocationByteCount.toLong()
            old.close()
        }
        retainedBytes += tile.bitmap.allocationByteCount.toLong()
        trimToBytes(maximumCacheBytes)
        return tile
    }

    private fun removeOtherGeneration(key: CacheKey, generation: Long) {
        if (cache[key]?.generation.let { it == null || it == generation }) return
        val old = cache.remove(key) ?: return
        retainedBytes -= old.bitmap.allocationByteCount.toLong()
        old.close()
    }

    /** How far below the page's resolution its tiles can be drawn without showing it. */
    private fun levelFor(snapshot: PixelTileSurfaceSnapshot, unitsPerPixel: Float): Int {
        if (!frameOpen || frameScale <= 0f || nearestNeighbor || snapshot.pixelFormat != PixelTileFormat.PREMULTIPLIED_SRGB_8888) return 0
        var level = 0
        var screenPixels = unitsPerPixel * frameScale
        while (level < COARSEST_LEVEL && screenPixels <= .5f) { level++; screenPixels *= 2f }
        return level
    }

    private fun trimToBytes(targetBytes: Long) {
        val iterator = cache.entries.iterator()
        while (retainedBytes > targetBytes && cache.isNotEmpty() && iterator.hasNext()) {
            val entry = iterator.next()
            // Least recently drawn first: from here on the bitmaps are on the screen. Letting them go
            // would only build them again for the next frame.
            if (frame > 0L && entry.value.frame == frame && targetBytes >= maximumCacheBytes) break
            retainedBytes -= entry.value.bitmap.allocationByteCount.toLong()
            entry.value.close()
            iterator.remove()
        }
    }

    private fun clearCache() {
        cache.values.forEach(CachedTile::close)
        cache.clear()
        retainedBytes = 0L
        conversionScratch = IntArray(0)
    }

    private fun tileBounds(snapshot: PixelTileSurfaceSnapshot, key: PixelTileKey): PixelRect {
        val left = key.column * snapshot.tileSize
        val top = key.row * snapshot.tileSize
        return PixelRect(
            left,
            top,
            minOf(left + snapshot.tileSize, snapshot.logicalWidth),
            minOf(top + snapshot.tileSize, snapshot.logicalHeight),
        )
    }

    companion object {
        private const val DEFAULT_CACHE_BYTES = 64L * 1024L * 1024L
        private const val COARSEST_LEVEL = 3
        private const val LEVEL_NANOS_PER_FRAME = 5_000_000L
    }
}

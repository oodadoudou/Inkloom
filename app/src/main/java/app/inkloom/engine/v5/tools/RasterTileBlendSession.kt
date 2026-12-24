package app.inkloom.engine.v5.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Matrix
import android.graphics.RadialGradient
import android.graphics.Shader
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileTransactionRecord
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.brushpresetv5.SpacingMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/** A single authored footprint. The mask is immutable and resolved before the pen goes down. */
data class RasterBlendTip(
    val mask: BrushTipMask,
    val aspect: Float = 1f,
    val rotationDegrees: Float = 0f,
    val spacingMode: SpacingMode = SpacingMode.RELATIVE,
    val spacing: Float = .12f,
) {
    init {
        require(aspect.isFinite() && aspect > 0f && aspect <= 1f)
        require(rotationDegrees.isFinite())
        require(spacing.isFinite() && spacing > 0f)
    }
}

enum class RasterBlendMode {
    /** Drags the page's pixels along with the brush ([BlendStroke]). */
    SMEAR,
    /** The mixing board's knife: a reservoir of paint picked up and laid down again. */
    MIX,
    /** Softens the pixels under the brush in place; nothing is carried along the stroke. */
    BLUR,
}

/** A blend brush's stroke, directly over one sparse tile transaction. */
class RasterTileBlendSession private constructor(
    surface: PixelTileSurface,
    private val selection: RasterSelectionMask,
    private val preserveDestinationAlpha: Boolean,
    private val mode: RasterBlendMode,
    private val tip: RasterBlendTip?,
) : AutoCloseable {
    constructor(
        surface: PixelTileSurface,
        preserveDestinationAlpha: Boolean = false,
        mode: RasterBlendMode = RasterBlendMode.SMEAR,
        tip: RasterBlendTip? = null,
    ) : this(
        surface,
        RasterSelectionMask(null, surface.logicalWidth, surface.logicalHeight),
        preserveDestinationAlpha,
        mode,
        tip,
    )

    internal constructor(
        surface: PixelTileSurface,
        selectionMask: MaskTileSurfaceSnapshot?,
        preserveDestinationAlpha: Boolean = false,
        mode: RasterBlendMode = RasterBlendMode.SMEAR,
        tip: RasterBlendTip? = null,
    ) : this(
        surface,
        RasterSelectionMask(selectionMask, surface.logicalWidth, surface.logicalHeight),
        preserveDestinationAlpha,
        mode,
        tip,
    )

    private val edits = RasterTileEditSession(surface, "raster blend")
    /** Smears and blurs; null for the mixing board's knife, which works below. */
    private val stroke = if (mode == RasterBlendMode.MIX) null else BlendStroke(edits, selection, surface.logicalWidth, surface.logicalHeight,
        preserveDestinationAlpha, blurs = mode == RasterBlendMode.BLUR, tip)
    private var transportBitmap: Bitmap? = null
    private var transportCanvas: Canvas? = null
    private var coverageBitmap: Bitmap? = null
    private var coverageCanvas: Canvas? = null
    /** The paint a stroke carries along. Each mirrored copy of a stroke (symmetrical ruler) carries its own. */
    private class Carrier {
        val reservoir = PigmentBucketReservoir()
        val pixels = IntArray(reservoir.bucketCount)
        val bitmap: Bitmap = Bitmap.createBitmap(reservoir.columns, reservoir.rows, Bitmap.Config.ARGB_8888)
        var pickupDistance = Float.POSITIVE_INFINITY
    }
    private val carriers = mutableListOf<Carrier>()
    private lateinit var carrier: Carrier
    private val reservoir get() = carrier.reservoir
    private val reservoirPixels get() = carrier.pixels
    private val reservoirBitmap get() = carrier.bitmap
    private var pickupDistance: Float
        get() = carrier.pickupDistance
        set(value) { carrier.pickupDistance = value }
    private var pickupPixels = IntArray(0)
    private val coveragePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val depositPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val reservoirPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mixingMask = RadialGradient(0f, 0f, 1f,
        intArrayOf(Color.WHITE, 0xeeffffff.toInt(), 0x80ffffff.toInt(), 0x17ffffff, Color.TRANSPARENT),
        floatArrayOf(0f, .25f, .5f, .75f, 1f), Shader.TileMode.CLAMP)
    private val mixingMatrix = Matrix()
    private val localRect = Rect()
    private val width = surface.logicalWidth
    private val height = surface.logicalHeight
    private val tileSize = surface.tileSize
    private var completed = false

    val dirtyBounds: PixelRect? get() { stroke?.flush(); return edits.dirtyBounds }
    val touchedTileCount: Int get() { stroke?.flush(); return edits.touchedTileCount }
    val workingByteSize: Long get() { stroke?.flush(); return edits.workingByteSize }
    fun previewSnapshot(): PixelTileSurfaceSnapshot {
        stroke?.flush()
        return edits.previewSnapshot()
    }

    /** Extends a smear or blur stroke, or copy [copy] of a mirrored one, to ([currentX], [currentY]). */
    fun blend(previousX: Float, previousY: Float, currentX: Float, currentY: Float, touch: BlendTouch, copy: Int = 0): Rect? {
        check(!completed) { "Raster tile blend session is complete" }
        if (touch.radius <= .05f) return null
        val limited = touch.copy(radius = touch.radius.coerceIn(.5f, maxOf(width, height).toFloat()),
            density = touch.density.coerceIn(0f, 1f), hardness = touch.hardness.coerceIn(0f, 1f), coloring = touch.coloring.coerceIn(0f, 1f))
        return requireNotNull(stroke) { "Mixing takes a strength" }
            .extend(previousX, previousY, currentX, currentY, limited, copy.coerceAtLeast(0))
            ?.let { Rect(it.left, it.top, it.right, it.bottom) }
    }

    /** The same with a plain strength and hardness; for the mixing board, its knife's step. */
    fun blend(
        previousX: Float,
        previousY: Float,
        currentX: Float,
        currentY: Float,
        radiusPixels: Float,
        strength: Float,
        hardness: Float,
        /** Which copy of a mirrored stroke this segment belongs to; each copy carries its own paint. */
        copy: Int = 0,
    ): Rect? {
        if (mode != RasterBlendMode.MIX) return blend(previousX, previousY, currentX, currentY,
            BlendTouch(radiusPixels, strength, hardness), copy)
        check(!completed) { "Raster tile blend session is complete" }
        while (carriers.size <= copy) carriers += Carrier()
        carrier = carriers[copy.coerceAtLeast(0)]
        if (radiusPixels <= .25f) return null
        val radius = radiusPixels.coerceIn(.5f, minOf(width, height).toFloat())
        val deltaX = currentX - previousX
        val deltaY = currentY - previousY
        val distance = hypot(deltaX, deltaY)
        val targetChunkLength = maxOf(8f, radius * .75f)
        val chunkCount = kotlin.math.ceil(distance / targetChunkLength).toInt().coerceIn(1, MAX_SEGMENT_CHUNKS)
        var dirty: Rect? = null
        var chunkStartX = previousX
        var chunkStartY = previousY
        for (chunk in 1..chunkCount) {
            val t = chunk / chunkCount.toFloat()
            val chunkEndX = previousX + deltaX * t
            val chunkEndY = previousY + deltaY * t
            blendSegment(chunkStartX, chunkStartY, chunkEndX, chunkEndY, radius, strength)?.let { changed ->
                dirty = dirty?.apply { union(changed) } ?: Rect(changed)
            }
            chunkStartX = chunkEndX
            chunkStartY = chunkEndY
        }
        return dirty
    }

    /** One bounded capsule of pigment transport. Long input packets are split by [blend] so this
     * operation never allocates a gesture- or page-sized scratch surface. */
    private fun blendSegment(
        previousX: Float,
        previousY: Float,
        currentX: Float,
        currentY: Float,
        radius: Float,
        strength: Float,
    ): Rect? {
        val destination = segmentBounds(previousX, previousY, currentX, currentY, radius)
        if (destination.isEmpty) return null
        val deltaX = currentX - previousX
        val deltaY = currentY - previousY
        pickupDistance += hypot(deltaX, deltaY)
        val shouldPickup = !reservoir.isInitialized || pickupDistance >= (radius * PICKUP_SPACING_FACTOR).coerceAtLeast(2f)
        val sourceCore = PixelRect(
            floor(destination.left - deltaX).toInt(),
            floor(destination.top - deltaY).toInt(),
            ceil(destination.right - deltaX).toInt(),
            ceil(destination.bottom - deltaY).toInt(),
        )
        val roi = RasterRoiPlan.create(
            destination,
            width,
            height,
            tileSize = tileSize,
            readCore = sourceCore,
            halo = RasterHalo.uniform(1),
            abyssPolicy = RasterAbyssPolicy.TRANSPARENT,
        )
        val changed = edits.editWithReusableRoi(roi) roiEdit@{ sample, sampleGlobal, output ->
            val canvases = ensureSurfaces(destination.width, destination.height) ?: return@roiEdit
            val transport = canvases.first
            val coverage = canvases.second
            transport.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            coverage.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            // Selection constrains both pickup and deposition. Pigment outside an active selection
            // must not leak into it through the persistent reservoir.
            selection.apply(
                sample,
                Rect(sampleGlobal.left, sampleGlobal.top, sampleGlobal.right, sampleGlobal.bottom),
            )
            if (shouldPickup) {
                pickupReservoir(sample, sampleGlobal, previousX, previousY, radius, strength)
                pickupDistance = 0f
            }
            if (reservoir.hasPigment) {
                reservoir.copyArgb(reservoirPixels, .9f)
                reservoirBitmap.setPixels(
                    reservoirPixels,
                    0,
                    reservoir.columns,
                    0,
                    0,
                    reservoir.columns,
                    reservoir.rows,
                )
                val reservoirDestination = Rect(
                    floor(currentX - radius - destination.left).toInt(),
                    floor(currentY - radius - destination.top).toInt(),
                    ceil(currentX + radius - destination.left).toInt(),
                    ceil(currentY + radius - destination.top).toInt(),
                )
                transport.drawBitmap(reservoirBitmap, null, reservoirDestination, reservoirPaint)
            }
            drawCoverage(coverage, destination, currentX, currentY, radius)
            localRect.set(0, 0, destination.width, destination.height)
            transport.drawBitmap(requireNotNull(coverageBitmap), localRect, localRect, maskPaint)
            selection.apply(
                requireNotNull(transportBitmap),
                Rect(destination.left, destination.top, destination.right, destination.bottom),
            )
            depositPaint.alpha = (strength.coerceIn(0f, 1f) * 255f + .5f).toInt().coerceIn(0, 255)
            if (depositPaint.alpha > 0) {
                depositPaint.xfermode = PorterDuffXfermode(
                    if (preserveDestinationAlpha) PorterDuff.Mode.SRC_ATOP else PorterDuff.Mode.SRC_OVER,
                )
                Canvas(output).drawBitmap(requireNotNull(transportBitmap), localRect, localRect, depositPaint)
                depositPaint.xfermode = null
            }
        } ?: return null
        return Rect(changed.left, changed.top, changed.right, changed.bottom)
    }

    private fun segmentBounds(previousX: Float, previousY: Float, currentX: Float, currentY: Float, radius: Float) = PixelRect(
        floor(minOf(previousX, currentX) - radius - 2f).toInt().coerceIn(0, width),
        floor(minOf(previousY, currentY) - radius - 2f).toInt().coerceIn(0, height),
        ceil(maxOf(previousX, currentX) + radius + 2f).toInt().coerceIn(0, width),
        ceil(maxOf(previousY, currentY) + radius + 2f).toInt().coerceIn(0, height),
    )

    /** The knife's footprint at the current point, as alpha in [coverage] (destination-local). */
    private fun drawCoverage(coverage: Canvas, destination: PixelRect, currentX: Float, currentY: Float, radius: Float) {
        // Compact smooth coverage has no clipped Gaussian tail at ROI edges.
        // It also avoids transporting quantized transparent edges repeatedly.
        val centerX = currentX - destination.left
        val centerY = currentY - destination.top
        mixingMatrix.setScale(radius, radius)
        mixingMatrix.postTranslate(centerX, centerY)
        mixingMask.setLocalMatrix(mixingMatrix)
        coveragePaint.shader = mixingMask
        coverage.drawCircle(centerX, centerY, radius, coveragePaint)
        coveragePaint.shader = null
    }

    private fun pickupReservoir(
        sample: Bitmap,
        sampleGlobal: PixelRect,
        centerX: Float,
        centerY: Float,
        radius: Float,
        strength: Float,
    ) {
        val pickupRadius = radius.coerceAtLeast(1f)
        val left = floor(centerX - pickupRadius).toInt().coerceIn(sampleGlobal.left, sampleGlobal.right - 1)
        val top = floor(centerY - pickupRadius).toInt().coerceIn(sampleGlobal.top, sampleGlobal.bottom - 1)
        val right = ceil(centerX + pickupRadius).toInt().coerceIn(left + 1, sampleGlobal.right)
        val bottom = ceil(centerY + pickupRadius).toInt().coerceIn(top + 1, sampleGlobal.bottom)
        val pickupWidth = right - left
        val pickupHeight = bottom - top
        val required = pickupWidth * pickupHeight
        if (pickupPixels.size < required) pickupPixels = IntArray(required)
        sample.getPixels(
            pickupPixels,
            0,
            pickupWidth,
            left - sampleGlobal.left,
            top - sampleGlobal.top,
            pickupWidth,
            pickupHeight,
        )
        // A strong knife carries pigment farther; a light one refreshes from the board sooner.
        val pickupRate = .10f + (1f - strength.coerceIn(0f, 1f)) * .12f
        reservoir.pickup(pickupPixels, pickupWidth, pickupHeight, pickupRate)
    }

    fun commit(): PixelTileTransactionRecord {
        check(!completed) { "Raster tile blend session is complete" }
        stroke?.flush()
        completed = true
        return edits.commit()
    }

    fun restoreOriginal() {
        if (completed) return
        completed = true
        edits.cancel()
    }

    private fun ensureSurfaces(width: Int, height: Int): Pair<Canvas, Canvas>? {
        val transport = transportBitmap
        val coverage = coverageBitmap
        if (transport != null && coverage != null && !transport.isRecycled && !coverage.isRecycled &&
            transport.width >= width && transport.height >= height && coverage.width >= width && coverage.height >= height
        ) return requireNotNull(transportCanvas) to requireNotNull(coverageCanvas)
        val nextWidth = maxOf(width, transport?.width ?: 0)
        val nextHeight = maxOf(height, transport?.height ?: 0)
        val nextTransport = runCatching { Bitmap.createBitmap(nextWidth, nextHeight, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        val nextCoverage = runCatching { Bitmap.createBitmap(nextWidth, nextHeight, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (nextCoverage == null) { nextTransport.recycle(); return null }
        // Keep the current pair valid until both replacements exist, including failed allocation.
        transport?.recycle()
        coverage?.recycle()
        transportBitmap = nextTransport
        coverageBitmap = nextCoverage
        return Canvas(nextTransport).also { transportCanvas = it } to Canvas(nextCoverage).also { coverageCanvas = it }
    }

    override fun close() {
        if (!completed) restoreOriginal()
        edits.close()
        transportBitmap?.recycle()
        coverageBitmap?.recycle()
        carriers.forEach { it.bitmap.recycle() }
        pickupPixels = IntArray(0)
    }

    private companion object {
        const val PICKUP_SPACING_FACTOR = .14f
        const val MAX_SEGMENT_CHUNKS = 64
    }
}

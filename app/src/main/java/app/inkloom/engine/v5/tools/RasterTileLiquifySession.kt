package app.inkloom.engine.v5.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import app.inkloom.document.LiquifyMode
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileTransactionRecord
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot

/**
 * One atomic V5 Liquify gesture.
 *
 * Input appends to a sparse displacement field. Every live frame then samples the immutable
 * gesture-start pixel generation, so pixels are never recursively resampled and Reconstruct can
 * reduce the actual warp toward zero.
 */
class RasterTileLiquifySession private constructor(
    surface: PixelTileSurface,
    private val selection: RasterSelectionMask,
    private val reconstruction: RasterLiquifyReconstructionState? = null,
) : AutoCloseable {
    constructor(surface: PixelTileSurface) : this(
        surface,
        RasterSelectionMask(null, surface.logicalWidth, surface.logicalHeight),
    )

    internal constructor(surface: PixelTileSurface, selectionMask: MaskTileSurfaceSnapshot?) : this(
        surface,
        RasterSelectionMask(selectionMask, surface.logicalWidth, surface.logicalHeight),
    )

    internal constructor(surface: PixelTileSurface, selectionMask: MaskTileSurfaceSnapshot?, reconstruction: RasterLiquifyReconstructionState) : this(
        surface,
        RasterSelectionMask(selectionMask, surface.logicalWidth, surface.logicalHeight),
        reconstruction.also { require(it.matches(surface)) { "Liquify reconstruction source is stale" } },
    )

    private val edits = RasterTileEditSession(surface, "raster liquify", reconstruction?.original)
    private val displacement = reconstruction?.displacement?.copy()
        ?: SparseDisplacementField(surface.logicalWidth, surface.logicalHeight)
    private var warpBitmap: Bitmap? = null
    private var warpCanvas: Canvas? = null
    private var coverageBitmap: Bitmap? = null
    private var coverageCanvas: Canvas? = null
    private var vertices = FloatArray(0)
    /** The large drawings of [smoothShrunkParts]: twice and four times a part's size. */
    private val fine = arrayOfNulls<Bitmap>(2)
    /** Where the picture folds over itself one side covers the other: see-through colour must not add up. */
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val replacePaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val addPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val maskPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val clearPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val localRect = Rect()
    private val width = surface.logicalWidth
    private val height = surface.logicalHeight
    private val tileSize = surface.tileSize
    private var completed = false

    val dirtyBounds: PixelRect? get() = edits.dirtyBounds
    val touchedTileCount: Int get() = edits.touchedTileCount
    val workingByteSize: Long get() = edits.workingByteSize
    internal val displacementTileCount: Int get() = displacement.tileCount
    internal val displacementByteSize: Long get() = displacement.retainedByteSize
    internal val processedStampCount: Int get() = displacement.processedStampCount
    internal val lastRoiPlan: RasterRoiPlan? get() = edits.lastRoiPlan
    fun previewSnapshot(): PixelTileSurfaceSnapshot = edits.previewSnapshot()

    fun deform(
        previousX: Float,
        previousY: Float,
        currentX: Float,
        currentY: Float,
        radiusPixels: Float,
        strength: Float,
        hardness: Float,
        mode: LiquifyMode,
        distortion: Float = 0f,
        /** The time the way took, for the modes that go on while the pen rests; left out, one dab's worth. */
        seconds: Float? = null,
    ): Rect? {
        check(!completed) { "Raster tile liquify session is complete" }
        if (radiusPixels <= .25f) return null
        val radius = radiusPixels.coerceIn(.5f, minOf(width, height).toFloat())
        val safeStrength = strength.coerceIn(0f, 1f)
        if (safeStrength <= 0f) return null
        val changedField = (if (seconds == null) displacement.appendSegment(previousX, previousY, currentX, currentY,
            radius, safeStrength, hardness, mode, distortion)
        else displacement.appendSegment(previousX, previousY, currentX, currentY,
            radius, safeStrength, hardness, mode, distortion, seconds)) ?: return null
        val destination = changedField.aligned()
        if (destination.isEmpty) return null
        render(destination)
        return Rect(destination.left, destination.top, destination.right, destination.bottom)
    }

    /**
     * What was pinched together skips pixels of the original, and thin lines break up there. Drawn once
     * more at the pen's lift, several times as large and then scaled down, every pixel counts.
     */
    private fun smoothShrunkParts() {
        val bounds = edits.dirtyBounds?.takeUnless { it.isEmpty } ?: return
        fun detail(part: PixelRect): Int {
            val shortest = displacement.shortestSide(displacement.sourceCells(part) ?: return 1)
            return when { shortest >= .75f -> 1; shortest >= .4f -> 2; else -> 4 }
        }
        if (detail(bounds) == 1) return
        for (top in bounds.top until bounds.bottom step FINE_PART_PIXELS) for (left in bounds.left until bounds.right step FINE_PART_PIXELS) {
            val part = PixelRect(left, top, minOf(left + FINE_PART_PIXELS, bounds.right), minOf(top + FINE_PART_PIXELS, bounds.bottom))
            val detail = detail(part)
            if (detail > 1) render(part, detail)
        }
        fine.forEach { it?.recycle() }
        fine.fill(null)
    }

    /** Draws the mesh [detail] times as large and halves it into [target] until it has its own size. */
    private fun drawFine(original: Bitmap, columns: Int, rows: Int, target: Canvas, targetWidth: Int, targetHeight: Int, detail: Int) {
        var scale = detail
        var from = fine(if (scale == 4) 1 else 0, FINE_PART_PIXELS * scale)
        Canvas(from).apply {
            drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            scale(detail.toFloat(), detail.toFloat())
            drawBitmapMesh(original, columns, rows, vertices, 0, null, 0, bitmapPaint)
        }
        while (scale > 1) {
            val half = scale / 2
            val sourceRect = Rect(0, 0, targetWidth * scale, targetHeight * scale)
            val halfRect = Rect(0, 0, targetWidth * half, targetHeight * half)
            if (half == 1) target.drawBitmap(from, sourceRect, halfRect, bitmapPaint)
            else from = fine(0, FINE_PART_PIXELS * half).also { Canvas(it).drawBitmap(from, sourceRect, halfRect, bitmapPaint) }
            scale = half
        }
    }

    private fun fine(index: Int, size: Int): Bitmap = fine[index] ?: Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { fine[index] = it }

    /** Draws [destination] afresh: every part of the original picture that the warp has brought there. */
    private fun render(destination: PixelRect, detail: Int = 1) {
        val spacing = displacement.nodeSpacing
        // Nothing left here: any one cell will do, it is drawn elsewhere and the place comes out empty.
        val cells = displacement.sourceCells(destination)
            ?: PixelRect(destination.left / spacing, destination.top / spacing, destination.left / spacing + 1, destination.top / spacing + 1)
        val source = PixelRect(cells.left * spacing, cells.top * spacing, cells.right * spacing, cells.bottom * spacing)
        val columns = cells.width
        val rows = cells.height
        // One mesh and one read stay bounded, so a picture dragged across a big page is drawn in parts.
        if ((columns + 1) * (rows + 1) > MAX_MESH_VERTICES) {
            // A whole picture pinched into one spot has no detail left to redraw.
            if (maxOf(destination.width, destination.height) <= MIN_PART_PIXELS) return
            if (destination.width >= destination.height) {
                val middle = destination.left + destination.width / 2
                render(PixelRect(destination.left, destination.top, middle, destination.bottom), detail)
                render(PixelRect(middle, destination.top, destination.right, destination.bottom), detail)
            } else {
                val middle = destination.top + destination.height / 2
                render(PixelRect(destination.left, destination.top, destination.right, middle), detail)
                render(PixelRect(destination.left, middle, destination.right, destination.bottom), detail)
            }
            return
        }
        val surfaces = ensureSurfaces(destination.width, destination.height) ?: return
        ensureVertexCapacity((columns + 1) * (rows + 1) * 2)
        for (row in 0..rows) {
            displacement.writeNodeRow(cells.top + row, cells.left, cells.right, vertices, row * (columns + 1) * 2)
        }
        for (index in 0 until (columns + 1) * (rows + 1)) {
            vertices[index * 2] -= destination.left
            vertices[index * 2 + 1] -= destination.top
        }
        val operation: (Bitmap, PixelRect, Bitmap) -> Unit = { original, _, current ->
            surfaces.warp.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            if (detail > 1) drawFine(original, columns, rows, surfaces.warp, destination.width, destination.height, detail)
            else surfaces.warp.drawBitmapMesh(original, columns, rows, vertices, 0, null, 0, bitmapPaint)
            localRect.set(0, 0, destination.width, destination.height)
            if (selection.selectsAll) {
                Canvas(current).drawBitmap(requireNotNull(warpBitmap), localRect, localRect, replacePaint)
            } else {
                surfaces.coverage.drawColor(Color.WHITE, PorterDuff.Mode.SRC)
                selection.apply(
                    requireNotNull(coverageBitmap),
                    Rect(destination.left, destination.top, destination.right, destination.bottom),
                )
                surfaces.warp.drawBitmap(requireNotNull(coverageBitmap), localRect, localRect, maskPaint)
                // The two shares add up to the whole: painted over each other, a soft edge would turn thin.
                Canvas(current).apply {
                    drawBitmap(requireNotNull(coverageBitmap), localRect, localRect, clearPaint)
                    drawBitmap(requireNotNull(warpBitmap), localRect, localRect, addPaint)
                }
            }
        }
        edits.editWithReusableRoi(
            RasterRoiPlan.create(destination, width, height, tileSize = tileSize, readCore = source),
            RasterSampleGeneration.ORIGINAL,
            operation,
        )
    }

    fun commit(): PixelTileTransactionRecord {
        check(!completed) { "Raster tile liquify session is complete" }
        smoothShrunkParts()
        completed = true
        return edits.commit().also { reconstruction?.accept(displacement) }
    }

    fun restoreOriginal() {
        if (completed) return
        completed = true
        edits.cancel()
    }

    private fun ensureSurfaces(requiredWidth: Int, requiredHeight: Int): Surfaces? {
        if ((warpBitmap?.width ?: 0) >= requiredWidth && (warpBitmap?.height ?: 0) >= requiredHeight &&
            warpBitmap?.isRecycled == false && coverageBitmap?.isRecycled == false
        ) return Surfaces(requireNotNull(warpCanvas), requireNotNull(coverageCanvas))
        warpBitmap?.recycle()
        coverageBitmap?.recycle()
        val scratchWidth = roundScratch(requiredWidth)
        val scratchHeight = roundScratch(requiredHeight)
        val warp = runCatching { Bitmap.createBitmap(scratchWidth, scratchHeight, Bitmap.Config.ARGB_8888) }.getOrNull()
            ?: return null
        val coverage = runCatching { Bitmap.createBitmap(scratchWidth, scratchHeight, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (coverage == null) {
            warp.recycle()
            return null
        }
        warpBitmap = warp
        coverageBitmap = coverage
        warpCanvas = Canvas(warp)
        coverageCanvas = Canvas(coverage)
        return Surfaces(requireNotNull(warpCanvas), requireNotNull(coverageCanvas))
    }

    private fun ensureVertexCapacity(size: Int) {
        if (vertices.size < size) vertices = FloatArray(size)
    }

    override fun close() {
        if (!completed) restoreOriginal()
        edits.close()
        warpBitmap?.recycle()
        coverageBitmap?.recycle()
        vertices = FloatArray(0)
    }

    /** Out to whole steps inside the page: few sizes, so the scratch bitmaps are used again. */
    private fun PixelRect.aligned(): PixelRect = PixelRect(
        left / PART_QUANTUM * PART_QUANTUM,
        top / PART_QUANTUM * PART_QUANTUM,
        ((right + PART_QUANTUM - 1) / PART_QUANTUM * PART_QUANTUM).coerceAtMost(this@RasterTileLiquifySession.width),
        ((bottom + PART_QUANTUM - 1) / PART_QUANTUM * PART_QUANTUM).coerceAtMost(this@RasterTileLiquifySession.height),
    )

    private fun roundScratch(value: Int): Int = ((value + SCRATCH_QUANTUM - 1) / SCRATCH_QUANTUM) * SCRATCH_QUANTUM

    private data class Surfaces(val warp: Canvas, val coverage: Canvas)

    private companion object {
        /** The platform's mesh indexes its vertices with 16 bits. */
        const val MAX_MESH_VERTICES = 60_000
        const val MIN_PART_PIXELS = 32
        const val PART_QUANTUM = 32
        const val FINE_PART_PIXELS = 256
        const val SCRATCH_QUANTUM = 64
    }
}

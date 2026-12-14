package app.inkloom.engine.v5.selection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.android.MaskTileCanvasRenderer
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.document.SelectionMaskCompositor
import kotlin.math.ceil

/**
 * Android presentation/producer facade over the V5 one-byte [MaskTileSurface].
 *
 * The sparse surface is authoritative. Platform bitmaps exist only at bounded Android operation
 * boundaries and are converted into sparse document coverage before publication.
 */
internal class SparseAlphaMask private constructor(
    internal val surface: MaskTileSurface,
) : AutoCloseable {
    val width: Int get() = surface.logicalWidth
    val height: Int get() = surface.logicalHeight
    val isEmpty: Boolean get() = surface.isEmpty
    val tileCount: Int get() = surface.tileCount
    val retainedPixels: Long get() = surface.snapshot().tileInfo.sumOf { info ->
        tileRect(info.key).let { it.width.toLong() * it.height }
    }

    fun draw(canvas: Canvas, destination: RectF, paint: Paint? = null) {
        MaskTileCanvasRenderer.draw(surface.snapshot(), canvas, destination, paint)
    }

    fun copy(): SparseAlphaMask = SparseAlphaMask(copySurface(surface.snapshot()))

    fun composed(region: Bitmap?, operation: AlphaMaskOperation): SparseAlphaMask? {
        val incoming = fromBitmap(region, surface.tileSize)
        return composed(incoming, operation)
    }

    fun composed(incoming: SparseAlphaMask?, operation: AlphaMaskOperation): SparseAlphaMask? {
        if (operation == AlphaMaskOperation.REPLACE) return incoming
        if (incoming == null) return if (operation == AlphaMaskOperation.INTERSECT) null else copy()
        val result = copySurface(surface.snapshot())
        result.beginWrite("selection ${operation.name.lowercase()}").run {
            composeSurface(
                incoming.surface.snapshot(),
                when (operation) {
                    AlphaMaskOperation.ADD -> MaskComposeMode.ADD
                    AlphaMaskOperation.SUBTRACT -> MaskComposeMode.SUBTRACT
                    AlphaMaskOperation.INTERSECT -> MaskComposeMode.INTERSECT
                    AlphaMaskOperation.REPLACE -> error("handled above")
                },
            )
            commit().close()
        }
        return result.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
    }

    fun inverted(): SparseAlphaMask {
        val result = copySurface(surface.snapshot())
        result.beginWrite("invert selection").run { invert(); commit().close() }
        return SparseAlphaMask(result)
    }

    /**
     * Binary morphology over the occupied tile islands plus a [radius] halo. Each island is worked
     * over one more [radius] than is written back, so only the page edge counts as the selection's
     * edge, never the edge of the work area. A selection that also covers ground outside its tiles
     * (inverted, or Select All) shrinks from the page edge too.
     */
    fun morphed(radius: Int, dilate: Boolean, shape: Int = -1, workPixels: Long = WORK_PIXELS): SparseAlphaMask? {
        if (radius <= 0) return copy()
        val source = surface.snapshot()
        if (source.isEmpty) return null
        val logical = PixelRect(0, 0, width, height)
        if (dilate && source.defaultAlpha != 0 && source.tileInfo.isEmpty()) return copy()
        fun grown(rect: PixelRect) = PixelRect(rect.left - radius, rect.top - radius, rect.right + radius, rect.bottom + radius).intersect(logical)
        val areas = source.tileInfo.map { grown(tileRect(it.key)) }.toMutableList()
        if (!dilate && source.defaultAlpha != 0) areas += listOf(PixelRect(0, 0, width, radius), PixelRect(0, height - radius, width, height),
            PixelRect(0, 0, radius, height), PixelRect(width - radius, 0, width, height)).map { it.intersect(logical) }
        val regions = mergeTouchingRects(areas)
        val result = MaskTileSurface(width, height, surface.tileSize, initialDefaultAlpha = source.defaultAlpha)
        result.beginWrite(if (dilate) "expand selection" else "shrink selection").run {
            regions.flatMap { pieces(it, radius, workPixels) }.forEach { piece ->
                val work = grown(piece)
                val input = bitmapFrom(source, work)
                val output = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
                try {
                    NativeRasterOps.morphAlpha(input, output, radius, dilate, shape)
                    composeAlpha(piece, cropped(bitmapAlpha(output), work, piece), mode = MaskComposeMode.REPLACE)
                } finally {
                    input.recycle()
                    output.recycle()
                }
            }
            commit().close()
        }
        // A page-wide selection shrunk past its size is rewritten over the whole page; nothing left is no selection.
        // Every tile was rewritten, so the page is empty when every tile is held and none has alpha (no page-sized copy).
        val emptied = source.defaultAlpha != 0 && logical in regions && result.snapshot().let { snapshot ->
            val columns = (width + snapshot.tileSize - 1) / snapshot.tileSize; val rows = (height + snapshot.tileSize - 1) / snapshot.tileSize
            // A tile's count includes its padding beyond the page edge; such a tile is read inside the page only.
            snapshot.tileCount == columns * rows && snapshot.tileInfo.all { info ->
                info.nonZeroAlphaCount == 0 || snapshot.copyAlpha(tileRect(info.key)).all { it.toInt() == 0 }
            }
        }
        return result.takeUnless { it.isEmpty || emptied }?.let(::SparseAlphaMask)
    }

    /**
     * [region] cut into pieces whose work area (the piece and [halo] around it, inside the page)
     * stays near [workPixels], so a selection as large as the page never needs a page-sized bitmap.
     * Morphology and blurs reach only [halo] pixels, so the pieces give the same result as one pass.
     */
    private fun pieces(region: PixelRect, halo: Int, workPixels: Long): List<PixelRect> {
        val whole = (region.width + 2L * halo) * (region.height + 2L * halo)
        if (whole <= workPixels) return listOf(region)
        val side = (kotlin.math.sqrt(workPixels.toDouble()).toInt() - 2 * halo).coerceAtLeast(MIN_PIECE)
        return buildList {
            for (top in region.top until region.bottom step side) for (left in region.left until region.right step side)
                add(PixelRect(left, top, minOf(left + side, region.right), minOf(top + side, region.bottom)))
        }
    }

    /** [alpha] laid out over [from], cut to [to] inside it. */
    private fun cropped(alpha: ByteArray, from: PixelRect, to: PixelRect): ByteArray {
        if (from == to) return alpha
        val out = ByteArray(to.width * to.height)
        for (y in 0 until to.height) alpha.copyInto(out, y * to.width, (to.top - from.top + y) * from.width + to.left - from.left,
            (to.top - from.top + y) * from.width + to.left - from.left + to.width)
        return out
    }

    /** Feathering is evaluated once over merged sparse islands, preventing per-region seams. */
    fun feathered(radius: Float): SparseAlphaMask? = filtered(
        halo = ceil(radius.coerceAtLeast(0f) * 4f).toInt().coerceAtLeast(1),
        label = "feather selection",
    ) { input -> SelectionMaskCompositor.feather(input, radius, input.width.toFloat()) }

    /** Two-sided marching-ants alpha generated with a one-pixel source halo. */
    fun boundary(): SparseAlphaMask? = filtered(halo = 1, label = "selection boundary") { input ->
        Bitmap.createBitmap(input.width, input.height, Bitmap.Config.ARGB_8888).let { output ->
            if (NativeRasterOps.boundaryAlpha(input, output)) output else run { output.recycle(); null }
        }
    }

    private fun filtered(
        halo: Int,
        label: String,
        workPixels: Long = WORK_PIXELS,
        operation: (Bitmap) -> Bitmap?,
    ): SparseAlphaMask? {
        val source = surface.snapshot()
        if (source.isEmpty) return null
        val logical = PixelRect(0, 0, width, height)
        if (source.defaultAlpha != 0 && source.tileInfo.isEmpty()) {
            return if (label == "selection boundary") pageBoundaryMask() else copy()
        }
        fun grown(rect: PixelRect) = PixelRect(rect.left - halo, rect.top - halo, rect.right + halo, rect.bottom + halo).intersect(logical)
        val regions = mergeTouchingRects(source.tileInfo.map { grown(tileRect(it.key)) })
        val result = MaskTileSurface(width, height, surface.tileSize, initialDefaultAlpha = if (label == "selection boundary") 0 else source.defaultAlpha)
        result.beginWrite(label).run {
            // Each piece is worked over [halo] more than is written back, so a work area's edge inside
            // the page never reads as the selection's edge (a seam in an inverted selection).
            regions.flatMap { pieces(it, halo, workPixels) }.forEach { piece ->
                val work = grown(piece)
                val input = bitmapFrom(source, work)
                val output = try { operation(input) } finally { input.recycle() }
                if (output != null) try {
                    composeAlpha(piece, cropped(bitmapAlpha(output), work, piece),
                        mode = if (label == "selection boundary") MaskComposeMode.ADD else MaskComposeMode.REPLACE)
                } finally {
                    output.recycle()
                }
            }
            commit().close()
        }
        return result.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
    }

    private fun pageBoundaryMask(): SparseAlphaMask? {
        val result = MaskTileSurface(width, height, surface.tileSize)
        result.beginWrite("selection page boundary").run {
            for (x in 0 until width) {
                setAlpha(x, 0, 255)
                if (height > 1) setAlpha(x, height - 1, 255)
            }
            for (y in 1 until height - 1) {
                setAlpha(0, y, 255)
                if (width > 1) setAlpha(width - 1, y, 255)
            }
            commit().close()
        }
        return result.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
    }

    /** Pixel storage belongs to the document runtime and is released by normal object lifetime. */
    override fun close() = Unit

    private fun tileRect(key: PixelTileKey): PixelRect {
        val left = key.column * surface.tileSize
        val top = key.row * surface.tileSize
        return PixelRect(left, top, minOf(left + surface.tileSize, width), minOf(top + surface.tileSize, height))
    }

    private fun mergeTouchingRects(input: List<PixelRect>): List<PixelRect> {
        val merged = mutableListOf<PixelRect>()
        input.filterNot(PixelRect::isEmpty).forEach { value ->
            var candidate = value
            var index = 0
            while (index < merged.size) {
                val existing = merged[index]
                val touches = candidate.left <= existing.right && candidate.right >= existing.left &&
                    candidate.top <= existing.bottom && candidate.bottom >= existing.top
                if (touches) {
                    candidate = candidate.union(existing)
                    merged.removeAt(index)
                    index = 0
                } else index++
            }
            merged += candidate
        }
        return merged
    }

    companion object {
        const val DEFAULT_TILE_SIZE = 256
        /** Pixels of one morphology or blur work area: 2048² ARGB in and out is 32 MiB. */
        const val WORK_PIXELS = 2048L * 2048L
        /** Pixels of one band when a sample is stretched onto the selection: 4 MP of ARGB is 16 MiB. */
        private const val BAND_PIXELS = 4L * 1024 * 1024
        private const val MIN_PIECE = 64

        fun fromFloodFill(
            source: Bitmap,
            sourceLeft: Int,
            sourceTop: Int,
            sourcePageWidth: Int,
            sourcePageHeight: Int,
            pageWidth: Float,
            pageHeight: Float,
        ): SparseAlphaMask? {
            if (source.isRecycled || sourcePageWidth <= 0 || sourcePageHeight <= 0) return null
            val size = SelectionMaskCompositor.maskSize(pageWidth, pageHeight) ?: return null
            val left = kotlin.math.floor(sourceLeft.toFloat() / sourcePageWidth * size.width).toInt().coerceIn(0, size.width - 1)
            val top = kotlin.math.floor(sourceTop.toFloat() / sourcePageHeight * size.height).toInt().coerceIn(0, size.height - 1)
            val right = ceil((sourceLeft + source.width).toFloat() / sourcePageWidth * size.width).toInt().coerceIn(left + 1, size.width)
            val bottom = ceil((sourceTop + source.height).toFloat() / sourcePageHeight * size.height).toInt().coerceIn(top + 1, size.height)
            return fromScaledBitmap(source, PixelRect(left, top, right, bottom), size.width, size.height, filter = true)
        }

        /**
         * [source] stretched over [area] of a [logicalWidth] × [logicalHeight] selection. A large area
         * is drawn in bands of rows, each with the same placement as one whole drawing, so a
         * page-sized area never needs a page-sized bitmap.
         */
        fun fromScaledBitmap(source: Bitmap, area: PixelRect, logicalWidth: Int, logicalHeight: Int, filter: Boolean): SparseAlphaMask? {
            if (source.isRecycled || area.isEmpty) return null
            val w = area.width; val h = area.height
            if (source.width == w && source.height == h) return fromBitmapRegion(source, area.left, area.top, logicalWidth, logicalHeight)
            val paint = Paint(if (filter) Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG else 0)
            val placement = RectF(0f, 0f, w.toFloat(), h.toFloat())
            if (w.toLong() * h <= BAND_PIXELS) {
                val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(scaled).drawBitmap(source, null, placement, paint)
                return try { fromBitmapRegion(scaled, area.left, area.top, logicalWidth, logicalHeight) } finally { scaled.recycle() }
            }
            val rows = (BAND_PIXELS / w).toInt().coerceAtLeast(1)
            val surface = MaskTileSurface(logicalWidth, logicalHeight, DEFAULT_TILE_SIZE)
            surface.beginWrite("import stretched selection").run {
                for (bandTop in 0 until h step rows) {
                    val bandHeight = minOf(rows, h - bandTop)
                    val band = Bitmap.createBitmap(w, bandHeight, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(band).apply { translate(0f, -bandTop.toFloat()) }.drawBitmap(source, null, placement, paint)
                        composeAlpha(PixelRect(area.left, area.top + bandTop, area.right, area.top + bandTop + bandHeight), bitmapAlpha(band),
                            mode = MaskComposeMode.ADD)
                    } finally { band.recycle() }
                }
                commit().close()
            }
            return surface.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
        }

        /**
         * A colour-range selection of a [width] × [height] mask, the reference drawn in bands by
         * [render]: every pixel within [tolerance] of [targetColor] by RGB (and alpha) distance. Null
         * when nothing matches.
         */
        fun fromColorRangeBands(
            width: Int,
            height: Int,
            targetColor: Int,
            tolerance: Float,
            includeAlpha: Boolean,
            render: (Bitmap, Int) -> Unit,
        ): SparseAlphaMask? {
            val tr = targetColor ushr 16 and 0xff
            val tg = targetColor ushr 8 and 0xff
            val tb = targetColor and 0xff
            val ta = targetColor ushr 24 and 0xff
            val limit = tolerance.coerceIn(0f, 1f) * if (includeAlpha) 510f else 441.673f
            return fromMatchingBands(width, height, render) { color ->
                val dr = (color ushr 16 and 0xff) - tr
                val dg = (color ushr 8 and 0xff) - tg
                val db = (color and 0xff) - tb
                val da = if (includeAlpha) (color ushr 24 and 0xff) - ta else 0
                kotlin.math.sqrt((dr * dr + dg * dg + db * db + da * da).toFloat()) <= limit
            }
        }

        /**
         * A selection of every pixel of a [width] × [height] mask whose unpremultiplied colour
         * [matches], the reference drawn [BAND_ROWS] rows at a time by [render] (rows from its second
         * argument), so no page-sized bitmap is needed. Null when nothing matches.
         */
        fun fromMatchingBands(width: Int, height: Int, render: (Bitmap, Int) -> Unit, matches: (Int) -> Boolean): SparseAlphaMask? {
            require(width > 0 && height > 0)
            val surface = MaskTileSurface(width, height, DEFAULT_TILE_SIZE)
            val band = Bitmap.createBitmap(width, minOf(height, BAND_ROWS), Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * band.height)
            try {
                surface.beginWrite("matching colours").use { write ->
                    var top = 0
                    while (top < height) {
                        val rows = minOf(band.height, height - top)
                        band.eraseColor(Color.TRANSPARENT)
                        render(band, top)
                        band.getPixels(pixels, 0, width, 0, 0, width, rows)
                        var first = width; var last = -1
                        val alpha = ByteArray(width * rows) { index ->
                            if (matches(pixels[index])) {
                                val x = index % width
                                if (x < first) first = x; if (x > last) last = x
                                255.toByte()
                            } else 0
                        }
                        if (last >= first) write.replaceAlpha(PixelRect(first, top, last + 1, top + rows), alpha.copyOfRange(first, alpha.size), rowStride = width)
                        top += rows
                    }
                    write.commit().close()
                }
            } finally {
                band.recycle()
            }
            return surface.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
        }

        /** Rows of reference drawn at a time by [fromMatchingBands]. */
        const val BAND_ROWS = 256

        fun full(pageWidth: Float, pageHeight: Float): SparseAlphaMask? {
            val size = SelectionMaskCompositor.maskSize(pageWidth, pageHeight) ?: return null
            return SparseAlphaMask(
                MaskTileSurface(size.width, size.height, DEFAULT_TILE_SIZE, initialDefaultAlpha = 255),
            )
        }

        /** The rectangle [area] (page pixels) of a [pageWidth] × [pageHeight] page fully selected; null when it is empty. */
        fun rectangle(pageWidth: Float, pageHeight: Float, area: PixelRect): SparseAlphaMask? {
            val size = SelectionMaskCompositor.maskSize(pageWidth, pageHeight) ?: return null
            val sx = size.width / pageWidth; val sy = size.height / pageHeight
            val left = kotlin.math.floor(area.left * sx).toInt().coerceIn(0, size.width)
            val top = kotlin.math.floor(area.top * sy).toInt().coerceIn(0, size.height)
            val right = kotlin.math.ceil(area.right * sx).toInt().coerceIn(left, size.width)
            val bottom = kotlin.math.ceil(area.bottom * sy).toInt().coerceIn(top, size.height)
            if (right <= left || bottom <= top) return null
            val surface = MaskTileSurface(size.width, size.height, DEFAULT_TILE_SIZE)
            surface.beginWrite("select rectangle").run {
                // A band of rows at a time keeps a big rectangle from needing one page-sized array.
                val band = ByteArray((right - left) * BAND_ROWS) { 255.toByte() }
                var y = top
                while (y < bottom) {
                    val rows = minOf(BAND_ROWS, bottom - y)
                    replaceAlpha(PixelRect(left, y, right, y + rows), band, rowStride = right - left)
                    y += rows
                }
                commit().close()
            }
            return fromSurface(surface)
        }

        fun fromBitmap(source: Bitmap?, tileSize: Int = DEFAULT_TILE_SIZE): SparseAlphaMask? {
            if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) return null
            val coordinates = NativeRasterOps.nonEmptyAlphaTiles(source, tileSize)
            check(coordinates.size % 2 == 0) { "Native alpha tile scan returned malformed coordinates" }
            if (coordinates.isEmpty()) return null
            val surface = MaskTileSurface(source.width, source.height, tileSize)
            surface.beginWrite("import platform selection mask").run {
                var index = 0
                while (index < coordinates.size) {
                    val key = PixelTileKey(coordinates[index], coordinates[index + 1])
                    val left = key.column * tileSize
                    val top = key.row * tileSize
                    val tileWidth = minOf(tileSize, source.width - left)
                    val tileHeight = minOf(tileSize, source.height - top)
                    val pixels = IntArray(tileWidth * tileHeight)
                    source.getPixels(pixels, 0, tileWidth, left, top, tileWidth, tileHeight)
                    editTile(key, PixelRect(0, 0, tileWidth, tileHeight)) { alpha, stride ->
                        for (y in 0 until tileHeight) for (x in 0 until tileWidth) {
                            alpha[y * stride + x] = (pixels[y * tileWidth + x] ushr 24).toByte()
                        }
                    }
                    index += 2
                }
                commit().close()
            }
            return SparseAlphaMask(surface)
        }

        fun fromSurface(surface: MaskTileSurface): SparseAlphaMask? =
            surface.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)

        fun fromSnapshot(snapshot: MaskTileSurfaceSnapshot): SparseAlphaMask? =
            snapshot.takeUnless(MaskTileSurfaceSnapshot::isEmpty)?.let { SparseAlphaMask(copySurface(it)) }

        internal fun fromBitmapRegion(source: Bitmap, left: Int, top: Int, width: Int, height: Int): SparseAlphaMask? {
            val alpha = bitmapAlpha(source)
            if (alpha.none { it.toInt() != 0 }) return null
            if (left == 0 && top == 0 && source.width == width && source.height == height &&
                alpha.all { it.toInt().and(0xff) == 255 }
            ) {
                return SparseAlphaMask(
                    MaskTileSurface(width, height, DEFAULT_TILE_SIZE, initialDefaultAlpha = 255),
                )
            }
            val surface = MaskTileSurface(width, height, DEFAULT_TILE_SIZE)
            surface.beginWrite("import bounded platform selection").run {
                composeAlpha(PixelRect(left, top, left + source.width, top + source.height), alpha, mode = MaskComposeMode.ADD)
                commit().close()
            }
            return surface.takeUnless(MaskTileSurface::isEmpty)?.let(::SparseAlphaMask)
        }

        private fun copySurface(source: MaskTileSurfaceSnapshot): MaskTileSurface =
            MaskTileSurface(
                source.logicalWidth,
                source.logicalHeight,
                source.tileSize,
                initialDefaultAlpha = source.defaultAlpha,
            ).also { copy ->
                if (source.tileCount > 0) copy.beginWrite("copy selection").run {
                    composeSurface(source, MaskComposeMode.REPLACE)
                    commit().close()
                }
            }

        // Both bridges go [BAND_ROWS] rows at a time: a whole work piece as one IntArray (16 MB
        // each way) ran a small heap out of memory when the wand selected most of a 64 MP canvas.
        private fun bitmapFrom(source: MaskTileSurfaceSnapshot, bounds: PixelRect): Bitmap {
            val alpha = source.copyAlpha(bounds)
            val width = bounds.width
            val height = bounds.height
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val band = IntArray(width * minOf(height, BAND_ROWS))
                var top = 0
                while (top < height) {
                    val rows = minOf(BAND_ROWS, height - top)
                    val offset = top * width
                    for (index in 0 until rows * width)
                        band[index] = (alpha[offset + index].toInt().and(0xff) shl 24) or (Color.WHITE and 0x00ffffff)
                    bitmap.setPixels(band, 0, width, 0, top, width, rows)
                    top += rows
                }
            }
        }

        private fun bitmapAlpha(source: Bitmap): ByteArray {
            val width = source.width
            val height = source.height
            val alpha = ByteArray(width * height)
            val band = IntArray(width * minOf(height, BAND_ROWS))
            var top = 0
            while (top < height) {
                val rows = minOf(BAND_ROWS, height - top)
                source.getPixels(band, 0, width, 0, top, width, rows)
                val offset = top * width
                for (index in 0 until rows * width) alpha[offset + index] = (band[index] ushr 24).toByte()
                top += rows
            }
            return alpha
        }
    }
}

internal enum class AlphaMaskOperation { REPLACE, ADD, SUBTRACT, INTERSECT }

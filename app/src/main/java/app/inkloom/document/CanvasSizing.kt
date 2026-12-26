package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable data class PageBackgroundFrame(val left: Float, val top: Float, val width: Float, val height: Float)

@Serializable enum class CanvasUnit { PIXELS, MILLIMETERS, CENTIMETERS, INCHES, POINTS }
@Serializable enum class CanvasAnchor { TOP_LEFT, TOP, TOP_RIGHT, LEFT, CENTER, RIGHT, BOTTOM_LEFT, BOTTOM, BOTTOM_RIGHT }
@Serializable enum class CanvasResizeMode { RESAMPLE, CANVAS }

data class CanvasSizeRequest(val width: Float, val height: Float, val dpi: Float,
    val unit: CanvasUnit = CanvasUnit.PIXELS, val mode: CanvasResizeMode = CanvasResizeMode.CANVAS,
    val anchor: CanvasAnchor = CanvasAnchor.CENTER,
    /** New paper colour for a paper background; null keeps the current one. */
    val paperColorArgb: Long? = null,
    /** Resample mode: Change image resolution interpolation method. */
    val interpolation: app.inkloom.engine.v5.tools.PixelInterpolation = app.inkloom.engine.v5.tools.PixelInterpolation.SMOOTH,
    /** Canvas mode: where the old page's top-left lands on the new one, in pixels; null places it by [anchor]. */
    val offset: Pair<Float, Float>? = null) {
    /** Enlarging with Super resolution instead of ordinary interpolation. */
    val superResolution: Boolean get() = interpolation == app.inkloom.engine.v5.tools.PixelInterpolation.SUPER_RESOLUTION

    fun pixels(): Pair<Int, Int> {
        require(dpi.isFinite() && dpi in 1f..2400f && width.isFinite() && height.isFinite())
        val w = CanvasSizing.toPixels(width, unit, dpi).roundToInt()
        val h = CanvasSizing.toPixels(height, unit, dpi).roundToInt()
        require(w in CanvasSizing.MIN_SIDE..CanvasSizing.MAX_SIDE && h in CanvasSizing.MIN_SIDE..CanvasSizing.MAX_SIDE && w.toLong() * h <= CanvasSizing.MAX_PIXELS) { "Canvas supports 32–8192 pixels per side" }
        return w to h
    }
}

object CanvasSizing {
    const val MIN_SIDE = 32
    const val MAX_SIDE = 8192
    const val MAX_PIXELS = 67_108_864L

    fun toPixels(value: Float, unit: CanvasUnit, dpi: Float): Float = when (unit) {
        CanvasUnit.PIXELS -> value
        CanvasUnit.MILLIMETERS -> value * dpi / 25.4f
        CanvasUnit.CENTIMETERS -> value * dpi / 2.54f
        CanvasUnit.INCHES -> value * dpi
        CanvasUnit.POINTS -> value * dpi / 72f
    }
    fun fromPixels(value: Float, unit: CanvasUnit, dpi: Float): Float = value / toPixels(1f, unit, dpi)
    fun anchorOffset(anchor: CanvasAnchor, oldWidth: Float, oldHeight: Float, width: Float, height: Float): Pair<Float, Float> {
        val column = anchor.ordinal % 3; val row = anchor.ordinal / 3
        return (width - oldWidth) * column / 2 to (height - oldHeight) * row / 2
    }
}

/** Enlarges pixels to [width] × [height] better than interpolation (super resolution). */
fun interface RasterEnlarger {
    fun enlarge(source: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot, width: Int, height: Int, cancelled: () -> Boolean): app.inkloom.engine.v5.surface.PixelTileSurface
}

data class PageGeometryEdit(val before: InkPage, val after: InkPage,
    /** Undo and redo: everything recorded since is undone, so the edit goes in or back whatever was saved meanwhile. */
    val replay: Boolean = false) {
    init { require(before.id == after.id) }
    /** The canvas's live surfaces on either side of this edit, while an undo step still holds them. */
    internal var liveBefore: Map<String, java.lang.ref.WeakReference<app.inkloom.engine.v5.surface.PixelTileSurface>> = emptyMap()
    internal var liveAfter: Map<String, java.lang.ref.WeakReference<app.inkloom.engine.v5.surface.PixelTileSurface>> = emptyMap()

    /** Layers whose pixels this edit replaces; all of them when the page's visible area changes. */
    fun replacedRasterLayers(): Set<String> {
        val was = before.layers.filter { it.isPaintSurfaceLayer() }.associateBy { it.id }
        val now = after.layers.filter { it.isPaintSurfaceLayer() }.associateBy { it.id }
        if (before.width != after.width || before.height != after.height || before.crop != after.crop) return was.keys + now.keys
        return (was.keys + now.keys).filterTo(mutableSetOf()) { id ->
            val old = was[id]; val new = now[id]
            old == null || new == null || old.rasterTileSurface != new.rasterTileSurface ||
                old.rasterRotationQuarterTurns.mod(4) != new.rasterRotationQuarterTurns.mod(4)
        }
    }

    /**
     * The page as it is about to change must be the one this edit left (or started from). The search indexes, which
     * are filled in on their own after a change and check themselves against the page's content, do not count.
     */
    fun apply(current: InkPage, undo: Boolean): InkPage? =
        when {
            current.withoutIndexes() == (if (undo) after else before).withoutIndexes() -> if (undo) before else after
            replay -> replayed(current, if (undo) after else before, if (undo) before else after)
            else -> null
        }

    /**
     * [current] with only what this edit changes between [from] and [to]. A layer drawn on and undone since has the
     * same pixels under another reference, and names or tags may have changed without being an undo step.
     */
    private fun replayed(current: InkPage, from: InkPage, to: InkPage): InkPage? {
        if (current.id != from.id || current.width != from.width || current.height != from.height) return null
        val currentLayers = current.layers.associateBy { it.id }
        val fromLayers = from.layers.associateBy { it.id }
        fun InkLayer.withoutPixels() = copy(rasterTileSurface = null, rasterRotationQuarterTurns = 0, vector = null)
        val known = fromLayers.keys + to.layers.map { it.id }
        val layers = to.layers.map { target ->
            val now = currentLayers[target.id]; val was = fromLayers[target.id]
            if (now == null || was == null) return@map target
            // A layer still empty has no reference on either side, yet what was drawn since fits only the page it was drawn on.
            val samePixels = from.width == to.width && from.height == to.height && was.rasterTileSurface == target.rasterTileSurface && was.rasterRotationQuarterTurns == target.rasterRotationQuarterTurns
            val pixels = if (samePixels) now else target
            (if (was.withoutPixels() == target.withoutPixels()) now else target).copy(
                rasterTileSurface = pixels.rasterTileSurface, rasterRotationQuarterTurns = pixels.rasterRotationQuarterTurns,
                vector = if (was.vector == target.vector) now.vector else target.vector)
        } + current.layers.filter { it.id !in known }
        val elements = if (from.elements == to.elements) current.elements else to.elements
        fun InkPage.rest() = withoutIndexes().copy(layers = emptyList(), elements = emptyList())
        return (if (from.rest() == to.rest()) current else to.copy(title = current.title, customNumber = current.customNumber,
            tags = current.tags, outlineLevel = current.outlineLevel, outlineCollapsed = current.outlineCollapsed,
            bookmarked = current.bookmarked, transport = current.transport)).copy(layers = layers, elements = elements)
    }

    private fun InkPage.withoutIndexes() = copy(recognizedTextBlocks = emptyList(), handwritingIndexFingerprint = "", imageOcrFingerprint = "")
}

class PreparedPageGeometry(val edit: PageGeometryEdit, private val release: () -> Unit) : AutoCloseable {
    override fun close() = release()
}

data class PageRasterExportOptions(val width: Int? = null, val height: Int? = null, val includeBackground: Boolean = true,
    val format: RasterFileFormat = RasterFileFormat.PNG, val quality: Int = 95,
    /** Off by default: draft layers are left out. */
    val includeDraftLayers: Boolean = false,
    /** Tile size for a Tiled map export, in pixels. */
    val tileSize: Int = 16,
    /** Output colour of flat PNG, JPEG and TIFF and of PSD/PSB; other layered and CMYK formats stay in colour. */
    val colorMode: ExportColorMode = ExportColorMode.COLOR,
    /** How monochrome output turns shades into black and white. */
    val monochrome: MonochromeOptions = MonochromeOptions(),
    /** PSD and PSB: 16 bits per channel instead of 8. */
    val deepColor: Boolean = false,
    /** Batch export: each two-page spread is written as its two pages. */
    val splitSpreads: Boolean = false,
    /** Resolution written into TIFF and BMP; null keeps the page's. */
    val dpi: Float? = null,
    /** Comic pages: the crop marks, inner border and safety margin drawn into the image. */
    val comicMarks: ComicMarks = ComicMarks.NONE,
    /** Batch export: the page range, file name prefix and the Output image items. */
    val pageOutput: PageOutputOptions = PageOutputOptions(),
    /** Embed ICC profile: PNG, JPEG, TIFF, PSD and PSB carry the profile their colours are in. */
    val embedProfile: Boolean = true,
    /** Export range for a comic page: the entire page, or cropped to the crop marks or the bleed. */
    val exportRange: ExportRange = ExportRange.PAGE)

/** How the export size is given, as Output size: a scale of the page, pixels, or a resolution. */
@Serializable enum class ExportSizeMode { SCALE, PIXELS, DPI }

/** Export pixel sizes from the page's size and resolution (Output size). */
object ExportSizing {
    const val MAX_SIDE = 8192
    val scaleRange = 1f..1000f
    val dpiRange = 1f..2400f

    /**
     * The output size for a page of [pageWidth] × [pageHeight] px at [pageDpi]: [scale] percent,
     * [width] × [height] px, or the page's print size at [dpi]; null when out of range.
     */
    fun pixels(mode: ExportSizeMode, pageWidth: Float, pageHeight: Float, pageDpi: Float,
               scale: Float = 100f, width: Int = 0, height: Int = 0, dpi: Float = pageDpi): Pair<Int, Int>? {
        val factor = when (mode) {
            ExportSizeMode.SCALE -> scale.takeIf { it.isFinite() && it in scaleRange }?.div(100f)
            ExportSizeMode.DPI -> dpi.takeIf { it.isFinite() && it in dpiRange && pageDpi > 0f }?.div(pageDpi)
            ExportSizeMode.PIXELS -> null
        }
        val (w, h) = if (factor != null) (pageWidth * factor).roundToInt() to (pageHeight * factor).roundToInt()
            else if (mode == ExportSizeMode.PIXELS) width to height else return null
        return (w to h).takeIf { w in 1..MAX_SIDE && h in 1..MAX_SIDE }
    }

    /** The other side for [side] px, keeping the page's proportions. */
    fun matching(side: Int, from: Float, to: Float): Int = if (from <= 0f) side else (side * to / from).roundToInt().coerceAtLeast(1)
}

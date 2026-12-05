package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import app.inkloom.document.LineArtMagnet
import app.inkloom.engine.v5.raster.ReferenceLineBarrier
import app.inkloom.settings.LassoMagnetTool
import app.inkloom.settings.lassoMagnet
import kotlin.math.max
import kotlin.math.roundToInt

/** One stroke's Magnetic lasso: the line art to snap to and how far it reaches, in screen pixels. */
internal class LassoMagnetSnap(val magnet: LineArtMagnet, val reachPx: Float,
    val target: app.inkloom.settings.LassoMagnetTarget = app.inkloom.settings.LassoMagnetTarget.ALL)

/** The line art a magnetic lasso snaps to, kept until the layers it was made from change. */
internal object LassoMagnets {
    private const val MAX_SIDE = 2048
    private var key: List<Any?>? = null
    private var made: LineArtMagnet? = null

    /** The Lasso settings the selection tool's lasso draws with: its own, or the Magnetic lasso sub tool's. */
    fun selectionTool(): LassoMagnetTool = selectionTool(ActiveCanvasPreferences.value.magneticLasso)

    fun selectionTool(settings: app.inkloom.settings.AppSettings): LassoMagnetTool =
        selectionTool(app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences).magneticLasso)

    private fun selectionTool(magnetic: Boolean) = if (magnetic) LassoMagnetTool.MAGNETIC_LASSO else LassoMagnetTool.LASSO

    /** CSP: the lines of the reference layers, or the editing layer's when there are none or they are empty. */
    fun of(view: InkCanvasView, vectorPaths: Boolean): LineArtMagnet? {
        val shown = view.layerOrder.toSet()
        val references = view.referenceLayerIds.filterTo(linkedSetOf()) { shown.isEmpty() || it in shown }
        return references.takeIf { it.isNotEmpty() }?.let { build(view, it, vectorPaths, requireLines = true) }
            ?: build(view, setOf(view.activeLayerId), vectorPaths, requireLines = false)
    }

    private fun build(view: InkCanvasView, layerIds: Set<String>, vectorPaths: Boolean, requireLines: Boolean): LineArtMagnet? {
        val scale = minOf(1f, MAX_SIDE / max(view.pageModelWidth, view.pageModelHeight).coerceAtLeast(1f))
        val w = (view.pageModelWidth * scale).roundToInt().coerceAtLeast(1)
        val h = (view.pageModelHeight * scale).roundToInt().coerceAtLeast(1)
        // Snap to vector paths: a vector layer gives its centre lines instead of its pixels.
        val vectors = if (vectorPaths) layerIds.mapNotNull { id -> view.vectorContent(id)?.let { id to it } }.toMap() else emptyMap()
        val crop = view.vectorPageCrop
        val nextKey = listOf(w, h, vectorPaths, requireLines, crop) + layerIds.flatMap { id ->
            listOf(id, view.rasterTileSurfaceFor(id)?.revision, view.vectorContent(id)?.let(System::identityHashCode))
        }
        if (nextKey == key) return made
        val paths = vectors.values.flatMap { content -> visiblePaths(content.strokes, crop) }
        val ink = render(view, layerIds - vectors.keys, w, h)
        val result = if (requireLines && paths.isEmpty() && ink.none { (it.toInt() and 0xff) >= LineArtMagnet.INK_THRESHOLD }) null
            else LineArtMagnet(w, h, ink, paths)
        key = nextKey; made = result
        return result
    }

    /**
     * [strokes]' centre lines in fractions of the visible (cropped) page, where the pen and the ink map
     * are; the lines themselves keep whole-page fractions.
     */
    fun visiblePaths(strokes: List<app.inkloom.document.VectorStroke>, crop: app.inkloom.document.PageCrop): List<FloatArray> =
        strokes.filter { it.pointCount >= 2 }.map { s ->
            FloatArray(s.pointCount * 2) { if (it % 2 == 0) app.inkloom.document.FrameCrop.projectX(s.x(it / 2), crop) else app.inkloom.document.FrameCrop.projectY(s.y(it / 2), crop) }
        }

    private fun render(view: InkCanvasView, layerIds: Set<String>, w: Int, h: Int): ByteArray {
        val ink = ByteArray(w * h)
        if (layerIds.isEmpty()) return ink
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            view.drawLayersOnly(Canvas(bitmap), layerIds, w, h)
            val row = IntArray(w)
            for (y in 0 until h) {
                bitmap.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w) ink[y * w + x] = ReferenceLineBarrier.inkOf(row[x]).toByte()
            }
        } finally { bitmap.recycle() }
        return ink
    }
}

/** The Magnetic lasso for a stroke drawn with [tool]'s Lasso settings, or null when its magnet is off. */
internal fun InkCanvasView.lassoMagnetFor(tool: LassoMagnetTool?): LassoMagnetSnap? {
    val settings = ActiveCanvasPreferences.value.lassoMagnet(tool ?: return null)
    if (!settings.on) return null
    return LassoMagnets.of(this, settings.vectorPaths)?.let { LassoMagnetSnap(it, settings.reachPx, settings.target) }
}

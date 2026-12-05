package app.inkloom.document

import android.graphics.Bitmap
import android.util.LruCache
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.tools.VectorLayerRenderer
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush

/**
 * CSP's Rough rounded balloon line: the balloon's outline painted as one closed line through a
 * brush program whose dabs change size at random and have a soft edge, so the line reads as drawn
 * by hand. The same balloon always paints the same dabs (the seed is its id).
 */
object RoughBalloonLine {
    /** The brush the line is painted with: random size between 45 % and full, a soft tip, close dabs. */
    val preset: BrushPresetV5 by lazy {
        BrushPresetV5Import.requirePreset(BrushPresetV5Import.convertDecodedSource(ImportedBrush(
            id = "inkloom-rough-balloon", name = "Rough balloon", format = BrushFormat.SUT, compatibility = Compatibility.HIGH,
            sizeBytes = 0, report = emptyList(), hardness = .55f, spacing = .06f, sizePressureEnabled = false,
            sizeSecondaryDynamics = BrushSecondaryDynamics(randomEnabled = true, randomMinimum = .45f),
        )))
    }

    private const val MAX_SIDE = 4096
    private val cache = LruCache<String, Bitmap>(8)

    /**
     * The line for [outlines] (closed, in pixels of a [width] × [height] box), [lineWidth] page
     * units at [scale] pixels per unit, as a bitmap [margin] pixels larger on every side; null when it is empty.
     */
    fun bitmap(balloon: PageElement.Balloon, outlines: List<List<ShapeVertex>>, width: Float, height: Float, scale: Float): Pair<Bitmap, Float>? {
        if (outlines.isEmpty() || balloon.lineWidth <= 0f || width <= 0f || height <= 0f) return null
        val margin = balloon.lineWidth * scale * 1.5f + 2f
        val fit = minOf(1f, MAX_SIDE / (maxOf(width, height) + 2 * margin))
        val w = ((width + 2 * margin) * fit).toInt().coerceAtLeast(1)
        val h = ((height + 2 * margin) * fit).toInt().coerceAtLeast(1)
        val key = "${balloon.id}:${outlines.hashCode()}:$w:$h:${balloon.lineWidth}:${balloon.lineArgb}:$scale"
        cache.get(key)?.let { return it to margin }
        val frame = VectorFrame(w, h, scale * fit)
        val strokes = outlines.filter { it.size >= 3 }.mapIndexed { index, outline ->
            val points = (outline + outline.first()).flatMap { listOf((it.x + margin) * fit / w, (it.y + margin) * fit / h, 1f) }
            val id = "${balloon.id}-rough-$index"
            VectorStroke(id = id, points = points, colorArgb = balloon.lineArgb.toInt(), diameter = balloon.lineWidth,
                brush = VectorStrokeBrush.of(preset, VectorStrokeBrush.seedFor(id)))
        }
        val surface = VectorLayerRenderer.render(VectorLayerContent(strokes), frame)
        val bitmap = PixelTileBitmapAdapter.render(surface.snapshot(), targetWidth = (w / fit).toInt().coerceAtLeast(1),
            targetHeight = (h / fit).toInt().coerceAtLeast(1))
        cache.put(key, bitmap)
        return bitmap to margin
    }
}

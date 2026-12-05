package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import app.inkloom.engine.v5.surface.PixelTileSurface

/**
 * CSP's Object tool > Always show frame: a guide frame around the drawn area of the selected layers
 * (around all of them together when several are selected). Each layer's drawn area is kept per
 * surface revision, so the frame costs nothing while nothing is drawn.
 */
internal class ObjectFrameGuide {
    private val cache = HashMap<String, Pair<Long, FloatArray?>>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE02F80ED.toInt() }

    /** The drawn area of [layerIds] in view pixels (left, top, right, bottom), or null when nothing is drawn. */
    fun bounds(layerIds: Collection<String>, surfaceFor: (String) -> PixelTileSurface?, width: Int, height: Int): FloatArray? {
        cache.keys.retainAll(layerIds.toSet())
        var out: FloatArray? = null
        layerIds.forEach { id ->
            val surface = surfaceFor(id) ?: return@forEach
            val box = cache[id]?.takeIf { it.first == surface.revision }?.second ?: run {
                val sx = width / surface.logicalWidth.coerceAtLeast(1).toFloat(); val sy = height / surface.logicalHeight.coerceAtLeast(1).toFloat()
                app.inkloom.engine.v5.tools.selectionContentBounds(surface.snapshot())
                    ?.let { floatArrayOf(it.left * sx, it.top * sy, it.right * sx, it.bottom * sy) }
                    .also { cache[id] = surface.revision to it }
            } ?: return@forEach
            out = out?.let { floatArrayOf(minOf(it[0], box[0]), minOf(it[1], box[1]), maxOf(it[2], box[2]), maxOf(it[3], box[3])) } ?: box
        }
        return out
    }

    fun draw(canvas: Canvas, box: FloatArray, stroke: Float) {
        paint.strokeWidth = stroke
        paint.pathEffect = DashPathEffect(floatArrayOf(stroke * 6f, stroke * 4f), 0f)
        canvas.drawRect(box[0], box[1], box[2], box[3], paint)
    }
}

package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.settings.AnimationPreferences

/**
 * Draws CSP's camera path, field guides and all layer borders on the page, with Preferences >
 * Animation's colours: one colour, or first to final colour along the frames (Display in different
 * colors); field guides fade from first to last and their corners join frame to frame (Show lines).
 */
internal object AnimationGuidePainter {
    fun draw(canvas: Canvas, path: FloatArray?, guides: List<FloatArray>, borders: List<FloatArray>, look: AnimationPreferences,
             width: Float, height: Float, stroke: Float) {
        val menu = look.menu
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke }
        val opacity = look.cameraPathOpacity.coerceIn(0f, 1f)
        fun color(t: Float): Int = if (menu.pathDifferentColors) mix(menu.pathFirstColor.toInt(), menu.pathFinalColor.toInt(), t) else look.cameraPathColor.toInt()
        path?.takeIf { it.size >= 4 }?.let { points ->
            val count = points.size / 2
            for (i in 1 until count) {
                paint.color = color((i - 1f) / (count - 1).coerceAtLeast(1)); paint.alpha = (opacity * 255).toInt()
                canvas.drawLine(points[2 * i - 2] * width, points[2 * i - 1] * height, points[2 * i] * width, points[2 * i + 1] * height, paint)
            }
        }
        if (guides.isNotEmpty()) {
            paint.strokeWidth = stroke * .75f
            val outline = Path()
            guides.forEachIndexed { i, c ->
                val t = i.toFloat() / (guides.size - 1).coerceAtLeast(1)
                paint.color = color(t)
                paint.alpha = (255 * opacity * (if (menu.pathDifferentColors) 1f else 1f - .7f * t)).toInt()
                outline.reset(); outline.moveTo(c[0] * width, c[1] * height)
                for (k in 1 until 4) outline.lineTo(c[2 * k] * width, c[2 * k + 1] * height)
                outline.close(); canvas.drawPath(outline, paint)
                // Show lines: each corner joined to the same corner of the next field guide.
                if (menu.pathLines) guides.getOrNull(i + 1)?.let { n ->
                    for (k in 0 until 4) canvas.drawLine(c[2 * k] * width, c[2 * k + 1] * height, n[2 * k] * width, n[2 * k + 1] * height, paint)
                }
            }
        }
        if (borders.isNotEmpty()) {
            paint.strokeWidth = stroke * .75f
            paint.color = menu.borderColor.toInt(); paint.alpha = (255 * menu.borderOpacity.coerceIn(0f, 1f)).toInt()
            val outline = Path()
            borders.forEach { c ->
                outline.reset(); outline.moveTo(c[0] * width, c[1] * height)
                for (k in 1 until 4) outline.lineTo(c[2 * k] * width, c[2 * k + 1] * height)
                outline.close(); canvas.drawPath(outline, paint)
            }
        }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) + (((b shr shift) and 0xFF) - ((a shr shift) and 0xFF)) * t).toInt().coerceIn(0, 255) shl shift
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
}

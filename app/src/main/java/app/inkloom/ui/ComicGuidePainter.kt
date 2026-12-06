package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.ui.graphics.toArgb
import app.inkloom.document.ComicPageFrames
import app.inkloom.document.ComicPageLayout
import app.inkloom.document.ComicRect
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.MutedInk

/**
 * Draws a comic page's marks as hairlines, each when its View switch is on: crop marks (the trim
 * line and its corner marks through the bleed), the bleed edge muted, the inner border solid and
 * the safety margin dashed.
 */
internal class ComicGuidePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC333333.toInt() }
    private var dash = 0f
    private var dashEffect: DashPathEffect? = null

    /** [frames] are fractions of a page drawn [width] × [height]; [hairline] is one screen pixel-ish in canvas units. */
    fun draw(canvas: Canvas, frames: ComicPageFrames?, width: Float, height: Float, hairline: Float) {
        if (frames == null || width <= 0f || height <= 0f) return
        val shown = frames.shown
        // Preferences > Ruler/Unit's crop mark, inner border and safety margin colours.
        val look = ActiveCanvasPreferences.value
        paint.strokeWidth = hairline
        paint.pathEffect = null
        if (shown.bleed) {
            paint.color = withAlpha(MutedInk.toArgb(), 170)
            drawRect(canvas, frames.bleed, width, height)
        }
        if (shown.cropMarks) {
            paint.color = guideColor(look.cropMarkColor, look.display.rulerOpacity)
            drawRect(canvas, frames.trim, width, height)
            ComicPageLayout.cropMarks(frames).forEach { (x1, y1, x2, y2) -> canvas.drawLine(x1 * width, y1 * height, x2 * width, y2 * height, paint) }
            frames.fold?.let { x -> canvas.drawLine(x * width, frames.trim.top * height, x * width, frames.trim.bottom * height, paint) }
            frames.spine?.toList()?.forEach { x -> canvas.drawLine(x * width, frames.bleed.top * height, x * width, frames.bleed.bottom * height, paint) }
        }
        // The folio and story information, as they will print.
        frames.labels.forEach { label ->
            text.textSize = (label.size * height).coerceAtLeast(1f)
            text.textAlign = when (label.align) {
                app.inkloom.document.PageNumberAlign.LEFT -> Paint.Align.LEFT
                app.inkloom.document.PageNumberAlign.CENTER -> Paint.Align.CENTER
                app.inkloom.document.PageNumberAlign.RIGHT -> Paint.Align.RIGHT
            }
            canvas.drawText(label.text, label.x * width, label.centerY * height + text.textSize * .35f, text)
        }
        if (shown.innerBorder) {
            paint.color = guideColor(look.innerBorderColor, look.display.rulerOpacity)
            frames.inner?.let { drawRect(canvas, it, width, height) }
            frames.secondInner?.let { drawRect(canvas, it, width, height) }
        }
        if (shown.safetyMargin) {
            paint.color = guideColor(look.safetyMarginColor, look.display.rulerOpacity)
            paint.pathEffect = dashes(hairline * 6f)
            drawRect(canvas, frames.safe, width, height)
            frames.secondSafe?.let { drawRect(canvas, it, width, height) }
            paint.pathEffect = null
        }
    }

    private fun dashes(length: Float): DashPathEffect {
        if (length != dash || dashEffect == null) { dash = length; dashEffect = DashPathEffect(floatArrayOf(length, length * .7f), 0f) }
        return requireNotNull(dashEffect)
    }

    private fun drawRect(canvas: Canvas, rect: ComicRect, width: Float, height: Float) =
        canvas.drawRect(rect.left * width, rect.top * height, rect.right * width, rect.bottom * height, paint)

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    private companion object {
        /** Navy, the standard colour for page marks. */
        const val INNER_BORDER = 0xFF2B3F7A.toInt()
    }
}

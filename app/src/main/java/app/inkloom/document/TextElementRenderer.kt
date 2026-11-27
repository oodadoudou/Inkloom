package app.inkloom.document

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.File

/** [TextMeasure] backed by a configured [Paint]; the paint's size is changed while measuring. */
class PaintTextMeasure(private val paint: Paint) : TextMeasure {
    private val bounds = Rect()

    override fun width(text: String, size: Float): Float {
        paint.textSize = size
        return paint.measureText(text)
    }

    override fun middle(size: Float): Float {
        paint.textSize = size
        paint.getTextBounds(IDEOGRAPH, 0, IDEOGRAPH.length, bounds)
        return if (bounds.height() > 0) -(bounds.top + bounds.bottom) / 2f else size * .38f
    }

    private companion object { const val IDEOGRAPH = "水" }
}

/** Draws text objects on the canvas and in every export, through [TextLayoutEngine]. */
object TextElementRenderer {
    /** A paint set to the text object's font, for drawing and for measuring. */
    fun paint(text: PageElement.Text, fontsRoot: File): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = TextTypefaces.styled(fontsRoot, text.fontFamily, text.bold, text.italic)
        letterSpacing = text.letterSpacing.coerceIn(-.1f, .5f)
    }

    /** Draws [text] into the box at ([left], [top]); [scale] maps page units to output pixels. */
    fun draw(canvas: Canvas, text: PageElement.Text, left: Float, top: Float, width: Float, height: Float,
             scale: Float, fontsRoot: File) {
        val paint = paint(text, fontsRoot)
        val layout = TextLayoutEngine.layout(TextElementLayout.spec(text, scale, width, height), PaintTextMeasure(paint))
        val alpha = text.opacity.coerceIn(0f, 1f)
        canvas.save()
        canvas.translate(left, top)
        text.backgroundArgb?.let { argb ->
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb.toInt(); this.alpha = (this.alpha * alpha).toInt() }
            canvas.drawRect(0f, 0f, width, height, fill)
        }
        if (text.edgeWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = text.edgeWidth * scale * 2f
            paint.color = text.edgeArgb.toInt()
            paint.alpha = (paint.alpha * alpha).toInt()
            layout.runs.forEach { drawRun(canvas, paint, it, text.underline && !text.vertical) }
        }
        paint.style = Paint.Style.FILL
        paint.color = text.colorArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        layout.runs.forEach { drawRun(canvas, paint, it, text.underline && !text.vertical) }
        canvas.restore()
    }

    private fun drawRun(canvas: Canvas, paint: Paint, run: PlacedRun, underline: Boolean) {
        paint.textSize = run.size
        paint.isUnderlineText = underline && !run.ruby
        val scaled = run.scaleX != 1f || run.scaleY != 1f
        if (!run.sideways && !scaled) { canvas.drawText(run.text, run.x, run.y, paint); return }
        canvas.save()
        canvas.translate(run.x, run.y)
        if (scaled) canvas.scale(run.scaleX, run.scaleY)
        if (run.sideways) canvas.rotate(90f)
        canvas.drawText(run.text, 0f, 0f, paint)
        canvas.restore()
    }
}

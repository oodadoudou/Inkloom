package app.inkloom.document

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.File

/** [TextMeasure] backed by a configured [Paint]; the paint's size is changed while measuring. */
class PaintTextMeasure(private val paint: Paint, private val typeface: (String?) -> android.graphics.Typeface? = { null }) : TextMeasure {
    private val bounds = Rect()

    override fun width(text: String, size: Float): Float {
        paint.textSize = size
        return paint.measureText(text)
    }

    override fun width(text: String, size: Float, font: String?): Float {
        if (font == null) return width(text, size)
        val own = paint.typeface
        paint.typeface = typeface(font) ?: own
        return try { width(text, size) } finally { paint.typeface = own }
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
        // CSP's Skew slants every letter; positive leans right.
        textSkewX = -kotlin.math.tan(Math.toRadians(text.skewDegrees.coerceIn(-SKEW_LIMIT, SKEW_LIMIT).toDouble())).toFloat()
    }

    /** The largest slant CSP's Skew takes, in degrees. */
    const val SKEW_LIMIT = 45f

    /** The typeface a styled run's font reference names, in the text's bold and italic. */
    private fun fontOf(text: PageElement.Text, fontsRoot: File): (String?) -> android.graphics.Typeface? = { font ->
        font?.let { TextTypefaces.styled(fontsRoot, it, text.bold, text.italic) } }

    /** Draws [text] into the box at ([left], [top]); [scale] maps page units to output pixels. */
    fun draw(canvas: Canvas, text: PageElement.Text, left: Float, top: Float, width: Float, height: Float,
             scale: Float, fontsRoot: File) {
        val paint = paint(text, fontsRoot)
        text.circle?.let { circle -> drawCircular(canvas, text, circle, paint, left + width / 2f, top + height / 2f, scale); return }
        val fonts = fontOf(text, fontsRoot)
        val layout = TextLayoutEngine.layout(TextElementLayout.spec(text, scale, width, height), PaintTextMeasure(paint, fonts))
        val ownFace = paint.typeface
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
            layout.runs.forEach { run -> paint.typeface = run.font?.let(fonts) ?: ownFace; drawRun(canvas, paint, run, text.underline && !text.vertical) }
        }
        paint.style = Paint.Style.FILL
        layout.runs.forEach { run ->
            paint.typeface = run.font?.let(fonts) ?: ownFace
            paint.color = (run.colorArgb ?: text.colorArgb).toInt()
            paint.alpha = (paint.alpha * alpha).toInt()
            drawRun(canvas, paint, run, text.underline && !text.vertical)
        }
        canvas.restore()
    }

    /** CSP's Circular text: each letter on the circle round ([cx], [cy]), edge first, then the letters. */
    private fun drawCircular(canvas: Canvas, text: PageElement.Text, circle: TextCircle, paint: Paint, cx: Float, cy: Float, scale: Float) {
        paint.textSize = text.textSize * scale
        val glyphs = CircularTextLayout.place(text.text, circle, scale, text.alignment) { paint.measureText(it) }
        val alpha = text.opacity.coerceIn(0f, 1f)
        fun pass() = glyphs.forEach { glyph ->
            canvas.save()
            canvas.translate(cx + glyph.x, cy + glyph.y)
            canvas.rotate(glyph.degrees)
            canvas.drawText(glyph.text, -glyph.advance / 2f, 0f, paint)
            canvas.restore()
        }
        if (text.edgeWidth > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = text.edgeWidth * scale * 2f
            paint.color = text.edgeArgb.toInt()
            paint.alpha = (paint.alpha * alpha).toInt()
            pass()
        }
        paint.style = Paint.Style.FILL
        paint.color = text.colorArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        pass()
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

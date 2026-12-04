package app.inkloom.document

import android.graphics.Rect
import java.io.File

/** Where a text's letters are drawn, for CSP's Align to text drawing bounds. */
object TextDrawingBounds {
    /** The box round [text]'s drawn letters in page units on a page [pageWidth] × [pageHeight]; null when nothing is drawn. */
    fun of(text: PageElement.Text, pageWidth: Float, pageHeight: Float, fontsRoot: File): SnapBox? {
        if (text.circle != null) return null
        val paint = TextElementRenderer.paint(text, fontsRoot)
        val layout = TextLayoutEngine.layout(TextElementLayout.spec(text, 1f, text.width, text.height), PaintTextMeasure(paint))
        val ink = Rect()
        var left = Float.MAX_VALUE; var top = Float.MAX_VALUE; var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        layout.runs.filter { it.text.isNotBlank() }.forEach { run ->
            paint.textSize = run.size
            paint.getTextBounds(run.text, 0, run.text.length, ink)
            val l = ink.left * run.scaleX; val r = ink.right * run.scaleX
            val t = ink.top * run.scaleY; val b = ink.bottom * run.scaleY
            // A sideways run is turned 90° clockwise about its start: (u, v) lands at (x − v, y + u).
            val box = if (run.sideways) floatArrayOf(run.x - b, run.y + l, run.x - t, run.y + r) else floatArrayOf(run.x + l, run.y + t, run.x + r, run.y + b)
            left = minOf(left, box[0]); top = minOf(top, box[1]); right = maxOf(right, box[2]); bottom = maxOf(bottom, box[3])
        }
        if (left > right) return null
        val ox = text.x * pageWidth; val oy = text.y * pageHeight
        return SnapBox(ox + left, oy + top, ox + right, oy + bottom)
    }
}

package app.inkloom

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Manga text (wrap, edge, vertical, ruby) and balloons reach the shared page renderer used by the canvas and exports. */
class MangaTextRenderingTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun render(vararg elements: PageElement): Bitmap =
        DocumentAssetService(context).renderPageBitmap(InkPage(width = 800f, height = 400f, elements = elements.toList()), 800)

    /** Bounds (left, top, right, bottom) of pixels that are not white. */
    private fun ink(bitmap: Bitmap, matches: (Int) -> Boolean = { Color.red(it) < 200 }): IntArray {
        var left = Int.MAX_VALUE; var top = Int.MAX_VALUE; var right = -1; var bottom = -1
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) if (matches(bitmap.getPixel(x, y))) {
            left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x); bottom = maxOf(bottom, y)
        }
        return intArrayOf(left, top, right, bottom)
    }

    private val base = PageElement.Text(x = .05f, y = .05f, width = 300f, height = 300f, text = "the quick brown fox jumps", textSize = 40f)

    @Test fun wrappingKeepsTextInsideTheBox() {
        val unwrapped = ink(render(base))
        val wrapped = ink(render(base.copy(wrap = true)))
        assertTrue("unwrapped text runs past the box", unwrapped[2] > 40 + 300)
        assertTrue("wrapped text stays in the box", wrapped[2] <= 40 + 300)
        assertTrue("wrapped text takes several lines", wrapped[3] - wrapped[1] > 80)
    }

    @Test fun textEdgeOutlinesTheGlyphs() {
        val green = { pixel: Int -> Color.green(pixel) > 200 && Color.red(pixel) < 80 && Color.blue(pixel) < 80 }
        assertEquals(-1, ink(render(base), green)[2])
        assertTrue(ink(render(base.copy(edgeWidth = 4f, edgeArgb = 0xFF00FF00)), green)[2] > 0)
    }

    @Test fun verticalTextStandsInColumnsFromTheRight() {
        val text = base.copy(text = "縦書きのテキスト", vertical = true, width = 200f, height = 360f)
        val bounds = ink(render(text))
        assertTrue("one tall column", bounds[3] - bounds[1] > 3 * (bounds[2] - bounds[0]))
        assertTrue("the column sits at the right of the box", bounds[2] > 40 + 150)
    }

    @Test fun rubyAddsSmallTextAboveItsBase() {
        val text = base.copy(text = "漢字", width = 400f)
        val plain = ink(render(text))
        val ruby = ink(render(text.copy(ruby = listOf(RubySpan(0, 2, "かんじ")))))
        assertTrue("ruby adds a line of small text over the base", ruby[3] - ruby[1] > plain[3] - plain[1] + 10)
    }

    @Test fun aBalloonAndItsTailShareOneOutline() {
        val balloon = PageElement.Balloon(x = .1f, y = .1f, width = 200f, height = 100f, shape = BalloonShape.RECTANGLE,
            lineWidth = 4f, tails = listOf(BalloonTail(.5f, 2f)))
        val bitmap = render(balloon)
        // The page renders at 1 px per page unit; the box starts at (80, 40), so its lower edge is y = 140.
        val left = 80f; val top = 40f
        val outline = BalloonGeometry.outline(balloon, 200f, 100f)
        // The two outline corners on the lower edge where the tail's sides cross it bound the join.
        val join = outline.filter { kotlin.math.abs(it.y - 100f) < .01f && it.x in 1f..199f }.map { it.x }.sorted()
        assertEquals(2, join.size)
        val edgeY = (top + 100f).toInt()
        val joinX = (left + (join[0] + join[1]) / 2f).toInt()
        assertTrue("no line where the tail joins", Color.red(bitmap.getPixel(joinX, edgeY)) > 200)
        assertTrue("the body's lower edge is drawn away from the tail",
            Color.red(bitmap.getPixel((left + join[0] / 2f).toInt(), edgeY)) < 100)
        assertTrue("the body's lower edge is drawn past the tail",
            Color.red(bitmap.getPixel((left + (join[1] + 200f) / 2f).toInt(), edgeY)) < 100)
        val tip = outline.maxBy { it.y }
        assertTrue("the tail is outlined at its tip", Color.red(bitmap.getPixel((left + tip.x).toInt(), (top + tip.y - 2f).toInt())) < 160)
    }
}

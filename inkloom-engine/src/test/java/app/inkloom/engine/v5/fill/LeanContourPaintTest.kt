package app.inkloom.engine.v5.fill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** Contour line paint on a crop of the page gives the whole page's result, pixel for pixel. */
class LeanContourPaintTest {
    private val width = 200
    private val height = 260

    /**
     * Comic panels: a frame with a divider (one line running over the whole page), nested rings, a ring
     * with a gap, a soft ring, a black stroke, an open curve, and a ring out past the frame.
     */
    private val page = IntArray(width * height) { index ->
        val x = index % width; val y = index / width
        fun ring(cx: Int, cy: Int, r: Double) = abs(hypot(x - cx.toDouble(), y - cy.toDouble()) - r)
        val frame = (x in 10..189 && y in 10..249) && (x <= 11 || x >= 188 || y <= 11 || y >= 248 || y in 130..131)
        when {
            frame -> 0xFFC03030.toInt()
            ring(100, 70, 40.0) < 1.1 -> 0xFF30A040.toInt()
            ring(100, 70, 15.0) < 1.1 -> 0xFF3040C0.toInt()
            ring(40, 60, 18.0) < 1.1 && !(y in 56..64 && x > 50) -> 0xFF9040A0.toInt()
            ring(70, 190, 30.0) < 1.8 -> ((((1.8 - ring(70, 190, 30.0)) / 1.8 * 255).toInt().coerceIn(1, 255)) shl 24) or 0xE08020
            x in 130..170 && y == 200 -> 0xFF000000.toInt()
            y in 160..230 && abs(x - 150 - (y - 195) * (y - 195) / 60) < 1 -> 0xFF208080.toInt()
            ring(5, 255, 3.0) < 1.0 -> 0xFF606060.toInt()
            else -> 0
        }
    }

    private val seeds = listOf(100 to 70, 100 to 40, 100 to 115, 40 to 60, 160 to 30, 70 to 190, 70 to 222, 150 to 210, 160 to 240, 5 to 255, 2 to 2, 100 to 10)

    private val optionSets = buildList {
        for (gap in listOf(0, 2, 5)) for (scale in listOf(0, 2, -1)) for (flags in 0 until 4) add(ContourPaintOptions(
            tolerance = if (flags == 3) .4f else .1f, closeGapPixels = gap, areaScalingPixels = scale,
            antiAlias = flags and 1 != 0, blackAsContour = flags == 2, transparentAsContour = flags and 2 != 0,
        ))
    }

    private val rows = LeanContourPaint.Rows { top, count, into -> System.arraycopy(page, top * width, into, 0, count * width) }
    private val region = LeanContourPaint.Region { left, top, w, h ->
        IntArray(w * h) { page[(top + it / w) * width + left + it % w] }
    }

    @Test fun aCropPaintsWhatTheWholePagePaints() {
        var cropped = 0
        var painted = 0
        for (options in optionSets) for ((x, y) in seeds) {
            val whole = ContourLinePaint.paint(page, width, height, x, y, options)
            // Room for about a third of the page at full size.
            val budget = width.toLong() * height * LeanContourPaint.CROP_BYTES_PER_PIXEL / 3 + LeanContourPaint.pageBytes(width, height) + 64 * 1024
            val lean = LeanContourPaint.paint(width, height, rows, region, x, y, options, budget)
            val label = "$options at $x,$y"
            when (lean) {
                LeanContourPaint.Outcome.TooLarge -> continue
                LeanContourPaint.Outcome.Nothing -> assertEquals(label, null, whole)
                is LeanContourPaint.Outcome.Painted -> {
                    val result = lean.result
                    assertTrue(label, whole != null)
                    assertEquals(label, listOf(whole!!.left, whole.top, whole.right, whole.bottom), listOf(result.left, result.top, result.right, result.bottom))
                    val onPage = IntArray(width * height)
                    for (index in result.colors.indices) {
                        onPage[(result.originY + index / result.width) * width + result.originX + index % result.width] = result.colors[index]
                    }
                    assertEquals(label, whole.colors.toList(), onPage.toList())
                    painted++
                    if (result.width < width || result.height < height) cropped++
                }
            }
        }
        assertTrue("painted $painted", painted > 100)
        assertTrue("cropped $cropped", cropped > 100)
    }
}

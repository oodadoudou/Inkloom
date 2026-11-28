package app.inkloom.ui

import app.inkloom.document.FigureGeometry
import app.inkloom.document.FigureKind
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AppSettingsBackupCodec
import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** CSP's Figure Tool property for Direct draw, judged by the outline and the pixels it fills. */
class FigureToolPropertiesTest {
    private val tap = 4f

    private fun figure(kind: FigureKind, options: FigureOptions = FigureOptions()) =
        FigureToolController().apply { this.kind = kind; this.options = options }

    private fun FigureToolController.drag(x0: Float, y0: Float, x1: Float, y1: Float, shift: Boolean = false): FigureToolController.Step {
        down(x0, y0)
        move((x0 + x1) / 2f, (y0 + y1) / 2f, shift)
        return up(x1, y1, 0L, tap, shift)
    }

    /** left, top, right, bottom of [outline]. */
    private fun bounds(outline: FloatArray): List<Float> {
        val xs = outline.filterIndexed { i, _ -> i % 2 == 0 }
        val ys = outline.filterIndexed { i, _ -> i % 2 == 1 }
        return listOf(xs.min(), ys.min(), xs.max(), ys.max())
    }

    private fun assertBounds(expected: List<Float>, outline: FloatArray, tolerance: Float = .01f) =
        bounds(outline).zip(expected).forEach { (actual, wanted) -> assertEquals(wanted, actual, tolerance) }

    private fun committed(step: FigureToolController.Step) = (step as FigureToolController.Step.Commit).outline

    @Test fun `start from center grows the figure round the first contact`() {
        val rect = committed(figure(FigureKind.RECTANGLE, FigureOptions(startFromCenter = true)).drag(50f, 50f, 70f, 60f))
        assertBounds(listOf(30f, 40f, 70f, 60f), rect)
        val ellipse = committed(figure(FigureKind.ELLIPSE, FigureOptions(startFromCenter = true)).drag(50f, 50f, 30f, 45f))
        assertBounds(listOf(30f, 45f, 70f, 55f), ellipse, tolerance = .5f)
    }

    @Test fun `shift makes a square, a circle and a line at 45 degree steps`() {
        assertBounds(listOf(0f, 0f, 80f, 80f), committed(figure(FigureKind.RECTANGLE).drag(0f, 0f, 80f, 30f, shift = true)))
        assertBounds(listOf(0f, 0f, 60f, 60f), committed(figure(FigureKind.ELLIPSE).drag(0f, 0f, 20f, 60f, shift = true)), tolerance = .5f)
        val line = committed(figure(FigureKind.LINE).drag(0f, 0f, 100f, 10f, shift = true))
        assertEquals(0f, line[3], .01f)
        val diagonal = committed(figure(FigureKind.LINE).drag(0f, 0f, 100f, 90f, shift = true))
        assertEquals(diagonal[2], diagonal[3], .01f)
    }

    @Test fun `aspect type keeps a ratio or a fixed size`() {
        val ratio = committed(figure(FigureKind.RECTANGLE, FigureOptions(aspect = FigureAspect.RATIO, aspectWidth = 2f, aspectHeight = 1f))
            .drag(10f, 10f, 50f, 15f))
        assertBounds(listOf(10f, 10f, 50f, 30f), ratio)
        val sized = committed(figure(FigureKind.RECTANGLE, FigureOptions(aspect = FigureAspect.SIZE, aspectWidth = 30f, aspectHeight = 12f))
            .drag(10f, 10f, 90f, 90f))
        assertBounds(listOf(10f, 10f, 40f, 22f), sized)
    }

    @Test fun `round corners leave the corner pixels empty and the middle full`() {
        val square = FigureGeometry.dragged(FigureKind.RECTANGLE, 0f, 0f, 40f, 40f)
        val round = FigureGeometry.dragged(FigureKind.RECTANGLE, 0f, 0f, 40f, 40f, roundness = 1f)
        val (squareBounds, squareFill) = requireNotNull(FigureGeometry.fillCoverage(square, 40, 40))
        val (roundBounds, roundFill) = requireNotNull(FigureGeometry.fillCoverage(round, 40, 40))
        fun at(bounds: IntArray, fill: ByteArray, x: Int, y: Int) = fill[(y - bounds[1]) * (bounds[2] - bounds[0]) + x - bounds[0]].toInt() and 0xff
        assertEquals(255, at(squareBounds, squareFill, 1, 1))
        assertEquals(0, at(roundBounds, roundFill, 1, 1))
        assertEquals(255, at(roundBounds, roundFill, 20, 20))
        // The polygon rounds too, and its edge is anti-aliased.
        val polygon = FigureGeometry.dragged(FigureKind.POLYGON, 0f, 0f, 40f, 40f, sides = 4, roundness = .8f)
        val (_, polygonFill) = requireNotNull(FigureGeometry.fillCoverage(polygon, 40, 40))
        assertTrue(polygonFill.any { (it.toInt() and 0xff) in 1..254 })
    }

    @Test fun `corners by length cut each corner back by that many pixels, at most half an edge`() {
        fun touches(outline: FloatArray, x: Float, y: Float) = (0 until outline.size / 2).any { i -> abs(outline[i * 2] - x) < .01f && abs(outline[i * 2 + 1] - y) < .01f }
        val six = committed(figure(FigureKind.RECTANGLE, FigureOptions(cornerByLength = true, cornerLength = 6f)).drag(0f, 0f, 40f, 20f))
        assertTrue(touches(six, 6f, 0f) && touches(six, 0f, 6f) && touches(six, 34f, 0f))
        assertFalse("the corner itself is cut away", touches(six, 0f, 0f))
        val tooLong = committed(figure(FigureKind.RECTANGLE, FigureOptions(cornerByLength = true, cornerLength = 50f)).drag(0f, 0f, 40f, 20f))
        assertTrue("a length past half the short edge stops there", touches(tooLong, 0f, 10f) && touches(tooLong, 10f, 0f))
    }

    @Test fun `with adjust angle a lift only fixes the figure and a second drag turns it, snapped`() {
        val figure = figure(FigureKind.RECTANGLE, FigureOptions(adjustAngle = true, snapAngleDegrees = 30f))
        val fixed = figure.drag(0f, 0f, 40f, 20f)
        assertTrue("lifting must not commit", fixed is FigureToolController.Step.Preview)
        assertTrue(figure.awaitingTurn)
        // From the right of the centre (20, 10) to just short of below it: about 85°, snapped to 90°.
        figure.down(60f, 10f)
        figure.move(23f, 50f)
        val turned = committed(figure.up(23.5f, 50f, 0L, tap))
        assertBounds(listOf(10f, -10f, 30f, 30f), turned, tolerance = .05f)
        assertFalse(figure.awaitingTurn)
    }

    @Test fun `line and fill decide what a figure paints, and lasso fill only fills`() {
        assertTrue(figure(FigureKind.RECTANGLE).paintsLine)
        assertFalse(figure(FigureKind.RECTANGLE).paintsFill)
        val both = figure(FigureKind.ELLIPSE, FigureOptions(lineFill = FigureLineFill.BOTH))
        assertTrue(both.paintsLine && both.paintsFill)
        val fill = figure(FigureKind.POLYGON, FigureOptions(lineFill = FigureLineFill.FILL))
        assertTrue(fill.paintsFill && !fill.paintsLine)
        val lasso = figure(FigureKind.LASSO_FILL)
        assertTrue(lasso.paintsFill && !lasso.paintsLine)
        lasso.down(10f, 10f)
        listOf(40f to 10f, 40f to 40f, 10f to 40f).forEach { (x, y) -> lasso.move(x, y) }
        val outline = committed(lasso.up(10f, 40f, 0L, tap))
        assertEquals(outline[0], outline[outline.size - 2], 0f)
        val (bounds, coverage) = requireNotNull(FigureGeometry.fillCoverage(outline, 64, 64))
        assertEquals(255, coverage[(25 - bounds[1]) * (bounds[2] - bounds[0]) + 25 - bounds[0]].toInt() and 0xff)
    }

    @Test fun `figure settings survive the settings backup`() {
        val options = FigureOptions(lineFill = FigureLineFill.BOTH, cornerRoundness = .4f, startFromCenter = true,
            aspect = FigureAspect.SIZE, aspectWidth = 120f, aspectHeight = 80f, adjustAngle = true, snapAngleDegrees = 15f)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(figureOptions = options))).getOrThrow()
        assertEquals(options, restored.settings.figureOptions)
        assertTrue(abs(restored.settings.figureOptions.cornerRoundness - .4f) < 1e-6f)
    }
}

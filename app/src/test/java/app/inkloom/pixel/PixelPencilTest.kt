package app.inkloom.pixel

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.input.InputPhase
import app.inkloom.engine.v5.input.InputSample
import app.inkloom.engine.v5.input.InputTool
import app.inkloom.engine.v5.raster.PaintOpContext
import app.inkloom.engine.v5.stroke.DirectStrokeSession
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelPencilTest {
    private val red = 0xFFCC2020.toInt()

    private fun stroke(surface: PixelTileSurface, pencil: PixelPencil, vararg points: Pair<Float, Float>, id: Long = 1L) {
        val paint = PixelPaintOp(surface, pencil).begin(PaintOpContext(id, surface.revision, "pixel-test"))
        val session = DirectStrokeSession(id, 1f)
        points.forEachIndexed { index, (x, y) ->
            val phase = when (index) { 0 -> InputPhase.DOWN; points.lastIndex -> InputPhase.UP; else -> InputPhase.MOVE }
            val sample = InputSample(index.toLong(), phase, InputTool.STYLUS, DocumentPoint(x, y), index.toLong(), index.toLong(), 1f, 0f, 0f)
            when (index) {
                0 -> paint.apply(session.begin(sample))
                points.lastIndex -> paint.finish(session.finish(sample))
                else -> paint.apply(session.append(app.inkloom.engine.v5.input.InputSampleBatch.owned(listOf(sample))))
            }
        }
        (paint as app.inkloom.engine.v5.raster.PublishablePaintOpSession).publish().record.close()
    }

    private fun alphas(surface: PixelTileSurface, y: Int, xs: IntRange) = xs.map { surface.pixelAt(it, y) ushr 24 }

    @Test fun aStrokeSetsWholeOpaquePixelsAndNothingBetween() {
        val surface = PixelTileSurface(16, 16)
        stroke(surface, PixelPencil(red, 1, PixelShape.ROUND), 2.4f to 5.6f, 9.9f to 5.1f)
        assertEquals(List(8) { 255 }, alphas(surface, 5, 2..9))
        // No soft edge: the rows above and below stay empty.
        assertTrue(alphas(surface, 4, 0..15).all { it == 0 })
        assertTrue(alphas(surface, 6, 0..15).all { it == 0 })
        assertEquals(red, surface.pixelAt(6, 5))
    }

    @Test fun theEraserClearsWholePixels() {
        val surface = PixelTileSurface(16, 16)
        stroke(surface, PixelPencil(red, 3, PixelShape.SQUARE), 1f to 8f, 14f to 8f)
        stroke(surface, PixelPencil(red, 1, PixelShape.SQUARE, erase = true), 5f to 8f, 5f to 8f, id = 2L)
        assertEquals(0, surface.pixelAt(5, 8) ushr 24)
        assertEquals(255, surface.pixelAt(5, 7) ushr 24)
    }

    @Test fun aSelectionKeepsTheStrokeInside() {
        val surface = PixelTileSurface(8, 8)
        val mask = BooleanArray(64) { it % 8 < 4 }
        stroke(surface, PixelPencil(red, 1, PixelShape.ROUND, mask = mask), .5f to 3.5f, 7.5f to 3.5f)
        assertEquals(listOf(255, 255, 255, 255, 0, 0, 0, 0), alphas(surface, 3, 0..7))
    }

    @Test fun pixelPerfectDropsTheCornersOfSteps() {
        // A diagonal drawn as stairs: with pixel-perfect on, the L corners are not painted.
        val surface = PixelTileSurface(8, 8)
        stroke(surface, PixelPencil(red, 1, PixelShape.ROUND, pixelPerfect = true),
            .5f to .5f, 1.5f to .5f, 1.5f to 1.5f, 2.5f to 1.5f, 2.5f to 2.5f)
        assertFalse("corner (1,0) dropped", surface.pixelAt(1, 0) ushr 24 == 255)
        assertEquals(255, surface.pixelAt(1, 1) ushr 24)
    }

    @Test fun linesFootprintsDitherAndMirrorsAreWholePixels() {
        val line = PixelOps.line(0, 0, 5, 2)
        line.zipWithNext().forEach { (a, b) -> assertTrue(kotlin.math.abs(a.first - b.first) <= 1 && kotlin.math.abs(a.second - b.second) <= 1) }
        assertEquals(9, PixelOps.footprint(3, PixelShape.SQUARE).size)
        assertTrue(PixelOps.footprint(5, PixelShape.ROUND).size < 25)
        assertEquals(8, (0 until 4).sumOf { y -> (0 until 4).count { x -> PixelOps.ditherCovers(x, y, DitherLevel.HALF) } })
        val images = mutableListOf<Pair<Int, Int>>()
        Mirror.of(Symmetry.X, 10, 10).forEach(2, 3, 10, 10) { x, y -> images += x to y }
        assertEquals(listOf(2 to 3, 7 to 3), images)
    }

    @Test fun brushSizesAreWholePixelsAndSelectionsAreReadPerPixel() {
        assertEquals(1, PixelBrushes.size(.4f))
        assertEquals(6, PixelBrushes.size(6.4f))
        assertEquals(32, PixelBrushes.size(200f))
        assertEquals(1, PixelBrushes.size(Float.NaN))
        // A 4 × 4 picture under an 8 × 8 selection whose left half is selected.
        val selected = PixelBrushes.selection(4, 4, 8, 8) { x, _ -> if (x < 4) 255 else 0 }
        assertEquals(listOf(true, true, false, false), (0 until 4).map { selected[it] })
    }

    @Test fun symmetryMirrorsWholePixelsAboutTheGuide() {
        val surface = PixelTileSurface(10, 10)
        val mirror = PixelBrushes.mirror(app.inkloom.model.SymmetryMode.VERTICAL, .5f, .5f, 10, 10)
        stroke(surface, PixelPencil(red, 1, PixelShape.ROUND, mirror = mirror), 1.5f to 4.5f, 1.5f to 4.5f)
        assertEquals(255, surface.pixelAt(1, 4) ushr 24)
        assertEquals("mirrored across the vertical axis", 255, surface.pixelAt(8, 4) ushr 24)
        val quad = PixelTileSurface(10, 10)
        stroke(quad, PixelPencil(red, 1, PixelShape.ROUND, mirror = PixelBrushes.mirror(app.inkloom.model.SymmetryMode.QUADRANT, .5f, .5f, 10, 10)), 1.5f to 2.5f, 1.5f to 2.5f)
        assertEquals(listOf(255, 255, 255, 255), listOf(quad.pixelAt(1, 2), quad.pixelAt(8, 2), quad.pixelAt(1, 7), quad.pixelAt(8, 7)).map { it ushr 24 })
        assertEquals(Mirror.NONE, PixelBrushes.mirror(app.inkloom.model.SymmetryMode.RADIAL_6, .5f, .5f, 10, 10))
    }

    @Test fun wrappedStrokesCarryOnFromTheOppositeEdge() {
        val surface = PixelTileSurface(8, 8)
        stroke(surface, PixelPencil(red, 3, PixelShape.SQUARE, wrap = true), .5f to 4.5f, .5f to 4.5f)
        assertEquals("the brush's left column lands on the right edge", 255, surface.pixelAt(7, 4) ushr 24)
        assertEquals(255, surface.pixelAt(1, 4) ushr 24)
    }
}

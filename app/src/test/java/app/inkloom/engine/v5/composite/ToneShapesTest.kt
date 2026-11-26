package app.inkloom.engine.v5.composite

import app.inkloom.document.ToneDotShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ToneShapesTest {
    /** A 40-pixel cell sampled on a fine grid: true where the dot inks. */
    private fun mask(dot: ToneDotShape, density: Float, offsetX: Float = 0f, offsetY: Float = 0f, size: Int = 40): Array<BooleanArray> =
        Array(size) { y -> BooleanArray(size) { x -> PixelTone.coverage(x + .5f, y + .5f, density, size.toFloat(), 1f, 0f, dot, offsetX, offsetY) >= .5f } }

    private fun inked(mask: Array<BooleanArray>) = mask.sumOf { row -> row.count { it } }

    @Test fun figureDotsCoverTheirDensity() {
        ToneShapes.FIGURES.forEach { dot ->
            listOf(.15f, .35f, .5f, .7f, .9f).forEach { density ->
                assertEquals("$dot $density", density, inked(mask(dot, density)) / 1600f, .04f)
            }
        }
    }

    @Test fun theStarHasFivePointsAndTheEllipseIsWide() {
        // Round the star's middle, the outline crosses in and out of the dot five times each way.
        val star = mask(ToneDotShape.STAR, .3f)
        val ring = (0 until 360).map { a ->
            val r = 13.0; val t = a * PI / 180
            star[(20 + r * sin(t)).toInt()][(20 + r * cos(t)).toInt()]
        }
        assertEquals(10, ring.indices.count { ring[it] != ring[(it + 1) % ring.size] })
        val ellipse = mask(ToneDotShape.ELLIPSE, .3f)
        val across = ellipse[20].count { it }; val down = ellipse.count { it[20] }
        assertTrue("$across vs $down", across > down * 1.3f)
    }

    @Test fun theHeartIsMirroredAndPointsDown() {
        val heart = mask(ToneDotShape.HEART, .3f)
        for (y in 0 until 40) for (x in 0 until 20) assertEquals("$x,$y", heart[y][x], heart[y][39 - x])
        val rows = (0 until 40).filter { y -> heart[y].any { it } }
        val widthAt = { y: Int -> heart[y].count { it } }
        assertTrue("wide at the lobes, narrow at the tip", widthAt(rows.first() + 3) > widthAt(rows.last() - 1) * 2)
        assertTrue("the notch: the top middle is paper", !heart[rows.first()][20])
    }

    @Test fun positionMovesTheDotsWithinTheirCells() {
        val centred = mask(ToneDotShape.CIRCLE, .2f)
        val moved = mask(ToneDotShape.CIRCLE, .2f, offsetX = .25f, offsetY = -.25f)
        assertTrue(centred[20][20]); assertTrue(!moved[20][20])
        assertTrue("a quarter cell right and up", moved[10][30])
    }

    @Test fun noiseFollowsDensityAndIsTheSameInEveryTile() {
        val samples = (0 until 200).flatMap { y -> (0 until 200).map { x -> PixelTone.coverage(x + .5f, y + .5f, .3f, 10f, 1f, 0f, ToneDotShape.NOISE) } }
        assertEquals(.3f, samples.sum() / samples.size, .02f)
        val grain = 4f
        val a = PixelTone.coverage(400.5f, 80.5f, .5f, 10f, 1f, 0f, ToneDotShape.NOISE, noiseSize = grain)
        val b = PixelTone.coverage(403.5f, 83.5f, .5f, 10f, 1f, 0f, ToneDotShape.NOISE, noiseSize = grain)
        assertEquals("one grain covers four pixels", a, b)
        val dense = (0 until 400).count { PixelTone.coverage(it * 4f + .5f, 3.5f, .5f, 10f, 1f, 0f, ToneDotShape.NOISE, noiseSize = grain) > 0f }
        assertTrue(dense in 150..250)
    }
}

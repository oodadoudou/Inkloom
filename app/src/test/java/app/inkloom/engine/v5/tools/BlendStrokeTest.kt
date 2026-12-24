package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** Smear and blur against curves measured from strokes with a 50 px brush. */
class BlendStrokeTest {
    private val black = 0xff000000.toInt()

    private fun page(width: Int, height: Int, color: (Int, Int) -> Int) = PixelTileSurface(width, height).also { surface ->
        surface.beginWrite("seed").use { write ->
            val pixels = IntArray(width * height) { color(it % width, it / width) }
            write.replacePremultipliedPixels(PixelRect(0, 0, width, height), pixels)
            write.commit().close()
        }
    }

    private fun stroke(surface: PixelTileSurface, blurs: Boolean = false, keepAlpha: Boolean = false, draw: (BlendStroke) -> Unit) {
        val edits = RasterTileEditSession(surface, "test")
        val stroke = BlendStroke(edits, RasterSelectionMask(null, surface.logicalWidth, surface.logicalHeight),
            surface.logicalWidth, surface.logicalHeight, keepAlpha, blurs, null)
        draw(stroke)
        stroke.flush()
        edits.commit().close()
    }

    private fun PixelTileSurface.alpha(x: Int, y: Int) = (pixelAt(x, y) ushr 24) / 255f

    private fun assertCurve(name: String, expected: List<Pair<Int, Float>>, allowed: Float, value: (Int) -> Float) {
        val found = expected.map { (x, _) -> value(x) }
        val error = sqrt(expected.indices.sumOf { ((found[it] - expected[it].second) * (found[it] - expected[it].second)).toDouble() } / expected.size)
        assertTrue("$name is off by $error: $found, measured ${expected.map { it.second }}", error < allowed)
    }

    /** A 107 px black band, smeared to the right along y 40; coverage past its right edge at x 500. */
    private fun smeared(density: Float, hardness: Float, step: Int = 7): PixelTileSurface = page(1400, 80) { x, _ -> if (x in 393 until 500) black else 0 }.also { surface ->
        stroke(surface) { stroke ->
            var x = 300
            while (x < 1300) {
                val next = minOf(1300, x + step)
                stroke.extend(x.toFloat(), 40f, next.toFloat(), 40f, BlendTouch(25f, density, hardness), 0)
                x = next
            }
        }
    }

    @Test fun aSmearCarriesPaintAsFarAsMeasured() {
        val soft = smeared(.9f, 0f)
        assertCurve("soft 90", listOf(0 to 1f, 50 to 1f, 64 to .88f, 74 to .76f, 84 to .60f, 94 to .42f, 104 to .28f, 114 to .16f, 124 to .10f, 134 to .04f, 164 to 0f), .085f) { soft.alpha(500 + it, 40) }
        val light = smeared(.49f, 0f)
        assertCurve("soft 49", listOf(6 to 1f, 12 to .83f, 18 to .38f, 24 to .10f, 30 to .02f), .06f) { light.alpha(500 + it, 40) }
        val hard = smeared(.91f, 1f)
        assertCurve("hard 91", listOf(234 to .02f, 264 to .04f, 294 to .12f, 324 to .24f, 354 to .36f, 384 to .46f, 414 to .53f, 444 to .53f, 474 to .43f, 504 to .32f, 534 to .22f, 564 to .14f, 594 to .07f, 624 to .03f), .06f) { hard.alpha(500 + it, 40) }
    }

    @Test fun fullDensityCarriesPaintWithoutEnd() {
        val surface = page(1400, 80) { x, _ -> if (x < 150) black else 0 }
        stroke(surface) { it.extend(100f, 40f, 1300f, 40f, BlendTouch(25f, 1f, 1f), 0) }
        for (x in 100..1320 step 20) assertEquals("at $x", 1f, surface.alpha(x, 40), .01f)
        assertEquals(0f, surface.alpha(1330, 40), 0f)
    }

    @Test fun theSamePathInOneMoveOrManyLeavesTheSamePaint() {
        val slow = smeared(.9f, 0f, step = 1)
        val fast = smeared(.9f, 0f, step = 250)
        for (x in 480..700 step 4) assertEquals("at $x", slow.alpha(x, 40), fast.alpha(x, 40), .01f)
    }

    @Test fun aSlantedSmearIsAsLongAsALevelOne() {
        val level = smeared(.9f, 0f)
        val surface = page(700, 700) { x, y -> if ((x + y) / 2 in 150 until 226) black else 0 }
        stroke(surface) { it.extend(80f, 80f, 600f, 600f, BlendTouch(25f, .9f, 0f), 0) }
        // The band ends at x = y = 225.5; a step of one pixel each way is 1.41 long.
        for (travel in listOf(50, 80, 110)) {
            val at = 226 + (travel / 1.4142f).toInt()
            assertEquals("after $travel px", level.alpha(500 + travel, 40), surface.alpha(at, at), .08f)
        }
    }

    @Test fun coloringLaysDownTheBrushColorAsMeasured() {
        val red = 0xffff0000.toInt()
        fun colored(amount: Float) = page(700, 80) { _, _ -> 0 }.also { surface ->
            stroke(surface) { it.extend(74f, 40f, 600f, 40f, BlendTouch(25f, .91f, 0f, amount, red), 0) }
        }
        val light = colored(.11f)
        assertCurve("11 along", listOf(64 to .04f, 80 to .175f, 96 to .305f, 112 to .425f, 128 to .53f, 144 to .63f, 160 to .675f, 176 to .7f, 192 to .72f), .12f) { light.alpha(it, 40) }
        val half = colored(.5f)
        assertCurve("50 along", listOf(64 to .185f, 80 to .565f, 96 to .82f, 112 to .935f, 128 to .96f), .12f) { half.alpha(it, 40) }
        assertCurve("50 across", listOf(-24 to .005f, -16 to .245f, -8 to .82f, 0 to .975f, 8 to .825f, 16 to .26f, 24 to .025f), .12f) { half.alpha(500, 40 + it) }
        assertEquals("only the brush's colour", 0, half.pixelAt(300, 40) and 0xffff)
    }

    @Test fun aBlurPassSpreadsAnEdgeAsMeasured() {
        fun blurred(width: Float, hardness: Float, step: Int) = page(300, 400) { x, _ -> if (x < 150) black else 0 }.also { surface ->
            stroke(surface, blurs = true) { stroke ->
                for (y in 20 until 380 step step) stroke.extend(150f, y.toFloat(), 150f, minOf(380, y + step).toFloat(), BlendTouch(25f, 1f, hardness, blurWidth = width), 0)
            }
        }
        for (step in listOf(3, 90)) {
            val soft = blurred(.5f, 0f, step)
            assertCurve("width 50", listOf(-20 to .96f, -12 to .81f, -8 to .69f, -4 to .58f, 0 to .44f, 4 to .33f, 8 to .22f, 12 to .15f, 16 to .11f, 24 to .05f), .05f) { soft.alpha(150 + it, 200) }
            val narrow = blurred(.25f, 0f, step)
            assertCurve("width 25", listOf(-16 to .99f, -12 to .96f, -8 to .86f, -4 to .68f, 0 to .43f, 4 to .24f, 8 to .11f, 12 to .04f, 16 to .02f), .05f) { narrow.alpha(150 + it, 200) }
            val hard = blurred(.5f, 1f, step)
            assertCurve("hard edge", listOf(-20 to .91f, -16 to .84f, -12 to .77f, -8 to .67f, -4 to .58f, 0 to .45f, 4 to .33f, 8 to .25f, 12 to .2f, 16 to .15f, 20 to .11f), .05f) { hard.alpha(150 + it, 200) }
        }
    }

    @Test fun aBlurLeavesFlatPaintAndThePageEdgeAlone() {
        val color = 0xff3a7bd5.toInt()
        val surface = page(200, 120) { _, _ -> color }
        stroke(surface, blurs = true) { it.extend(5f, 5f, 195f, 5f, BlendTouch(40f, 1f, .5f, blurWidth = 1f), 0) }
        for (x in 0 until 200 step 7) assertEquals(color, surface.pixelAt(x, 0))
    }

    @Test fun lockedTransparencyKeepsEveryAlpha() {
        val surface = page(300, 80) { x, _ -> if (x < 100) 0xffff0000.toInt() else if (x < 200) 0xff0000ff.toInt() else 0 }
        for (blurs in listOf(false, true)) stroke(surface, blurs, keepAlpha = true) { it.extend(40f, 40f, 260f, 40f, BlendTouch(20f, .9f, .5f), 0) }
        for (x in 0 until 300) assertEquals(if (x < 200) 1f else 0f, surface.alpha(x, 40), 0f)
        assertTrue("red is carried into blue", (surface.pixelAt(110, 40) ushr 16 and 255) > 60)
    }

    @Test fun twoCopiesOnTheSamePixelsSeeEachOthersPaint() {
        val surface = page(300, 80) { x, _ -> if (x in 60 until 100 || x in 200 until 240) black else 0 }
        stroke(surface) { stroke ->
            for (x in 0 until 130) {
                stroke.extend(80f + x, 40f, 81f + x, 40f, BlendTouch(15f, 1f, 1f), 0)
                stroke.extend(220f - x, 40f, 219f - x, 40f, BlendTouch(15f, 1f, 1f), 1)
            }
        }
        assertEquals(1f, surface.alpha(208, 40), .02f)
        assertEquals(1f, surface.alpha(92, 40), .02f)
    }

    @Test fun aWideBrushKeepsUpWithTheHand() {
        val surface = page(1500, 1200) { x, y -> if ((x / 40 + y / 40) % 2 == 0) black else 0 }
        for (blurs in listOf(false, true)) {
            val started = System.nanoTime()
            stroke(surface, blurs) { stroke ->
                for (x in 300 until 1200 step 15) stroke.extend(x.toFloat(), 600f, x + 15f, 600f, BlendTouch(250f, .9f, .3f), 0)
            }
            println("blend radius 250, 900 px, blur $blurs: ${(System.nanoTime() - started) / 1_000_000} ms")
        }
    }
}

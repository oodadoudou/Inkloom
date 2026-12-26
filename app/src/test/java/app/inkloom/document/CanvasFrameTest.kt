package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** Changing the canvas size by dragging a frame on it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasFrameTest {
    private val page = CanvasFrame(0, 0, 1000, 800)
    private val right = CanvasFrameHandle(1, 0)
    private val corner = CanvasFrameHandle(1, 1)

    private fun drag(start: CanvasFrame, handle: CanvasFrameHandle, dx: Float, dy: Float, ratio: Boolean = false, center: Boolean = false, reach: Float = 0f) =
        CanvasFrameEdit.dragged(start, handle, dx, dy, ratio, center, 1000, 800, reach)

    @Test fun aSideMovesAloneAndTheOthersStay() {
        assertEquals(CanvasFrame(0, 0, 1200, 800), drag(page, right, 200f, 90f))
        assertEquals(CanvasFrame(-150, 0, 1000, 800), drag(page, CanvasFrameHandle(-1, 0), -150f, 0f))
        assertEquals(CanvasFrame(0, 100, 900, 800), drag(page, CanvasFrameHandle(1, -1), -100f, 100f))
    }

    @Test fun shiftKeepsTheProportions() {
        val grown = drag(page, corner, 250f, 200f, ratio = true)
        assertEquals(CanvasFrame(0, 0, 1250, 1000), grown)
        // A side takes the other way along, evenly about its middle.
        assertEquals(CanvasFrame(0, -100, 1250, 900), drag(page, right, 250f, 0f, ratio = true))
    }

    @Test fun altGrowsFromTheCentre() {
        assertEquals(CanvasFrame(-100, 0, 1100, 800), drag(page, right, 100f, 0f, center = true))
        assertEquals(CanvasFrame(-125, -100, 1125, 900), drag(page, corner, 125f, 100f, ratio = true, center = true))
    }

    @Test fun insideItTheFrameMovesAndSidesMeetTheOldEdges() {
        val small = CanvasFrame(100, 100, 500, 400)
        assertEquals(CanvasFrame(150, 60, 550, 360), drag(small, CanvasFrameHandle.INSIDE, 50f, -40f))
        assertEquals(CanvasFrame(0, 100, 400, 400), drag(small, CanvasFrameHandle.INSIDE, -94f, 0f, reach = 8f))
        assertEquals(1000, drag(small, right, 495f, 0f, reach = 8f).right)
        assertEquals(985, drag(small, right, 485f, 0f, reach = 8f).right)
    }

    @Test fun itStaysWithinTheSizesACanvasCanHave() {
        assertEquals(32, drag(page, right, -5000f, 0f).width)
        assertEquals(8192, drag(page, right, 50_000f, 0f).width)
        listOf(false, true).forEach { ratio ->
            val huge = drag(CanvasFrame(0, 0, 8000, 6000), corner, 50_000f, 50_000f, ratio)
            huge.request(300f).pixels()
            val tiny = drag(page, corner, -50_000f, -50_000f, ratio)
            tiny.request(300f).pixels()
        }
        assertEquals(1.25f, drag(page, corner, -50_000f, -50_000f, ratio = true).let { it.width / it.height.toFloat() }, .02f)
    }

    @Test fun aContactTakesTheNearestSideOrTheWholeFrame() {
        fun at(x: Float, y: Float) = CanvasFrameEdit.handleAt(page, x, y, 20f)
        assertEquals(corner, at(1010f, 790f))
        assertEquals(right, at(990f, 400f))
        assertEquals(CanvasFrameHandle(0, -1), at(500f, -15f))
        assertEquals(CanvasFrameHandle.INSIDE, at(500f, 400f))
        assertNull(at(1030f, 400f))
        // However small the frame is, its middle still moves it.
        assertEquals(CanvasFrameHandle.INSIDE, CanvasFrameEdit.handleAt(CanvasFrame(0, 0, 40, 40), 20f, 20f, 60f))
    }

    @Test fun typedSizesFollowTheSameSwitches() {
        assertEquals(CanvasFrame(0, 0, 2000, 800), CanvasFrameEdit.sized(page, 2000, null, keepRatio = false, fromCenter = false))
        assertEquals(CanvasFrame(0, 0, 2000, 1600), CanvasFrameEdit.sized(page, 2000, null, keepRatio = true, fromCenter = false))
        assertEquals(CanvasFrame(0, -100, 1000, 900), CanvasFrameEdit.sized(page, null, 1000, keepRatio = false, fromCenter = true))
        assertEquals(8192, CanvasFrameEdit.sized(page, 99_999, null, keepRatio = false, fromCenter = false).width)
    }

    @Test fun theDrawingStaysWhereItWasUnderTheFrame() {
        val assets = DocumentAssetService(RuntimeEnvironment.getApplication())
        val surface = PixelTileSurface(400, 300).apply {
            beginWrite("paint").run { for (y in 100 until 140) for (x in 200 until 260) setPixel(x, y, 0xFFCC2010.toInt()); commit().close() }
        }
        val drawn = InkPage(width = 400f, height = 300f, layers = listOf(InkLayer(id = "a", name = "a", rasterTileSurface = assets.saveRasterTileSurface(surface))))
        // 50 more on the left, 80 cut off the top, 30 more on the right.
        val frame = CanvasFrame(-50, 80, 430, 300)
        assets.prepareCanvasSize(drawn, frame.request(drawn.dpi)).use { prepared ->
            val after = prepared.edit.after
            assertEquals(480f, after.width); assertEquals(220f, after.height)
            val pixels = assets.loadRasterTileSurface(after.layers.single().rasterTileSurface!!).snapshot()
            assertEquals(480, pixels.logicalWidth)
            val box = app.inkloom.engine.v5.tools.selectionContentBounds(pixels)!!
            assertEquals(listOf(250, 20, 310, 60), listOf(box.left, box.top, box.right, box.bottom))
            assertEquals(0xFFCC2010.toInt(), pixels.pixelAt(280, 40))
        }
    }

    @Test fun aPagePointAndItsPlaceOnTheScreenAgree() {
        listOf(ViewportState(.7f, 40f, -25f), ViewportState(1.8f, -300f, 90f, 33f, mirrored = true)).forEach { viewport ->
            val place = app.inkloom.ui.PagePlacement(androidx.compose.ui.geometry.Size(500f, 400f), androidx.compose.ui.geometry.Size(1440f, 900f), 1000f, 800f, viewport)
            val back = place.toPage(place.toScreen(1200f, -60f))
            assertEquals(1200f, back.x, .05f); assertEquals(-60f, back.y, .05f)
        }
        val plain = app.inkloom.ui.PagePlacement(androidx.compose.ui.geometry.Size(500f, 400f), androidx.compose.ui.geometry.Size(1440f, 900f), 1000f, 800f, ViewportState(1f, 0f, 0f))
        assertEquals(470f, plain.toScreen(0f, 0f).x, .01f); assertEquals(250f, plain.toScreen(0f, 0f).y, .01f)
        assertEquals(2f, plain.pagePerScreen, .001f)
        assert(abs(plain.toScreen(1000f, 800f).x - 970f) < .01f)
    }
}

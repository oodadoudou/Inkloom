package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.PixelInterpolation
import app.inkloom.engine.v5.tools.PixelSurfaceResampling
import app.inkloom.settings.CanvasAutoScroll
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FingerSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasPreferencesPassTest {
    private val black = 0xff000000.toInt()
    private val white = 0xffffffff.toInt()

    /** A 2 × 2 checker of black and white pixels. */
    private fun checker() = PixelTileSurface(2, 2, 64).also { surface ->
        surface.beginWrite("checker").use { write ->
            write.setPixel(0, 0, black); write.setPixel(1, 0, white); write.setPixel(0, 1, white); write.setPixel(1, 1, black)
            write.commit().close()
        }
    }.snapshot()

    private fun pixels(surface: PixelTileSurface, size: Int) = (0 until size).flatMap { y -> (0 until size).map { x -> surface.pixelAt(x, y) } }

    @Test fun hardEdgesEnlargeEachPixelIntoASquareWithNoNewColours() {
        val enlarged = PixelSurfaceResampling.resample(checker(), 8, 8, 4f, 4f, interpolation = PixelInterpolation.HARD)
        assertEquals(setOf(black, white), pixels(enlarged, 8).toSet())
        assertEquals(black, enlarged.pixelAt(3, 3)); assertEquals(white, enlarged.pixelAt(4, 3))
        // Smooth edges blends where the two meet.
        val smooth = PixelSurfaceResampling.resample(checker(), 8, 8, 4f, 4f)
        assertTrue(pixels(smooth, 8).toSet().size > 2)
    }

    @Test fun highAccuracyAveragesTheColoursItShrinks() {
        val shrunk = PixelSurfaceResampling.resample(checker(), 1, 1, .5f, .5f, interpolation = PixelInterpolation.HIGH_ACCURACY)
        val grey = shrunk.pixelAt(0, 0)
        assertEquals(255, grey ushr 24 and 255)
        assertEquals(128f, (grey ushr 16 and 255).toFloat(), 1f)
    }

    @Test fun clearEdgesStayValidPremultipliedColour() {
        val enlarged = PixelSurfaceResampling.resample(checker(), 8, 8, 4f, 4f, interpolation = PixelInterpolation.CLEAR)
        pixels(enlarged, 8).forEach { p ->
            val a = p ushr 24 and 255
            assertTrue((0..2).all { shift -> (p ushr (shift * 8) and 255) <= a })
        }
        assertTrue(pixels(enlarged, 8).toSet().size > 2)
    }

    @Test fun duplicatesAreNamedAsChosen() {
        val names = listOf("Art", "Art Copy")
        assertEquals("Art Copy 2", LayerTreeEdit.copyName("Art", names, LayerCopyName.COPY))
        assertEquals("Ink Copy", LayerTreeEdit.copyName("Ink", names, LayerCopyName.COPY))
        assertEquals("Art 2", LayerTreeEdit.copyName("Art", names, LayerCopyName.NUMBER))
        assertEquals("Art", LayerTreeEdit.copyName("Art", names, LayerCopyName.NONE))
    }

    @Test fun newFoldersBlendThroughWhenAsked() {
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A"), InkLayer(id = "b", name = "B")))
        val made = LayerInsertionEdit.create(page, "a", folder = true, id = "f", throughFolder = true)!!.apply(page)!!
        assertTrue(made.layers.first { it.id == "f" }.passThrough)
        assertFalse(LayerInsertionEdit.create(page, "a", folder = false, id = "l", throughFolder = true)!!.layer.passThrough)
        val grouped = LayerTreeEdit.create(page, LayerTreeAction.GROUP_SELECTED, "a", setOf("a", "b"), nextId = { "g" }, throughFolders = true).apply(page, false)!!
        assertTrue(grouped.layers.first { it.id == "g" }.passThrough)
    }

    @Test fun savedPreferencesWithoutTheNewSettingsKeepEveryGestureOn() {
        val old = CanvasPreferences.decode("""{"angleStep":15.0}""")
        assertTrue(old.twoFingerSwipe && old.twoFingerPinch)
        assertFalse(old.paletteIgnoresFingers)
        assertEquals(LayerCopyName.COPY, old.copyName)
        val changed = old.copy(twoFingerPinch = false, fingerSwipe = FingerSwipe.HAND, autoScroll = CanvasAutoScroll.DRAG,
            checkerColor1 = 0xFF336699L, copyName = LayerCopyName.NUMBER, throughNewFolders = true)
        assertEquals(changed, CanvasPreferences.decode(changed.encode()))
    }

    @Test fun aDragAtTheCanvasEdgeScrollsTowardItAndNotInTheMiddle() {
        assertEquals(0f to 0f, app.inkloom.ui.CanvasEdgeScroll.step(500f, 400f, 1000f, 800f, 40f, 20f))
        val (dx, dy) = app.inkloom.ui.CanvasEdgeScroll.step(995f, 2f, 1000f, 800f, 40f, 20f)
        assertTrue("the canvas moves left to show what lies right", dx < 0f)
        assertTrue("and down to show what lies above", dy > 0f)
        assertEquals(20f, app.inkloom.ui.CanvasEdgeScroll.step(-50f, 400f, 1000f, 800f, 40f, 20f).first)
    }
}

package app.inkloom

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Keyframed layers, the 2D camera and the whole-page clock through the real page renderer. */
class AnimationKeyframeRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = DocumentAssetService(instrumentation.targetContext)

    /** A pixel-art cel of [size] × [size] with one pixel of [color] at ([x], [y]). */
    private fun dot(size: Int, x: Int, y: Int, color: Int): RasterTileSurfaceRef {
        val surface = PixelTileSurface(size, size)
        surface.beginWrite("dot").run { setPixel(x, y, color); commit().close() }
        return assets.saveRasterTileSurface(surface)
    }

    private fun pixelPage(vararg layers: InkLayer) = InkPage(width = 16f, height = 16f, dpi = 72f, pixelArt = true, layers = layers.toList())

    @Test fun aKeyframedLayerMovesInFramesButNotOnTheCanvas() {
        val red = dot(16, 2, 3, Color.RED)
        try {
            val page = LayerMotionEdits.setPose(LayerMotionEdits.setPose(pixelPage(InkLayer(id = "a", name = "A", rasterTileSurface = red)),
                "a", 0, LayerPose.IDENTITY), "a", 4, LayerPose(x = 8f, y = 4f))
            val rest = AnimationFrameRenderer.bitmap(assets, page, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 0), 16)
            val moved = AnimationFrameRenderer.bitmap(assets, page, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 4), 16)
            val half = AnimationFrameRenderer.bitmap(assets, page, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 2), 16)
            try {
                assertEquals(Color.RED, rest.getPixel(2, 3))
                assertEquals("hard pixels on pixel art", Color.RED, moved.getPixel(10, 7)); assertNotEquals(Color.RED, moved.getPixel(2, 3))
                assertEquals(Color.RED, half.getPixel(6, 5))
            } finally { rest.recycle(); moved.recycle(); half.recycle() }
        } finally { assets.releaseRasterTileReservation(red) }
    }

    @Test fun theCameraZoomsTheExportedFrame() {
        val red = dot(16, 8, 8, Color.RED)
        try {
            val page = CameraFraming.setPose(pixelPage(InkLayer(id = "a", name = "A", rasterTileSurface = red)), 0, CameraPose(zoom = 2f))
            val framed = AnimationFrameRenderer.bitmap(assets, page, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 0), 16)
            try {
                // Pixel (8, 8) doubles about the centre: it fills (8..9, 8..9).
                assertEquals(Color.RED, framed.getPixel(8, 8)); assertEquals(Color.RED, framed.getPixel(9, 9))
                assertNotEquals(Color.RED, framed.getPixel(7, 7))
            } finally { framed.recycle() }
        } finally { assets.releaseRasterTileReservation(red) }
    }

    @Test fun theWholePagePlaysEveryFolderTogether() {
        val red = dot(8, 1, 1, Color.RED); val blue = dot(8, 6, 6, Color.BLUE); val green = dot(8, 6, 1, Color.GREEN)
        try {
            fun folder(id: String, vararg cels: String) = InkLayer(id = id, name = id, role = LayerRole.FOLDER,
                animation = AnimationFolder(frameRate = 4, cels = cels.map { AnimationCel(it) }, current = cels.first()))
            val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true, layers = listOf(
                folder("walk", "r", "b"), InkLayer(id = "r", name = "R", parentId = "walk", rasterTileSurface = red),
                InkLayer(id = "b", name = "B", parentId = "walk", rasterTileSurface = blue, visible = false),
                folder("fx", "g"), InkLayer(id = "g", name = "G", parentId = "fx", rasterTileSurface = green)))
            val out = ByteArrayOutputStream()
            AnimationExport.writeApng(assets, page, AnimationClock.WHOLE_PAGE, AnimationExportOptions(8), out)
            val bytes = out.toByteArray()
            val first = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            try {
                assertEquals(Color.RED, first.getPixel(1, 1)); assertEquals(Color.GREEN, first.getPixel(6, 1))
            } finally { first.recycle() }
            assertEquals(2, AnimationClock.runs(AnimationClock.states(page, AnimationClock.WHOLE_PAGE)).size)
            val second = AnimationExport.render(assets, page, 8, AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 1))
            assertEquals(Color.BLUE, second.pixels[6 * second.width + 6]); assertEquals(Color.GREEN, second.pixels[1 * second.width + 6])
        } finally { listOf(red, blue, green).forEach(assets::releaseRasterTileReservation) }
    }
}

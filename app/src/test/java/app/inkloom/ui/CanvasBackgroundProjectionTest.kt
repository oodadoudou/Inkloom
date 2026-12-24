package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.engine.v5.composite.PixelGroupProjectionCache
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.model.EditorTool
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.ref.WeakReference

/**
 * The canvas puts a many-layer page together away from the screen: contacts wait for it, moving
 * to another file or closing halfway stops it cleanly, and the finished page is the same as one
 * put together at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasBackgroundProjectionTest {
    private val size = 400
    private val ids = listOf("a", "b", "c", "d")

    private fun layer(seed: Int) = PixelTileSurface(size, size).apply {
        beginWrite("fixture").run {
            for (y in 0 until size step 2) for (x in 0 until size) {
                setPixel(x, y, (0xff shl 24) or ((x * seed and 0xff) shl 16) or ((y + seed and 0xff) shl 8) or (x + y and 0xff))
            }
            commit().close()
        }
    }

    private fun page(seed: Int) = ids.mapIndexed { index, id -> id to layer(seed + index) }.toMap()

    private fun canvas(layers: Map<String, PixelTileSurface>) = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, size, size)
        activeLayerId = "a"
        layerOrder = ids
        // Below full opacity the canvas puts the layers together itself instead of drawing each.
        layerOpacities = ids.associateWith { .8f }
        setRasterLayerSurfaces(layers)
        tool = EditorTool.PEN
    }

    private fun InkCanvasView.drawOnce() {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try { draw(Canvas(bitmap)) } finally { bitmap.recycle() }
    }

    private fun InkCanvasView.finishBuilding() {
        awaitProjectionBuilderIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pixels(snapshot: PixelTileSurfaceSnapshot) = IntArray(size * size) { snapshot.pixelAt(it % size, it / size) }

    private fun atOnce(layers: Map<String, PixelTileSurface>) = pixels(PixelGroupProjectionCache(size, size).update(ids.map { id ->
        PixelProjectionNode.Paint(PixelLayerProjectionInput(id, layers.getValue(id).snapshot(), opacity = .8f))
    }).snapshot)

    private fun InkCanvasView.stylus(action: Int, x: Float, y: Float, time: Long) {
        val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
        MotionEvent.obtain(10L, time, action, 1, arrayOf(pointer), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            .also { try { onTouchEvent(it) } finally { it.recycle() } }
    }

    /** Premultiplied pixels of every alpha, so the layers really blend. */
    private fun translucentLayer(seed: Int) = PixelTileSurface(size, size).apply {
        beginWrite("translucent fixture").run {
            for (y in 0 until size) for (x in 0 until size) {
                val alpha = (x * 3 + y * 5 + seed * 41) and 0xff
                fun channel(value: Int) = value % (alpha + 1)
                setPixel(x, y, (alpha shl 24) or (channel(x * seed + 7) shl 16) or (channel(y + seed * 3) shl 8) or channel(x + y))
            }
            commit().close()
        }
    }

    /** Four Normal layers at full opacity, with no folder: the canvas may draw them one by one. */
    private fun normalCanvas(seed: Int, room: Long) = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, size, size)
        activeLayerId = "a"
        layerOrder = ids
        layerRoomForTest = room
        setRasterLayerSurfaces(ids.mapIndexed { index, id -> id to translucentLayer(seed + index) }.toMap())
        tool = EditorTool.PEN
    }

    private fun InkCanvasView.picture(): IntArray {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(bitmap))
            return IntArray(size * size).also { bitmap.getPixels(it, 0, size, 0, 0, size, size) }
        } finally { bitmap.recycle() }
    }

    @Test fun normalLayersTooBigToDrawOneByOneArePutTogetherAwayFromTheScreenAndLookTheSame() {
        val oneByOne = normalCanvas(seed = 9, room = Long.MAX_VALUE)
        val before = oneByOne.picture()
        assertFalse(oneByOne.layersPutTogetherForTest)
        assertFalse(oneByOne.rasterCompositeLoading)

        val together = normalCanvas(seed = 9, room = 1L)
        together.drawOnce()
        assertTrue("layers that do not fit are put together away from the screen", together.rasterCompositeLoading)
        together.finishBuilding()
        assertTrue(together.layersPutTogetherForTest)

        // Drawn one by one, each layer is rounded to 8 bits as it lands; put together, the page is
        // blended in one pass, as pages with folders always were. With four translucent layers the
        // two agree to within three levels (of 255) of each premultiplied channel.
        val after = together.picture()
        var largest = 0
        var differing = 0
        for (index in before.indices) {
            val difference = (0..3).maxOf { channel -> kotlin.math.abs(premultiplied(before[index], channel) - premultiplied(after[index], channel)) }
            if (difference > 0) differing++
            largest = maxOf(largest, difference)
        }
        println("normal layers put together: largest difference $largest, $differing of ${before.size} pixels differ")
        assertTrue("largest difference $largest", largest <= 3)
    }

    /** [channel] 0 alpha, 1 red, 2 green, 3 blue, premultiplied by alpha as it is shown. */
    private fun premultiplied(argb: Int, channel: Int): Int {
        val alpha = argb ushr 24
        if (channel == 0) return alpha
        val value = argb ushr (24 - channel * 8) and 0xff
        return (value * alpha + 127) / 255
    }

    /** A layer with something on every tile of a page far larger than the screen. */
    private fun coveredLayer(side: Int) = PixelTileSurface(side, side).apply {
        beginWrite("covered fixture").run {
            for (y in 0 until side step tileSize) for (x in 0 until side step tileSize) setPixel(x, y, -0x1000000)
            commit().close()
        }
    }

    @Test fun aSecondLayerOnACanvasLargerThanTheScreenIsStillDrawnDirectly() {
        val side = 2048
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, size, size)
            activeLayerId = "a"
            layerOrder = ids
            tool = EditorTool.PEN
        }
        val painted = coveredLayer(side)
        val pageBytes = painted.tileCount.toLong() * painted.tileSize * painted.tileSize * 4L
        val metrics = view.resources.displayMetrics
        val screenBytes = metrics.widthPixels.toLong() * metrics.heightPixels * 4L
        assertTrue("the page is far larger than the screen", pageBytes > screenBytes * 8L)

        // Room for two layers' worth of screen, but not for the page itself.
        view.layerRoomForTest = screenBytes * 8L
        view.setRasterLayerSurfaces(mapOf("a" to painted, "b" to PixelTileSurface(side, side)))
        view.drawOnce()
        assertFalse("an empty layer does not slow the canvas down", view.layersPutTogetherForTest)
        view.setRasterLayerSurfaces(mapOf("a" to painted, "b" to coveredLayer(side)))
        view.drawOnce()
        assertFalse("nor does a second full one", view.layersPutTogetherForTest)
        assertFalse(view.rasterCompositeLoading)
        assertNull(view.projectionCacheForTest())

        view.setRasterLayerSurfaces(mapOf("a" to painted, "b" to coveredLayer(side), "c" to coveredLayer(side)))
        view.drawOnce()
        assertTrue("more than there is room for is put together", view.layersPutTogetherForTest)
        view.finishBuilding()
    }

    @Test fun closingHalfwayThroughNormalLayersStopsTheWorkWithoutHoldingOnToIt() {
        val view = normalCanvas(seed = 21, room = 1L)
        view.drawOnce()
        assertTrue(view.rasterCompositeLoading)
        val abandoned = WeakReference(requireNotNull(view.projectionCacheForTest()))

        view.setRasterLayerSurfaces(emptyMap())
        view.finishBuilding()

        assertFalse(view.rasterCompositeLoading)
        assertNull(view.projectionCacheForTest())
        repeat(20) { if (abandoned.get() != null) { System.gc(); Thread.sleep(20) } }
        assertNull("nothing holds the closed file's projection", abandoned.get())
    }

    @Test fun thePageIsPutTogetherAwayFromTheScreenAndMatchesOnePutTogetherAtOnce() {
        val layers = page(3)
        val view = canvas(layers)

        view.drawOnce()
        assertTrue("the first frame starts the work instead of doing it", view.rasterCompositeLoading)
        view.finishBuilding()
        assertFalse(view.rasterCompositeLoading)
        view.drawOnce()

        assertArrayEquals(atOnce(layers), pixels(requireNotNull(view.projectionCacheForTest()).snapshot))
    }

    @Test fun aPenContactWhileThePageIsPutTogetherPaintsNothing() {
        val layers = page(5)
        val view = canvas(layers)
        view.drawOnce()
        assertTrue(view.rasterCompositeLoading)
        val before = layers.getValue("a").snapshot().tileInfo

        view.stylus(MotionEvent.ACTION_DOWN, 100f, 100f, 10L)
        for (step in 1..6) view.stylus(MotionEvent.ACTION_MOVE, 100f + step * 30f, 100f, 10L + step * 8L)
        view.stylus(MotionEvent.ACTION_UP, 280f, 100f, 70L)
        view.awaitV5StrokeWorkerIdleForTest()
        view.finishBuilding()

        assertEquals(before, layers.getValue("a").snapshot().tileInfo)
    }

    @Test fun movingToAnotherFileHalfwayStopsTheWorkAndShowsTheNewFile() {
        val first = page(7)
        val view = canvas(first)
        view.drawOnce()
        val abandoned = WeakReference(requireNotNull(view.projectionCacheForTest()))

        val second = page(40)
        view.setRasterLayerSurfaces(second)
        view.drawOnce()
        view.finishBuilding()
        view.drawOnce()

        assertArrayEquals(atOnce(second), pixels(requireNotNull(view.projectionCacheForTest()).snapshot))
        repeat(20) { if (abandoned.get() != null) { System.gc(); Thread.sleep(20) } }
        assertNull("the first file's projection is let go", abandoned.get())
    }

    @Test fun closingHalfwayStopsTheWorkWithoutHoldingOnToIt() {
        val view = canvas(page(11))
        view.drawOnce()
        val abandoned = WeakReference(requireNotNull(view.projectionCacheForTest()))

        view.setRasterLayerSurfaces(emptyMap())
        view.finishBuilding()

        assertFalse(view.rasterCompositeLoading)
        assertNull(view.projectionCacheForTest())
        repeat(20) { if (abandoned.get() != null) { System.gc(); Thread.sleep(20) } }
        assertNull("nothing holds the closed file's projection", abandoned.get())
    }
}

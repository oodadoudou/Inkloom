package app.inkloom

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The light table on the real canvas, and PNG sequence export through the real page renderer. */
class AnimationWorkflowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = DocumentAssetService(instrumentation.targetContext)

    private fun shape(layerId: String, x: Float) = PageElement.Shape(x = x, y = .25f, width = 24f, height = 32f,
        layerId = layerId, kind = ShapeKind.RECTANGLE, colorArgb = 0xff000000, fillArgb = 0xff000000, strokeWidth = 0f)

    @Test fun aPinnedCelShowsFaintlyInItsOwnColoursUnderTheCelBeingDrawn() {
        val folder = InkLayer(id = "walk", name = "Walk", role = LayerRole.FOLDER)
        val first = InkLayer(id = "c1", name = "Cel 1", parentId = folder.id, visible = false)
        val second = InkLayer(id = "c2", name = "Cel 2", parentId = folder.id)
        val page = InkPage(width = 64f, height = 64f, layers = listOf(folder.copy(animation = AnimationFolder(
            cels = listOf(AnimationCel(first.id), AnimationCel(second.id)), current = second.id,
            lightTable = LightTable(listOf(first.id), opacity = .3f))), first, second),
            elements = listOf(shape(first.id, .0625f), shape(second.id, .5625f)))
        val faint = AnimationOnionSkin.withLightTable(page.layers)
        assertEquals(setOf(first.id), faint.keys)
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val shown = page.copy(layers = page.layers.map { if (it.id in faint) it.copy(visible = true) else it })
        val elements = page.layers.filter { it.role != LayerRole.FOLDER && (it.visible || it.id in faint) }.associate {
            it.id to app.inkloom.ui.LayerElementBitmaps(assets.renderElementLayerBitmap(shown, it.id, 64), null) }
        try {
            instrumentation.runOnMainSync {
                InkCanvasView(instrumentation.targetContext).apply {
                    layout(0, 0, 64, 64); pagePaperColor = Color.WHITE
                    setDocumentLayers(page.layers)
                    layerOrder = page.layers.filter { it.role != LayerRole.FOLDER && LayerHierarchy.effectiveVisible(page.layers, it) }.map { it.id }
                    onionSkin = faint
                    displayLayerOrder = page.layers.filter { it.role != LayerRole.FOLDER && (it.id in faint || LayerHierarchy.effectiveVisible(page.layers, it)) }.map { it.id }
                    layerOpacities = page.layers.associate { it.id to it.opacity }
                    setLayerElementBitmaps(elements)
                }.draw(Canvas(bitmap))
            }
            assertEquals(Color.BLACK, bitmap.getPixel(48, 32))
            // Black at 30 % over white: a neutral light grey, not tinted.
            val pinned = bitmap.getPixel(16, 32)
            assertTrue("light table pixel ${Integer.toHexString(pinned)}", Color.red(pinned) in 150..210 &&
                kotlin.math.abs(Color.red(pinned) - Color.blue(pinned)) < 8 && kotlin.math.abs(Color.red(pinned) - Color.green(pinned)) < 8)
        } finally { elements.values.forEach { it.base?.recycle() }; bitmap.recycle() }
    }

    private fun cel(color: Int): RasterTileSurfaceRef {
        val surface = PixelTileSurface(8, 8)
        surface.beginWrite("cel").run {
            for (y in 0 until 8) for (x in 0 until 8) if (x == y) setPixel(x, y, color)
            commit().close()
        }
        return assets.saveRasterTileSurface(surface)
    }

    @Test fun aPngSequenceHasOneNumberedFilePerFrameAtWholePixelScales() {
        val red = cel(Color.RED); val blue = cel(Color.BLUE)
        val folder = InkLayer(id = "walk", name = "Walk", role = LayerRole.FOLDER)
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true, layers = listOf(
            folder.copy(animation = AnimationFolder(frameRate = 4, cels = listOf(AnimationCel("a", 1), AnimationCel("b", 2)))),
            InkLayer(id = "a", name = "A", parentId = "walk", rasterTileSurface = red),
            InkLayer(id = "b", name = "B", parentId = "walk", rasterTileSurface = blue, visible = false)))
        try {
            // 30 px asks for the nearest whole scale: 3× of 8 px.
            val zip = java.io.ByteArrayOutputStream().also { AnimationSequenceExport.write(assets, page, "walk", 30, it) }.toByteArray()
            val entries = linkedMapOf<String, ByteArray>()
            java.util.zip.ZipInputStream(zip.inputStream()).use { input -> generateSequence { input.nextEntry }.forEach { entries[it.name] = input.readBytes() } }
            assertEquals(listOf("frame_0001.png", "frame_0002.png", "frame_0003.png"), entries.keys.toList())
            val colors = entries.values.map { bytes ->
                val frame = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                try {
                    assertEquals(24, frame.width); assertEquals(24, frame.height)
                    // Hard 3 × 3 blocks on the diagonal.
                    assertEquals(frame.getPixel(3, 3), frame.getPixel(5, 5))
                    frame.getPixel(4, 4)
                } finally { frame.recycle() }
            }
            assertEquals(listOf(Color.RED, Color.BLUE, Color.BLUE), colors)
        } finally {
            assets.releaseRasterTileReservation(red); assets.releaseRasterTileReservation(blue)
        }
    }
}

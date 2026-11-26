package app.inkloom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.SpacingSettings
import app.inkloom.brushpresetv5.StampSettings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.brushpresetv5.TipTextureSettings
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import app.inkloom.document.VectorStrokeBrush
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.VectorBrushPainter
import app.inkloom.engine.v5.tools.VectorLayerRenderer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Vector lines that keep an imported-tip brush render through the brush engine on the device. */
class VectorBrushDeviceRenderTest {
    private val frame = VectorFrame(320, 320, 3.2f)
    private lateinit var tip: File

    @Before fun writeTip() {
        tip = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "vector-brush-tip.png")
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        // A hollow square tip: unlike the round pen, its dabs leave a lattice.
        Canvas(bitmap).drawRect(6f, 6f, 58f, 58f, Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 8f })
        tip.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @After fun removeTip() { tip.delete() }

    private fun preset() = BrushPresetV5(
        identity = PresetIdentity("vector-square", "Square", family = BrushFamily.DECORATION, renderBrushId = "vector-square"),
        renderSeed = 31,
        tip = TipSettings(size = 12f, hardness = 1f),
        deposition = DepositionSettings(opacity = 1f, flow = 1f),
        spacing = SpacingSettings(value = .9f),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
        tipTexture = TipTextureSettings(procedural = false, assetPath = tip.absolutePath, assetPaths = listOf(tip.absolutePath)),
        stamp = StampSettings(randomRotationDegrees = 45f),
    )

    private fun line(y: Float, brush: VectorStrokeBrush?) = VectorStroke(points = (0..6).flatMap { i -> listOf(.1f + i * .13f, y, 1f) },
        colorArgb = 0xFF2040A0.toInt(), diameter = 10f, opacity = 1f, brush = brush)

    private fun pixels(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, frame.width, frame.height))

    @Test fun anImportedTipBrushRendersDeterministicallyAndRerendersIncrementally() {
        val brushes = VectorBrushPainter()
        val brushed = line(.4f, VectorStrokeBrush.of(preset(), seed = 12L))
        val content = VectorLayerContent(listOf(brushed, line(.6f, VectorStrokeBrush.of(preset(), seed = 13L))))
        val full = pixels(VectorLayerRenderer.render(content, frame, brushes))
        assertTrue("the brush draws", full.any { it ushr 24 > 0 })
        assertTrue("the same lines paint the same pixels", full.contentEquals(pixels(VectorLayerRenderer.render(content, frame, VectorBrushPainter()))))
        val roundPen = pixels(VectorLayerRenderer.render(VectorLayerContent(content.strokes.map { it.copy(brush = null) }), frame, brushes))
        assertTrue("the square tip is not the round pen", !full.contentEquals(roundPen))

        val target = VectorLayerRenderer.render(content, frame, brushes)
        val after = content.copy(strokes = listOf(brushed.copy(diameter = 5f), content.strokes[1]))
        val region = requireNotNull(VectorLayerRenderer.paintBounds(brushed, frame, brushes))
        assertNotNull(VectorLayerRenderer.rerender(target, after, frame, region, brushes))
        assertTrue("re-rendering the edited line matches a full render",
            pixels(target).contentEquals(pixels(VectorLayerRenderer.render(after, frame, brushes))))
    }

    @Test fun aLineWhoseTipFileIsGoneDrawsWithTheRoundPen() {
        val brushed = line(.5f, VectorStrokeBrush.of(preset(), seed = 4L))
        tip.delete()
        val brushes = VectorBrushPainter()
        assertEquals(null, brushes.paint(PixelTileSurface(frame.width, frame.height), brushed, frame))
        assertTrue(pixels(VectorLayerRenderer.render(VectorLayerContent(listOf(brushed)), frame, brushes))
            .contentEquals(pixels(VectorLayerRenderer.render(VectorLayerContent(listOf(brushed.copy(brush = null))), frame, brushes))))
    }
}

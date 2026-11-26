package app.inkloom

import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.*
import app.inkloom.engine.v5.input.InputTool
import app.inkloom.engine.v5.runtime.RawDocumentSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.settings.AppSettings
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushPresetV5Configuration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spray, colour jitter and ribbon authored in the brush editor change real production paint. */
class BrushSprayJitterEditorTest {
    private val red = 0xFFD03020.toInt()
    private val blue = 0xFF2040E0.toInt()

    @Test fun sprayEditsScatterTheStroke() {
        val source = stampPreset()
        val spray = option("sprayEnabled").apply(source, 1f)
        val dense = option("spraySpread").apply(option("sprayDensity").apply(spray, 100f), 3f)
        val plain = render(source)
        assertFalse("spray must change paint", plain.contentEquals(render(dense)))
        fun rowsHit(pixels: IntArray) = (0 until SIZE).count { y -> (0 until SIZE).any { x -> pixels[y * SIZE + x] ushr 24 > 0 } }
        assertTrue("a wide spray reaches farther from the path", rowsHit(render(dense)) > rowsHit(plain))
    }

    @Test fun colorJitterAndSubColorMixVaryTheDabColours() {
        val source = option("colorJitterEnabled").apply(stampPreset(), 1f)
        val plainColours = opaqueColours(render(source))
        val mixed = opaqueColours(render(option("colorJitterSubColor").apply(source, 1f)))
        assertTrue("one colour without jitter: ${plainColours.map { Integer.toHexString(it) }}", plainColours.size <= 2)
        assertTrue("sub colour mixing gives several colours: ${mixed.size}", mixed.size > 3)
        assertTrue("some dabs lean toward the blue sub colour", mixed.any { (it and 0xff) > 0x80 })
        val perStroke = opaqueColours(render(option("colorJitterStrokeHue").apply(source, 90f)))
        assertTrue("a per-stroke hue keeps one colour across the stroke: ${perStroke.size}", perStroke.size <= 2)
    }

    @Test fun ribbonChangesHowTipsAreLaid() {
        val source = stampPreset().copy(spacing = SpacingSettings(value = 1.5f))
        assertFalse(render(source).contentEquals(render(option("stampRibbonEnabled").apply(source, 1f))))
    }

    private fun option(id: String) = BrushOptionDescriptors.option(id)

    /** Opaque colours, with colours within a few levels of each other (overlap rounding) counted once. */
    private fun opaqueColours(pixels: IntArray): List<Int> {
        fun close(a: Int, b: Int) = listOf(16, 8, 0).all { kotlin.math.abs((a ushr it and 255) - (b ushr it and 255)) <= 4 }
        return pixels.filter { it ushr 24 == 0xff }.map { it and 0xffffff }.distinct()
            .fold(emptyList()) { kept, colour -> if (kept.any { close(it, colour) }) kept else kept + colour }
    }

    private fun stampPreset() = BrushPresetV5(
        identity = PresetIdentity("spray-jitter", "Spray jitter", family = BrushFamily.PENCIL, renderBrushId = "spray-jitter"),
        renderSeed = 31, tip = TipSettings(60f), deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(widthEnabled = false), TiltMappings()),
        tipTexture = TipTextureSettings(), stamp = StampSettings(), spacing = SpacingSettings(value = .3f))

    private fun render(preset: BrushPresetV5): IntArray {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var view: InkCanvasView
        instrumentation.runOnMainSync {
            view = InkCanvasView(instrumentation.targetContext).apply {
                layout(0, 0, SIZE, SIZE); activeLayerId = "test"
                setRasterLayerSurfaces(mapOf("test" to PixelTileSurface(SIZE, SIZE)))
                applyBrushPresetV5Configuration(preset, AppSettings(), brushColor = red)
                secondaryInkColor = blue
                prepareBrushAssetsNow()
            }
        }
        val samples = (0..12).map { index -> RawDocumentSample(24f + index * 12f, 96f,
            (index + 1) * 8_000_000L, (index + 1) * 8_000_000L, .7f, 0f, 0f, InputTool.STYLUS) }
        val bitmap = view.renderIsolatedBrushPreview(samples)
        return IntArray(SIZE * SIZE).also { bitmap.getPixels(it, 0, SIZE, 0, 0, SIZE, SIZE); bitmap.recycle() }
    }

    private companion object {
        const val SIZE = 192
    }
}

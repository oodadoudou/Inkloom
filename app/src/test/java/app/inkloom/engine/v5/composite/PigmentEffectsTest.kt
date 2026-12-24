package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerPaperTexture
import app.inkloom.engine.v5.material.PaperRelief
import app.inkloom.engine.v5.surface.PackedRgbaF16
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/** The two pigment options: a vivid watercolour edge and granulation in the paper's pits. */
class PigmentEffectsTest {
    private val size = 64
    private val wash = 0xFF6FA8DC.toInt()
    private fun channels(argb: Int) = listOf(argb ushr 16 and 255, argb ushr 8 and 255, argb and 255)
    /** Colourfulness as HSV saturation. */
    private fun saturation(argb: Int) = channels(argb).let { (it.max() - it.min()) / it.max().toFloat() }
    private val field = IntArray(size * size) { if (it % size in 12..51 && it / size in 12..51) wash else 0 }

    @Test fun aVividEdgeDeepensTheColourWhereThePlainOneOnlyDarkens() {
        val plain = LayerEffectPixels.watercolor(field, size, size, 6f, 1f, .6f)
        val vivid = LayerEffectPixels.watercolor(field, size, size, 6f, 1f, .6f, vivid = true)
        val rim = 30 * size + 12; val inside = 30 * size + 30
        assertEquals("a plain rim keeps its saturation", saturation(wash), saturation(plain[rim]), .02f)
        assertTrue("a vivid rim gains saturation", saturation(vivid[rim]) > saturation(wash) + .15f)
        assertTrue("and is darker than the wash", channels(vivid[rim]).sum() < channels(wash).sum() - 60)
        assertEquals("the inside is the same", plain[inside], vivid[inside])
        assertTrue("opacity is the same", plain.indices.all { plain[it] ushr 24 == vivid[it] ushr 24 })
        assertTrue("colour stays within opacity", vivid.all { pixel -> channels(pixel).all { it <= pixel ushr 24 } })
    }

    @Test fun granulationMovesColourButNotOpacityAndKeepsTheOverallTone() {
        val solid = IntArray(128 * 128) { wash }
        val shown = PixelPaperTexture(LayerPaperTexture(0f, 100f, granulation = 1f), 1f).rgba8(solid, 128, 0, 0)
        assertTrue("opacity stays", shown.all { it ushr 24 == 255 })
        assertTrue("some pixels hold more pigment, some less", shown.minOf { it ushr 16 and 255 } < 90 && shown.maxOf { it ushr 16 and 255 } > 135)
        for (shift in listOf(16, 8, 0)) assertEquals("the wash about keeps its tone", (wash ushr shift and 255).toDouble(),
            shown.map { it ushr shift and 255 }.average(), 10.0)
        val half = PixelPaperTexture(LayerPaperTexture(0f, 100f, granulation = .4f), 1f).rgba8(solid, 128, 0, 0)
        fun contrast(pixels: IntArray) = pixels.map { it ushr 16 and 255 }.let { v -> val m = v.average(); v.sumOf { abs(it - m) } / v.size }
        assertTrue("less granulation shows less", contrast(half) < contrast(shown) * .6 && contrast(half) > 2)
    }

    @Test fun withoutGranulationTheTextureIsExactlyAsItWas() {
        val paper = PixelPaperTexture(LayerPaperTexture(.5f, 100f), 1f)
        val shown = paper.rgba8(field, size, 0, 0)
        for (i in field.indices) {
            val keep = paper.keepAt(i % size, i / size)
            assertEquals(((field[i] ushr 24) * keep).toDouble(), (shown[i] ushr 24).toDouble(), 1.0)
        }
        assertArrayEquals(field, PixelPaperTexture(LayerPaperTexture(0f, 100f), 1f).rgba8(field, size, 0, 0))
    }

    @Test fun granulationBelongsToThePageAndHighPrecisionLooksTheSame() {
        val texture = PixelPaperTexture(LayerPaperTexture(0f, 100f, granulation = .7f), 1f)
        val whole = texture.rgba8(IntArray(64 * 64) { wash }, 64, 0, 0)
        val part = texture.rgba8(IntArray(16 * 16) { wash }, 16, 32, 16)
        for (y in 0 until 16) for (x in 0 until 16) assertEquals(whole[(y + 16) * 64 + x + 32], part[y * 16 + x])
        fun light(v: Int) = ExtendedSrgb.decode(v / 255f)
        val deep = LongArray(64 * 64) { PackedRgbaF16.packPremultiplied(light(0x6F), light(0xA8), light(0xDC), 1f) }
        val shown = texture.f16(deep, 64, 0, 0)
        for (i in shown.indices) assertEquals("pixel $i", (whole[i] ushr 16 and 255).toDouble(),
            ExtendedSrgb.encode(PackedRgbaF16.premultipliedRed(shown[i])) * 255.0, 6.0)
    }

    @Test fun theReliefIsEvenAndHasNoVisibleRepeatSeam() {
        val relief = PaperRelief(100f)
        val heights = FloatArray(512 * 512) { relief.heightAt((it % 512).toFloat(), (it / 512).toFloat()) }
        assertEquals(0.0, heights.average(), .01)
        assertEquals(1.0, heights.map { it.toDouble().pow(2) }.average(), .02)
        fun step(x: Int) = (0 until 512).map { abs(relief.heightAt(x + 1f, it.toFloat()) - relief.heightAt(x.toFloat(), it.toFloat())).toDouble() }.average()
        assertTrue("the tile's side is like anywhere else", step(511) < (0 until 511 step 37).maxOf { step(it) } * 1.1)
        assertEquals(relief.heightAt(5f, 9f), relief.heightAt(5f - 512f, 9f + 512f), 1e-6f)
    }
}

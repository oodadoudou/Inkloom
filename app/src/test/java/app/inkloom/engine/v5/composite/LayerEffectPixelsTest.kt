package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDotShape
import org.junit.Assert.*
import org.junit.Test

class LayerEffectPixelsTest {
    private val red = 0xFFFF0000.toInt()
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    /** A [size]² region with an opaque square of [color] from [from] until [until]. */
    private fun square(size: Int, from: Int, until: Int, color: Int = black) = IntArray(size * size) { index ->
        val x = index % size; val y = index / size
        if (x in from until until && y in from until until) color else 0
    }

    @Test fun distanceTransformIsExactEuclidean() {
        val seeds = BooleanArray(25).also { it[12] = true }
        val distance = LayerEffectPixels.squaredDistanceToSeeds(seeds, 5, 5)
        for (y in 0 until 5) for (x in 0 until 5)
            assertEquals(((x - 2) * (x - 2) + (y - 2) * (y - 2)).toFloat(), distance[y * 5 + x], 1e-3f)
        assertEquals(Float.MAX_VALUE, LayerEffectPixels.squaredDistanceToSeeds(BooleanArray(9), 3, 3)[4])
    }

    @Test fun grayKeepsAlphaAndMonochromeHardensBothColorAndAlpha() {
        val gray = LayerExpressionColor(LayerExpressionMode.GRAY)
        val pixel = LayerEffectPixels.expression(red, gray)
        assertEquals(255, pixel ushr 24)
        assertEquals(pixel ushr 16 and 255, pixel and 255)
        assertEquals(54, pixel and 255)
        val halfRed = 0x80800000.toInt()
        assertEquals(128, LayerEffectPixels.expression(halfRed, gray) ushr 24)
        val mono = LayerExpressionColor(LayerExpressionMode.MONOCHROME, .5f)
        assertEquals(black, LayerEffectPixels.expression(red, mono))
        assertEquals(white, LayerEffectPixels.expression(0xFFE0E0E0.toInt(), mono))
        assertEquals(0, LayerEffectPixels.expression(0x40000000, mono))
        assertEquals(black, LayerEffectPixels.expression(0x90000000.toInt(), mono))
        assertEquals(black, LayerEffectPixels.expression(0xFFE0E0E0.toInt(), mono.copy(threshold = .95f)))
        assertEquals(0, LayerEffectPixels.expression(0, gray))
    }

    @Test fun toneCoverageFollowsDarknessAndIsSeamlessInWorldSpace() {
        val tone = LayerToneEffect(60f, 45f, ToneDotShape.CIRCLE)
        val effects = PixelLayerEffects(tone = tone, dpi = 600f)
        assertEquals(10f, effects.tonePitchPx, 1e-4f)
        fun coverage(color: Int): Float {
            val pixels = LayerEffectPixels.apply(IntArray(100 * 100) { color }, 100, 100, 0, 0, effects)
            assertTrue(pixels.all { it and 0xFFFFFF == 0 })
            return pixels.sumOf { (it ushr 24).toDouble() }.toFloat() / (255f * pixels.size)
        }
        assertEquals(1f, coverage(black), 1e-3f)
        assertEquals(0f, coverage(white), 1e-3f)
        assertEquals(1f - LayerEffectPixels.luminance(0xFF808080.toInt()), coverage(0xFF808080.toInt()), .03f)
        val whole = LayerEffectPixels.apply(IntArray(64 * 64) { 0xFF606060.toInt() }, 64, 64, 0, 0, effects)
        val part = LayerEffectPixels.apply(IntArray(32 * 32) { 0xFF606060.toInt() }, 32, 32, 32, 16, effects)
        for (y in 0 until 32) for (x in 0 until 32) assertEquals(whole[(y + 16) * 64 + x + 32], part[y * 32 + x])
        val line = PixelLayerEffects(tone = tone.copy(dot = ToneDotShape.LINE, angleDegrees = 0f), dpi = 600f)
        val lines = LayerEffectPixels.apply(IntArray(20 * 20) { 0xFF808080.toInt() }, 20, 20, 0, 0, line)
        for (y in 0 until 20) assertEquals(lines[y * 20], lines[y * 20 + 7])
        assertEquals(0, LayerEffectPixels.apply(IntArray(4), 2, 2, 0, 0, effects).sum())
    }

    @Test fun anInsideEdgeKeepsTheShapeAndACentredOneTakesHalfEachSide() {
        val source = square(40, 5, 35)
        fun drawn(placement: app.inkloom.engine.v5.selection.SelectionStrokePlacement) = LayerEffectPixels.apply(source, 40, 40, 0, 0,
            PixelLayerEffects(border = LayerBorderEffect.Edge(4f, 0xFFFF0000, placement = placement), scale = 1f))
        val inside = drawn(app.inkloom.engine.v5.selection.SelectionStrokePlacement.INSIDE)
        for (i in source.indices) assertEquals("the layer's alpha stays", source[i] ushr 24, inside[i] ushr 24)
        for (x in 5..8) assertEquals(red, inside[20 * 40 + x])
        assertEquals(black, inside[20 * 40 + 20])
        val centre = drawn(app.inkloom.engine.v5.selection.SelectionStrokePlacement.CENTER)
        for (x in 3..6) assertEquals("x $x", red, centre[20 * 40 + x])
        assertEquals(black, centre[20 * 40 + 8])
        assertEquals(0, centre[20 * 40 + 1])
        assertEquals("an old document's edge", app.inkloom.engine.v5.selection.SelectionStrokePlacement.OUTSIDE,
            kotlinx.serialization.json.Json.decodeFromString<LayerBorderEffect.Edge>("""{"widthPx":4.0,"colorArgb":1}""").placement)
    }

    @Test fun edgeOutlinesOpaquePixelsAtTheChosenWidthAndColor() {
        val source = square(40, 15, 25)
        val effects = PixelLayerEffects(border = LayerBorderEffect.Edge(4f, 0xFFFF0000), scale = 1f)
        val result = LayerEffectPixels.apply(source, 40, 40, 0, 0, effects)
        assertEquals(black, result[20 * 40 + 20])
        assertEquals(red, result[20 * 40 + 12])
        assertEquals(red, result[20 * 40 + 11])
        // The measured profile: full to width + 0.5, half at width + 1, nothing from width + 1.5.
        assertEquals(128, result[20 * 40 + 10] ushr 24)
        assertEquals(0, result[20 * 40 + 9])
        assertEquals(0, result[0])
        assertEquals(black, source[20 * 40 + 20])
        assertEquals(0, source[20 * 40 + 12])
        val diagonal = result[(15 - 3) * 40 + (15 - 3)]
        assertEquals("premultiplied red", diagonal ushr 24, diagonal ushr 16 and 255)
        assertEquals(0, diagonal and 0xFFFF)
        assertEquals("4.24 px from the corner is inside a 4 px edge", 255, diagonal ushr 24)
        val farther = result[(15 - 4) * 40 + (15 - 4)]
        assertTrue("5.66 px from the corner is outside", farther == 0)
    }

    @Test fun edgeIsScaledToTheProjection() {
        val effects = PixelLayerEffects(border = LayerBorderEffect.Edge(4f, 0xFFFF0000), scale = .5f)
        assertEquals(2f, effects.borderPx, 1e-4f)
        // 2 + 1.5 px of outline, and the pixel beside the nearest paint that says where its edge runs.
        assertEquals(5, effects.haloPx)
        assertTrue(effects.grows)
        val result = LayerEffectPixels.apply(square(40, 15, 25), 40, 40, 0, 0, effects)
        assertEquals(red, result[20 * 40 + 13])
        assertEquals(128, result[20 * 40 + 12] ushr 24)
        assertEquals(0, result[20 * 40 + 11])
        assertEquals(LayerPropertyEffects.MAX_BORDER_PX, PixelLayerEffects(border = LayerBorderEffect.Edge(1000f)).borderPx, 1e-4f)
    }

    @Test fun watercolorDarkensTheRimAndThinsTheInside() {
        val source = square(40, 5, 35, 0xFF8080FF.toInt())
        val effects = PixelLayerEffects(border = LayerBorderEffect.Watercolor(6f, .6f, .8f))
        assertFalse(effects.grows)
        val result = LayerEffectPixels.apply(source, 40, 40, 0, 0, effects)
        val rim = result[20 * 40 + 5]
        val inside = result[20 * 40 + 20]
        assertEquals(255, rim ushr 24)
        assertTrue(kotlin.math.abs((inside ushr 24) - 153) <= 1)
        assertTrue("rim is darker", (rim and 255) / 255f < (inside and 255) / (inside ushr 24).toFloat())
        assertEquals(0, result[2 * 40 + 2])
        assertTrue(result.indices.all { (source[it] == 0) == (result[it] == 0) })
    }

    @Test fun effectsApplyInOrderExpressionToneBorder() {
        val effects = PixelLayerEffects(border = LayerBorderEffect.Edge(2f, 0xFFFFFFFF),
            expression = LayerExpressionColor(LayerExpressionMode.MONOCHROME, .5f))
        val result = LayerEffectPixels.apply(square(20, 8, 12, red), 20, 20, 0, 0, effects)
        assertEquals(black, result[10 * 20 + 10])
        assertEquals(white, result[10 * 20 + 6])
        assertNull(PixelLayerEffects.of(LayerPropertyEffects(), 300f, 1f))
    }
}

package app.inkloom.engine.v5.composite

import app.inkloom.document.GradientColorStop
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelAdjustmentTest {
    @Test fun channelAdjustmentsPreserveF16AlphaMasksAndSourcePixels() {
        val surface = PixelTileSurface(64, 64, 64, pixelFormat = app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16)
        val color = app.inkloom.engine.v5.surface.PackedRgbaF16.packPremultiplied(.3f, .2f, .1f, .5f)
        surface.beginWrite("fixture").use {
            it.editTileF16(app.inkloom.engine.v5.surface.PixelTileKey(0, 0), app.inkloom.engine.v5.surface.PixelRect(0, 0, 64, 64)) { pixels, stride ->
                pixels[10 * stride + 10] = color; pixels[10 * stride + 40] = color
            }
            it.commit().close()
        }
        val mask = MaskTileSurface(64, 64, 64, initialDefaultAlpha = 255)
        mask.beginWrite("mask").use { it.setAlpha(40, 10, 0); it.commit().close() }
        val adjustments = listOf(
            LayerAdjustment(LayerAdjustmentKind.LEVELS, redLevels = app.inkloom.document.AdjustmentLevels(outputWhite = 0f)),
            LayerAdjustment(LayerAdjustmentKind.CURVES, redCurve = listOf(app.inkloom.document.AdjustmentCurvePoint(0f, 0f),
                app.inkloom.document.AdjustmentCurvePoint(1f, 0f)), redCurveSmooth = true))
        adjustments.forEach { value ->
            val output = PixelAdjustmentProjectionCache(64, 64, 64, surface.pixelFormat, "f16-${value.kind}")
                .update(surface.snapshot(), value, 1f, mask.snapshot()).snapshot
            val changed = output.packedF16At(10, 10)
            assertEquals(.5f, app.inkloom.engine.v5.surface.PackedRgbaF16.alpha(changed), .001f)
            assertEquals(0f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedRed(changed), 0f)
            assertEquals(.2f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedGreen(changed), .001f)
            assertEquals(.1f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedBlue(changed), .001f)
            assertEquals(color, output.packedF16At(40, 10))
            assertEquals(color, surface.snapshot().packedF16At(10, 10))
        }
    }

    private fun luma(c: FloatArray) = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]
    private fun spread(c: FloatArray) = c.max() - c.min()

    @Test fun vibranceRaisesMutedColoursMostAndKeepsLumaHueAndRange() {
        val value = LayerAdjustment(LayerAdjustmentKind.VIBRANCE, vibrance = 1f)
        val muted = floatArrayOf(.4f, .5f, .6f); val vivid = floatArrayOf(.1f, .5f, .95f)
        fun after(c: FloatArray, v: LayerAdjustment = value) = PixelAdjustmentMath.apply(c[0], c[1], c[2], v)
        assertTrue(spread(after(muted)) / spread(muted) > 1.5f)
        assertTrue(spread(after(vivid)) / spread(vivid) < 1.2f)
        for (r in 0..10) for (g in 0..10) for (b in 0..10) for (amount in listOf(-1f, -.4f, .5f, 1f)) for (saturation in listOf(-1f, 0f, 1f)) {
            val c = floatArrayOf(r / 10f, g / 10f, b / 10f)
            val out = after(c, value.copy(vibrance = amount, saturation = saturation))
            assertTrue("${c.toList()} ${out.toList()}", out.all { it in -1e-4f..1.0001f })
            assertEquals(luma(c), luma(out), 1e-4f)
            // The middle channel keeps its place between the others: the hue.
            val low = c.indices.minBy { c[it] }; val high = c.indices.maxBy { c[it] }; val middle = 3 - low - high
            if (low != high && spread(out) > .01f) assertEquals((c[middle] - c[low]) / spread(c), (out[middle] - out[low]) / spread(out), .01f)
        }
        org.junit.Assert.assertArrayEquals("greys stay", floatArrayOf(.3f, .3f, .3f), after(floatArrayOf(.3f, .3f, .3f)), 1e-6f)
        org.junit.Assert.assertArrayEquals("nothing asked", muted, after(muted, LayerAdjustment(LayerAdjustmentKind.VIBRANCE)), 1e-6f)
    }

    @Test fun vibranceGoesEasyOnSkin() {
        val value = LayerAdjustment(LayerAdjustmentKind.VIBRANCE, vibrance = 1f)
        // One colour turned to an orange and to a blue of the same distance from grey.
        val skin = PixelAdjustmentMath.apply(.8f, .65f, .55f, value); val sky = PixelAdjustmentMath.apply(.55f, .65f, .8f, value)
        assertTrue(spread(skin) > .25f)
        assertTrue(spread(skin) - .25f < (spread(sky) - .25f) * .6f)
        val kernel = PixelAdjustmentKernel(value); val result = FloatArray(3)
        kernel.applyInto(.8f, .65f, .55f, result)
        org.junit.Assert.assertArrayEquals(skin, result, 1e-6f)
    }

    @Test fun singleChannelLevelsLeaveOtherColorsAndAlphaUntouched() {
        val value = LayerAdjustment(LayerAdjustmentKind.LEVELS,
            redLevels = app.inkloom.document.AdjustmentLevels(outputWhite = 0f))
        org.junit.Assert.assertArrayEquals(floatArrayOf(0f, .4f, .8f),
            PixelAdjustmentMath.apply(.2f, .4f, .8f, value), .00001f)
        val kernel = PixelAdjustmentKernel(value); val result = FloatArray(3)
        kernel.applyInto(.2f, .4f, .8f, result)
        org.junit.Assert.assertArrayEquals(PixelAdjustmentMath.apply(.2f, .4f, .8f, value), result, .00001f)
        val legacy = LayerAdjustment(LayerAdjustmentKind.LEVELS, inputBlack = .1f, inputGamma = 2f,
            inputWhite = .9f, outputBlack = .2f, outputWhite = .8f)
        val neutral = app.inkloom.document.AdjustmentLevels()
        assertEquals(legacy, legacy.copy(redLevels = neutral, greenLevels = neutral, blueLevels = neutral))
    }

    @Test fun levelsCombineRgbMasterWithAllChannelsAndSanitizeInvalidParameters() {
        val value = LayerAdjustment(LayerAdjustmentKind.LEVELS, outputBlack = .2f, outputWhite = .8f,
            redLevels = app.inkloom.document.AdjustmentLevels(outputWhite = 0f),
            greenLevels = app.inkloom.document.AdjustmentLevels(outputBlack = 1f),
            blueLevels = app.inkloom.document.AdjustmentLevels(inputGamma = 2f))
        org.junit.Assert.assertArrayEquals(floatArrayOf(.2f, .8f, .5f),
            PixelAdjustmentMath.apply(.2f, .4f, .25f, value), .00001f)
        val malformed = value.copy(redLevels = app.inkloom.document.AdjustmentLevels(Float.NaN,
            Float.POSITIVE_INFINITY, Float.NaN, Float.NEGATIVE_INFINITY, Float.NaN))
        val kernel = PixelAdjustmentKernel(malformed); val result = FloatArray(3)
        for (n in 0..100) {
            kernel.applyInto(n / 100f, .4f, .25f, result)
            org.junit.Assert.assertArrayEquals(PixelAdjustmentMath.apply(n / 100f, .4f, .25f, malformed), result, .00001f)
            assertTrue(result.all { it.isFinite() && it in 0f..1f })
        }
    }

    @Test fun channelLevelsRoundTripAndOldDocumentsDefaultToNeutral() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = true }
        val value = LayerAdjustment(LayerAdjustmentKind.LEVELS,
            redLevels = app.inkloom.document.AdjustmentLevels(inputBlack = .2f),
            blueLevels = app.inkloom.document.AdjustmentLevels(outputWhite = .7f))
        val encoded = json.encodeToString(LayerAdjustment.serializer(), value)
        assertEquals(value, json.decodeFromString(LayerAdjustment.serializer(), encoded))
        val old = json.decodeFromString(LayerAdjustment.serializer(), """{"kind":"LEVELS","inputGamma":2.0}""")
        assertEquals(app.inkloom.document.AdjustmentLevels(), old.redLevels)
        assertEquals(.5f, PixelAdjustmentMath.apply(.25f, .25f, .25f, old)[0], .00001f)
    }

    @Test fun posterizeUsesExactPerChannelLevelsAndClampsInvalidCounts() {
        for (levels in listOf(-1, 2, 3, 8, 20, 200)) {
            val actual = levels.coerceIn(2, 20)
            val values = (0..1000).map { n ->
                PixelAdjustmentMath.apply(n / 1000f, n / 1000f, n / 1000f,
                    LayerAdjustment(LayerAdjustmentKind.POSTERIZE, posterizeLevels = levels))[0]
            }
            assertEquals(actual, values.distinct().size)
            assertEquals(0f, values.first(), 0f); assertEquals(1f, values.last(), 0f)
        }
    }

    @Test fun thresholdUsesLuminanceAndIncludesItsBoundary() {
        val value = LayerAdjustment(LayerAdjustmentKind.THRESHOLD, threshold = .5f)
        // Green is lighter than red despite the same channel magnitude.
        org.junit.Assert.assertArrayEquals(floatArrayOf(0f, 0f, 0f), PixelAdjustmentMath.apply(1f, 0f, 0f, value), 0f)
        org.junit.Assert.assertArrayEquals(floatArrayOf(1f, 1f, 1f), PixelAdjustmentMath.apply(0f, 1f, 0f, value), 0f)
        org.junit.Assert.assertArrayEquals(floatArrayOf(1f, 1f, 1f), PixelAdjustmentMath.apply(.5f, .5f, .5f, value), 0f)
    }

    @Test fun invertIsAnInvolutionAndLuminosityHasNeutralAndBlackWhiteEndpoints() {
        val rgb = floatArrayOf(.1f, .4f, .8f)
        val invert = LayerAdjustment(LayerAdjustmentKind.INVERT)
        val result = PixelAdjustmentMath.apply(rgb[0], rgb[1], rgb[2], invert)
        org.junit.Assert.assertArrayEquals(rgb, PixelAdjustmentMath.apply(result[0], result[1], result[2], invert), .00001f)
        val hsv = LayerAdjustment(LayerAdjustmentKind.HUE_SATURATION)
        org.junit.Assert.assertArrayEquals(rgb, PixelAdjustmentMath.apply(rgb[0], rgb[1], rgb[2], hsv), .00001f)
        for (amount in listOf(-1f, 1f)) {
            org.junit.Assert.assertArrayEquals(FloatArray(3) { if (amount > 0f) 1f else 0f },
                PixelAdjustmentMath.apply(rgb[0], rgb[1], rgb[2], hsv.copy(luminosity = amount)), .00001f)
        }
    }

    @Test fun newAdjustmentsPreserveAlphaAndMasksWithoutEditingOriginalPixels() {
        val ink = PixelTileSurface(64, 64, tileSize = 64)
        ink.beginWrite("fixture").use { write ->
            write.setPixel(10, 10, 0x80402010.toInt()); write.setPixel(40, 10, 0x80402010.toInt())
            write.commit().close()
        }
        val mask = MaskTileSurface(64, 64, 64, initialDefaultAlpha = 255)
        mask.beginWrite("mask").use { write -> write.setAlpha(40, 10, 0); write.commit().close() }
        for (kind in listOf(LayerAdjustmentKind.POSTERIZE, LayerAdjustmentKind.INVERT, LayerAdjustmentKind.THRESHOLD)) {
            val output = PixelAdjustmentProjectionCache(64, 64, 64, ink.pixelFormat, "test-$kind")
                .update(ink.snapshot(), LayerAdjustment(kind), 1f, mask.snapshot()).snapshot
            assertEquals(128, output.pixelAt(10, 10) ushr 24)
            assertEquals(0, output.pixelAt(0, 0))
            assertEquals(0x80402010.toInt(), output.pixelAt(40, 10))
            assertEquals(0x80402010.toInt(), ink.pixelAt(10, 10))
        }
    }

    @Test fun allAdjustmentKindsProduceFiniteBoundedRgb() {
        LayerAdjustmentKind.entries.forEach { kind ->
            val adjustment = LayerAdjustment(
                kind = kind,
                brightness = .2f,
                contrast = .25f,
                hueDegrees = 90f,
                saturation = .3f,
                inputBlack = .1f,
                inputGamma = .8f,
                inputWhite = .9f,
                shadowsRed = .2f,
                midtonesGreen = -.2f,
                highlightsBlue = .15f,
                gradient = listOf(GradientColorStop(0f, 0xFF102040), GradientColorStop(1f, 0xFFFFC080)),
            )
            val output = PixelAdjustmentMath.apply(.2f, .4f, .8f, adjustment)
            assertEquals(3, output.size)
            assertTrue("$kind $output", output.all { it.isFinite() && it in 0f..1f })
        }
    }

    @Test fun preparedPixelKernelMatchesReferenceOperationsWithoutPerPixelArrays() {
        val random = kotlin.random.Random(7)
        for (kind in LayerAdjustmentKind.entries) {
            val value = LayerAdjustment(kind = kind, brightness = .2f, contrast = -.3f,
                hueDegrees = 47f, saturation = .4f, luminosity = .25f, posterizeLevels = 5, threshold = .6f, inputBlack = .1f, inputGamma = 1.3f,
                inputWhite = .9f, outputBlack = .08f, outputWhite = .95f,
                shadowsRed = .2f, midtonesGreen = -.15f, highlightsBlue = .3f,
                gradient = listOf(GradientColorStop(0f, 0xFF102040), GradientColorStop(.6f, 0xFF55A0F0),
                    GradientColorStop(1f, 0xFFFFDD20)))
            val kernel = PixelAdjustmentKernel(value)
            val reused = FloatArray(3)
            repeat(100) {
                val red = random.nextFloat(); val green = random.nextFloat(); val blue = random.nextFloat()
                val reference = PixelAdjustmentMath.apply(red, green, blue, value)
                kernel.applyInto(red, green, blue, reused)
                for (channel in 0..2) assertEquals("$kind channel $channel", reference[channel], reused[channel], 0.00001f)
            }
        }
    }

    @Test fun adjustmentAffectsOnlyCompositedLayersBelowAndKeepsAlpha() {
        val ink = PixelTileSurface(64, 64, tileSize = 64)
        ink.beginWrite("gray").run { setPixel(10, 10, 0x80404040.toInt()); commit().close() }
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        val adjustment = PixelProjectionNode.Adjustment("bright", LayerAdjustment(
            kind = LayerAdjustmentKind.BRIGHTNESS_CONTRAST,
            brightness = .4f,
        ))

        val changed = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot())), adjustment,
        )).snapshot.pixelAt(10, 10)

        assertEquals(128, changed ushr 24)
        assertTrue((changed ushr 16 and 255) > 64)
        assertEquals(0x80404040.toInt(), cache.update(listOf(adjustment, PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot())))).snapshot.pixelAt(10, 10))
    }

    @Test fun maskAndOpacityInterpolateWithoutChangingSourceSurface() {
        val ink = PixelTileSurface(64, 64, tileSize = 64)
        ink.beginWrite("black").run {
            setPixel(10, 10, 0xff000000.toInt()); setPixel(20, 10, 0xff000000.toInt()); commit().close()
        }
        val mask = MaskTileSurface(64, 64, tileSize = 64, initialDefaultAlpha = 255)
        mask.beginWrite("hide").run { setAlpha(20, 10, 0); commit().close() }
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        fun nodes() = listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot())),
            PixelProjectionNode.Adjustment("levels", LayerAdjustment(kind = LayerAdjustmentKind.LEVELS, outputBlack = 1f), .5f, mask = mask.snapshot()),
        )

        val first = cache.update(nodes())
        assertEquals(128, first.snapshot.pixelAt(10, 10) ushr 16 and 255)
        assertEquals(0xff000000.toInt(), first.snapshot.pixelAt(20, 10))
        assertEquals(0, cache.update(nodes()).recomposedTileCount)
        assertEquals(0xff000000.toInt(), ink.pixelAt(10, 10))
    }

    @Test fun adjustmentBlendModeChangesResultAndInvalidatesOnlyChangedTile() {
        val ink = PixelTileSurface(64, 64, tileSize = 64)
        ink.beginWrite("gray").run { setPixel(10, 10, 0xff404040.toInt()); commit().close() }
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        fun nodes(mode: PixelBlendMode) = listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot())),
            PixelProjectionNode.Adjustment("bright", LayerAdjustment(brightness = .5f), blendMode = mode),
        )
        val normal = cache.update(nodes(PixelBlendMode.NORMAL)).snapshot.pixelAt(10, 10)
        val multiply = cache.update(nodes(PixelBlendMode.MULTIPLY)).snapshot.pixelAt(10, 10)
        assertTrue((multiply ushr 16 and 255) < (normal ushr 16 and 255))
        assertEquals(0, cache.update(nodes(PixelBlendMode.MULTIPLY)).recomposedTileCount)
    }

    private fun opaque(vararg points: Pair<Int, Int>, color: Int = 0xff404040.toInt(),
        format: app.inkloom.engine.v5.surface.PixelTileFormat = app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_SRGB_8888,
    ) = PixelTileSurface(64, 64, tileSize = 64, pixelFormat = format).also { surface ->
        surface.beginWrite("fixture").run { points.forEach { (x, y) -> setPixel(x, y, color) }; commit().close() }
    }

    private fun invert(id: String, clipped: Boolean = true, opacity: Float = 1f) = PixelProjectionNode.Adjustment(id,
        LayerAdjustment(kind = LayerAdjustmentKind.INVERT), opacity, clipToBaseBelow = clipped)

    @Test fun clippedAdjustmentChangesOnlyItsBaseCoverage() {
        val below = opaque(10 to 10, 20 to 10)
        val base = opaque(20 to 10, 30 to 10, color = 0xff202020.toInt())
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        val result = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("below", below.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot())),
            invert("clip"),
        )).snapshot
        assertEquals("pixels outside the base keep their color", 0xff404040.toInt(), result.pixelAt(10, 10))
        assertEquals(0xffdfdfdf.toInt(), result.pixelAt(20, 10))
        assertEquals(0xffdfdfdf.toInt(), result.pixelAt(30, 10))
        assertEquals(0, result.pixelAt(40, 10))
        assertEquals(0xff202020.toInt(), base.pixelAt(20, 10))
    }

    @Test fun clippedAdjustmentFollowsBaseOpacityMaskAndOwnOpacity() {
        val base = opaque(10 to 10, 20 to 10, color = 0xff000000.toInt())
        val mask = MaskTileSurface(64, 64, tileSize = 64, initialDefaultAlpha = 255)
        mask.beginWrite("hide").run { setAlpha(20, 10, 0); commit().close() }
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        fun nodes(baseOpacity: Float, opacity: Float) = listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot(), opacity = baseOpacity, mask = mask.snapshot())),
            invert("clip", opacity = opacity),
        )
        val half = cache.update(nodes(1f, .5f)).snapshot
        assertEquals(128, half.pixelAt(10, 10) ushr 16 and 255)
        assertEquals("the base mask hides the base and the clipped adjustment", 0, half.pixelAt(20, 10))
        val faded = cache.update(nodes(.5f, 1f)).snapshot.pixelAt(10, 10)
        assertEquals(128, faded ushr 24)
        assertEquals("inverting black at half base coverage", 64, faded ushr 16 and 255)
    }

    @Test fun clippedAdjustmentIncludesClippedLayersBelowAndKeepsLaterClippingScope() {
        val base = opaque(10 to 10, 20 to 10, color = 0xff000000.toInt())
        val clippedBelow = opaque(10 to 10, 40 to 10, color = 0xffff0000.toInt())
        val clippedAbove = opaque(20 to 10, 40 to 10, color = 0xff0000ff.toInt())
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        val result = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("red", clippedBelow.snapshot(), clipToBaseBelow = true)),
            invert("clip"),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("blue", clippedAbove.snapshot(), clipToBaseBelow = true)),
        )).snapshot
        assertEquals("red clipped content is inverted with its base", 0xff00ffff.toInt(), result.pixelAt(10, 10))
        assertEquals("a clipped layer above the adjustment remains visible", 0xff0000ff.toInt(), result.pixelAt(20, 10))
        assertEquals("and remains limited to the base", 0, result.pixelAt(40, 10))
    }

    @Test fun stackedClippedAdjustmentsAndHiddenOrMissingBasesHaveExplicitScope() {
        val base = opaque(10 to 10, color = 0xff000000.toInt())
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64)
        val twice = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot())), invert("a"), invert("b"),
        )).snapshot
        assertEquals(0xff000000.toInt(), twice.pixelAt(10, 10))
        val hidden = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("below", opaque(10 to 10).snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot(), visible = false)), invert("a"),
        )).snapshot
        assertEquals(0xff404040.toInt(), hidden.pixelAt(10, 10))
        val orphan = cache.update(listOf(invert("a"),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("above", opaque(10 to 10).snapshot())))).snapshot
        assertEquals(0xff404040.toInt(), orphan.pixelAt(10, 10))
    }

    @Test fun clippedAdjustmentUsesIsolatedFolderBaseAndF16Precision() {
        val format = app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        val below = PixelTileSurface(64, 64, tileSize = 64, pixelFormat = format)
        val child = PixelTileSurface(64, 64, tileSize = 64, pixelFormat = format)
        val black = app.inkloom.engine.v5.surface.PackedRgbaF16.packPremultiplied(0f, 0f, 0f, 1f)
        val gray = app.inkloom.engine.v5.surface.PackedRgbaF16.packPremultiplied(.25f, .25f, .25f, 1f)
        below.beginWrite("below").use {
            it.editTileF16(app.inkloom.engine.v5.surface.PixelTileKey(0, 0), app.inkloom.engine.v5.surface.PixelRect(0, 0, 64, 64)) { pixels, stride ->
                pixels[10 * stride + 10] = gray; pixels[10 * stride + 20] = gray
            }
            it.commit().close()
        }
        child.beginWrite("child").use {
            it.editTileF16(app.inkloom.engine.v5.surface.PixelTileKey(0, 0), app.inkloom.engine.v5.surface.PixelRect(0, 0, 64, 64)) { pixels, stride ->
                pixels[10 * stride + 20] = black
            }
            it.commit().close()
        }
        val cache = PixelGroupProjectionCache(64, 64, tileSize = 64, format = format)
        val result = cache.update(listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("below", below.snapshot())),
            PixelProjectionNode.Group("folder", listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("child", child.snapshot())))),
            invert("clip"),
        )).snapshot
        assertEquals(gray, result.packedF16At(10, 10))
        assertEquals(1f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedRed(result.packedF16At(20, 10)), .001f)
    }

    @Test fun highPrecisionPagesMatchEightBitCorrectionsAndKeepNeutralHdr() {
        val f16 = app.inkloom.engine.v5.surface.PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        val colors = listOf(0xff6496c8.toInt(), 0x80301810.toInt(), 0xff0a0a0a.toInt(), 0xfff0e0d0.toInt())
        val eight = PixelTileSurface(64, 64, 64)
        val high = PixelTileSurface(64, 64, 64, pixelFormat = f16)
        eight.beginWrite("8").use { w -> colors.forEachIndexed { i, c -> w.setPixel(i, 0, c) }; w.commit().close() }
        high.beginWrite("16").use {
            it.editTileF16(app.inkloom.engine.v5.surface.PixelTileKey(0, 0), app.inkloom.engine.v5.surface.PixelRect(0, 0, 64, 64)) { pixels, stride ->
                colors.forEachIndexed { i, c -> pixels[i] = app.inkloom.engine.v5.surface.PackedRgbaF16.fromPremultipliedArgb8888(c) }
                pixels[stride] = app.inkloom.engine.v5.surface.PackedRgbaF16.packPremultiplied(1.4f, .5f, -.05f, 1f)
            }
            it.commit().close()
        }
        val adjustments = listOf(
            LayerAdjustment(LayerAdjustmentKind.THRESHOLD, threshold = .5f),
            LayerAdjustment(LayerAdjustmentKind.BRIGHTNESS_CONTRAST, brightness = .2f, contrast = .3f),
            LayerAdjustment(LayerAdjustmentKind.LEVELS, inputBlack = .1f, inputGamma = 1.6f, inputWhite = .9f),
            LayerAdjustment(LayerAdjustmentKind.CURVES, curve = listOf(app.inkloom.document.AdjustmentCurvePoint(0f, 0f),
                app.inkloom.document.AdjustmentCurvePoint(.5f, .7f), app.inkloom.document.AdjustmentCurvePoint(1f, 1f))),
            LayerAdjustment(LayerAdjustmentKind.HUE_SATURATION, hueDegrees = 40f, saturation = .3f),
            LayerAdjustment(LayerAdjustmentKind.INVERT),
            LayerAdjustment(LayerAdjustmentKind.POSTERIZE, posterizeLevels = 4),
        )
        adjustments.forEach { value ->
            val a = PixelAdjustmentProjectionCache(64, 64, 64, eight.pixelFormat, "8-${value.kind}").update(eight.snapshot(), value, 1f, null).snapshot
            val b = PixelAdjustmentProjectionCache(64, 64, 64, f16, "16-${value.kind}").update(high.snapshot(), value, 1f, null).snapshot
            colors.indices.forEach { x ->
                val expected = a.pixelAt(x, 0)
                val actual = app.inkloom.engine.v5.surface.PackedRgbaF16.toPremultipliedArgb8888(b.packedF16At(x, 0))
                for (shift in listOf(24, 16, 8, 0)) assertEquals("${value.kind} pixel $x channel $shift",
                    expected ushr shift and 255, actual ushr shift and 255, 2)
            }
        }
        val neutral = PixelAdjustmentProjectionCache(64, 64, 64, f16, "neutral").update(high.snapshot(),
            LayerAdjustment(LayerAdjustmentKind.BRIGHTNESS_CONTRAST), 1f, null).snapshot
        val hdr = neutral.packedF16At(0, 1)
        assertEquals("neutral corrections keep HDR", 1.4f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedRed(hdr), .01f)
        assertEquals(-.05f, app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedBlue(hdr), .01f)
        val brighter = PixelAdjustmentProjectionCache(64, 64, 64, f16, "bright").update(high.snapshot(),
            LayerAdjustment(LayerAdjustmentKind.BRIGHTNESS_CONTRAST, brightness = .1f), 1f, null).snapshot
        assertTrue("brightness extends HDR instead of clipping it", app.inkloom.engine.v5.surface.PackedRgbaF16.premultipliedRed(brighter.packedF16At(0, 1)) > 1.4f)
    }

    private fun assertEquals(message: String, expected: Int, actual: Int, tolerance: Int) =
        assertTrue("$message expected $expected but was $actual", kotlin.math.abs(expected - actual) <= tolerance)
}

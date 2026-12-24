package app.inkloom

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.raster.*
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.NativeRasterOps
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeStampCoverageParityTest {
    @Test fun nativeStrokePaintMatchesKotlinSamplingAndAccumulationExactly() {
        val random = java.util.Random(481209L)
        val tip = BrushTipMask(79, 53, ByteArray(79 * 53).also(random::nextBytes))
        val grain = BrushTipMask(17, 23, ByteArray(17 * 23).also(random::nextBytes))
        val stride = 32
        // Each case has its own incoming backdrop; opaque accumulation must not hide later errors.
        repeat(240) { case ->
            val expected = ShortArray(stride * stride) { if (case % 3 != 0) random.nextInt().toShort() else 0 }
            val actual = expected.copyOf()
            val inColor = expected.copyOf()
            val pixels = IntArray(stride * stride)
            val ceiling = if (case % 5 == 0) .37f else 1f
            val color = if (case % 2 == 0) 0xff29a5de.toInt() else 0x804123ef.toInt()
            val tileLeft = if (case % 2 == 0) 128 else 0
            val tileTop = 64
            val left = tileLeft + case % 5
            val top = tileTop + case % 7
            val right = tileLeft + stride - case % 3
            val bottom = tileTop + stride - case % 4
            val cx = tileLeft + random.nextFloat() * 48f - 8f
            val cy = tileTop + random.nextFloat() * 48f - 8f
            val rx = .05f + random.nextFloat() * 30f
            val ry = .05f + random.nextFloat() * 30f
            val angle = random.nextFloat() * 6.2831855f
            val cosine = cos(angle)
            val sine = sin(angle)
            val alpha = when (case % 8) { 0 -> 0f; 1 -> 1f; else -> random.nextFloat() }
            val density = random.nextFloat()
            val grainAngle = random.nextFloat() * 6.2831855f
            val gc = cos(grainAngle)
            val gs = sin(grainAngle)
            val wavelength = 1f + random.nextFloat() * 73f
            val wavelengthY = 1f + random.nextFloat() * 73f
            val movement = random.nextFloat()
            val phaseX = random.nextFloat() * 8f - 4f
            val phaseY = random.nextFloat() * 8f - 4f
            val hasGrain = case % 4 != 0
            val level = tip.levelForOutput(rx * 2f, ry * 2f)
            val nativeTip = tip.nativeLevel(level)
            val nativeGrain = grain.nativeLevel(0)
            for (y in top until bottom) for (x in left until right) {
                val dx = x + .5f - cx
                val dy = y + .5f - cy
                val localX = cosine * dx + sine * dy
                val localY = -sine * dx + cosine * dy
                var coverage = tip.coverageAtPixel(localX, localY, rx, ry, cosine, sine, level) * alpha
                if (coverage <= 0f) continue
                if (hasGrain) {
                    val gx = x + .5f - cx * (1f - movement)
                    val gy = y + .5f - cy * (1f - movement)
                    val u = (gc * gx + gs * gy) / wavelength + phaseX
                    val v = (-gs * gx + gc * gy) / wavelengthY + phaseY
                    val sampled = grain.coverageAt(u - floor(u), v - floor(v))
                    coverage *= 1f - density + sampled * density
                }
                val paint = (1f - (1f - coverage.coerceIn(0f, 1f))).coerceIn(0f, 1f)
                val index = (y - tileTop) * stride + x - tileLeft
                val old = StrokeCoverageTiles.value(expected[index])
                if (paint > 0f && old < ceiling) expected[index] = StrokeCoverageTiles.stored(old + (ceiling - old) * paint)
            }
            fun deposit(total: ShortArray, onto: IntArray?) = NativeRasterOps.depositStrokePaint(
                total, onto, color, stride, tileLeft, tileTop, left, top, right, bottom,
                cx, cy, rx, ry, cosine, sine, alpha, ceiling,
                nativeTip.coverage, nativeTip.width, nativeTip.height,
                if (hasGrain) nativeGrain.coverage else null, nativeGrain.width, nativeGrain.height,
                density, gc, gs, wavelength, wavelengthY, movement, phaseX, phaseY,
            )
            assertTrue("Native kernel must execute case $case", deposit(actual, null))
            assertArrayEquals("Exact stroke paint case $case", expected, actual)
            assertTrue(deposit(inColor, pixels))
            assertArrayEquals("Drawing the pixels leaves the paint the same, case $case", expected, inColor)
        }
    }

    /** The same coloured, half-clear stroke with the kernels and, as a clip turns them off, without. */
    @Test fun aStrokeLooksTheSameWithAndWithoutTheKernels() {
        val tip = BrushTipMask(31, 31, ByteArray(31 * 31) { (255 - (it % 31) * 8).toByte() })
        for (hueJitter in listOf(0f, 40f))
            for (blend in DryBlend.entries) for (opacity in listOf(1f, .4f)) {
                fun draw(clip: DabClip?): IntArray {
                    val surface = PixelTileSurface(300, 64)
                    val under = surface.beginWrite("layer")
                    under.replacePremultipliedPixels(PixelRect(0, 0, 300, 64), IntArray(300 * 64) { 0x80402010.toInt() })
                    surface.commit(under).close()
                    val op = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 30f, colorArgb = 0xff29a5de.toInt(), spacingRatio = .07f,
                        tips = listOf(tip), opacity = opacity, flow = .06f, blend = blend, hueJitterDegrees = hueJitter), clip = clip)
                    val session = op.begin(PaintOpContext(3L, surface.revision, "test")) as PublishablePaintOpSession
                    session.apply(PaintBatch(3L, 0L, List(5) { StrokeSample(it.toLong(), DocumentPoint(20f + it * 60f, 20f + it * 5f), it * 4_000_000L, 1f, 0f, 0f) }, null, false))
                    session.finish(PaintBatch.empty(3L, 1L, true))
                    session.publish().record.close()
                    return surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, 300, 64))
                }
                assertArrayEquals("$blend at $opacity, hue jitter $hueJitter", draw { _, _, _, _ -> 1f }, draw(null))
            }
    }

    @Test fun everyDualAlphaPairMatchesAllModesPaintAndEraserExactly() {
        val primary = ShortArray(65536) { (it % 256 * 257).toShort() }
        val secondary = ShortArray(65536) { (it / 256 * 257).toShort() }
        val colors = listOf(0xff29a5de.toInt(), 0x804123ef.toInt(), 0x00123456)
        for (mode in DualBrushCompositeMode.entries) {
            val coverage = FloatArray(65536) {
                StampPaintOp.combineDualCoverage(StrokeCoverageTiles.value(primary[it]), StrokeCoverageTiles.value(secondary[it]), mode)
            }
            for (color in colors) for (erase in listOf(false, true)) {
                val expected = IntArray(65536) { index ->
                    val alpha = (((if (erase) 255 else color ushr 24) * coverage[index]) + .5f).toInt()
                    if (erase) (alpha shl 24) or (alpha shl 16) or (alpha shl 8) or alpha
                    else (alpha shl 24) or ((((color ushr 16) and 255) * alpha + 127) / 255 shl 16) or
                        ((((color ushr 8) and 255) * alpha + 127) / 255 shl 8) or ((color and 255) * alpha + 127) / 255
                }
                val actual = IntArray(65536)
                assertTrue(NativeRasterOps.compositeDualCoverage(actual, primary, secondary, 256,
                    0, 0, 256, 256, mode.ordinal, color, erase))
                assertArrayEquals("Dual mode=$mode color=$color erase=$erase", expected, actual)
            }
        }
        val clipped = IntArray(16) { 0x12345678 }
        assertTrue(NativeRasterOps.compositeDualCoverage(clipped, null, null, 4,
            1, 1, 3, 3, 0, -1, false))
        assertArrayEquals(IntArray(16) { if (it / 4 in 1..2 && it % 4 in 1..2) 0 else 0x12345678 }, clipped)
        val beforeInvalid = clipped.copyOf()
        assertFalse(NativeRasterOps.compositeDualCoverage(clipped, null, null, 4,
            0, 0, 4, 4, 13, -1, false))
        assertArrayEquals(beforeInvalid, clipped)
    }

    @Test fun invalidNativeCoverageArgumentsDoNotPartiallyWrite() {
        val original = shortArrayOf(0, 12, 640, -1)
        for (invalid in 0..3) {
            val actual = original.copyOf()
            assertFalse(NativeRasterOps.depositStrokePaint(
                actual, null, -1, 2, 0, 0, 0, 0, if (invalid == 0) 3 else 2, 2,
                if (invalid == 1) Float.NaN else 1f, 1f, 1f, 1f, 1f, 0f, 1f, 1f,
                byteArrayOf(-1), if (invalid == 2) 2 else 1, 1,
                byteArrayOf(-1), 1, 1, 1f, 1f, 0f, if (invalid == 3) 0f else 1f, 1f, 0f, 0f, 0f,
            ))
            assertArrayEquals(original, actual)
        }
    }
}

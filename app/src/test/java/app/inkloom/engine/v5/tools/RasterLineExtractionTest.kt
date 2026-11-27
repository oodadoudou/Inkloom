package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.settings.RasterFilterPreset
import org.junit.Assert.*
import org.junit.Test

class RasterLineExtractionTest {
    private val size = 40

    /** White paper with a black square from 10 to 29 on both axes. */
    private fun square() = FloatArray(size * size) { val x = it % size; val y = it / size; if (x in 10..29 && y in 10..29) 0f else 1f }
    private fun at(values: FloatArray, x: Int, y: Int) = values[y * size + x]

    @Test fun edgesOfDarkShapesBecomeOnePixelLines() {
        val lines = RasterLineExtraction.coverage(square(), size, size, LineExtractionParameters(noise = 0))
        assertEquals(1f, at(lines, 10, 20), 1e-4f)
        assertEquals(1f, at(lines, 29, 20), 1e-4f)
        assertEquals(0f, at(lines, 11, 20), 1e-4f)
        assertEquals(0f, at(lines, 20, 20), 1e-4f)
        assertEquals(0f, at(lines, 9, 20), 1e-4f)
        assertEquals(0f, at(lines, 3, 3), 1e-4f)
    }

    @Test fun thinStrokesStayLines() {
        val stroke = FloatArray(size * size) { if (it % size == 20) 0f else 1f }
        val lines = RasterLineExtraction.coverage(stroke, size, size, LineExtractionParameters(noise = 0))
        assertEquals(1f, at(lines, 20, 5), 1e-4f)
        assertEquals(0f, at(lines, 22, 5), 1e-4f)
    }

    @Test fun thresholdAndEdgeStrengthDecideWhatCounts() {
        val gray = FloatArray(size * size) { val x = it % size; val y = it / size; if (x in 10..29 && y in 10..29) .8f else 1f }
        assertEquals(0f, RasterLineExtraction.coverage(gray, size, size, LineExtractionParameters(noise = 0)).max(), 1e-4f)
        val strong = RasterLineExtraction.coverage(gray, size, size, LineExtractionParameters(edge = 100f, threshold = 0f, noise = 0))
        assertEquals(1f, at(strong, 10, 20), 1e-4f)
        val none = RasterLineExtraction.coverage(square(), size, size, LineExtractionParameters(threshold = 100f, noise = 0))
        assertEquals(0f, at(none, 10, 20), 1e-4f)
    }

    @Test fun widthThickensTheLines() {
        val lines = RasterLineExtraction.coverage(square(), size, size, LineExtractionParameters(width = 3f, noise = 0))
        assertEquals(1f, at(lines, 11, 20), 1e-4f)
        assertEquals(1f, at(lines, 9, 20), 1e-4f)
        assertEquals(0f, at(lines, 13, 20), 1e-4f)
    }

    @Test fun removeNoiseDropsSpecksButKeepsLines() {
        val dotted = square().also { it[5 * size + 5] = 0f }
        val kept = RasterLineExtraction.coverage(dotted, size, size, LineExtractionParameters(noise = 0))
        assertEquals(1f, at(kept, 5, 5), 1e-4f)
        val cleaned = RasterLineExtraction.coverage(dotted, size, size, LineExtractionParameters(noise = 3))
        assertEquals(0f, at(cleaned, 5, 5), 1e-4f)
        assertEquals(1f, at(cleaned, 10, 20), 1e-4f)
    }

    @Test fun blackFillFillsDarkAreas() {
        val lines = RasterLineExtraction.coverage(square(), size, size, LineExtractionParameters(blackFill = 50f, noise = 0))
        assertEquals(1f, at(lines, 20, 20), 1e-4f)
        assertEquals(0f, at(lines, 3, 3), 1e-4f)
    }

    @Test fun theFilterDrawsLinesOnTransparencyWithoutTileSeams() {
        // A square crossing the tile seam at x = 64 on an opaque white layer.
        val source = PixelTileSurface(128, 64, tileSize = 64).also { surface ->
            surface.beginWrite("fixture").run {
                for (y in 0 until 64) for (x in 0 until 128) setPixel(x, y, if (x in 50..79 && y in 20..40) 0xFF000000.toInt() else -1)
                commit().close()
            }
        }
        val result = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.ExtractLines(LineExtractionParameters())).snapshot()
        assertEquals(0xFF000000.toInt(), result.pixelAt(50, 30))
        assertEquals(0xFF000000.toInt(), result.pixelAt(79, 30))
        assertEquals(0, result.pixelAt(64, 30))
        assertEquals(0xFF000000.toInt(), result.pixelAt(64, 20))
        assertEquals(0xFF000000.toInt(), result.pixelAt(63, 20))
        assertEquals(0, result.pixelAt(10, 10))
    }

    @Test fun presetMapsToTheEffectAndRejectsBadSettings() {
        val preset = RasterFilterPreset(kind = RasterFilterPreset.EXTRACT_LINES_KIND, extractWidth = 3f, extractNoise = 99f, colorArgb = 0xFF112233.toInt())
        val effect = preset.effect() as RasterImageFilter.Effect.ExtractLines
        assertEquals(3f, effect.parameters.width)
        assertEquals(RasterLineExtraction.MAX_NOISE, effect.parameters.noise)
        assertEquals(0xFF112233.toInt(), effect.parameters.colorArgb)
        assertThrows(IllegalArgumentException::class.java) { LineExtractionParameters(width = 0f) }
    }
}

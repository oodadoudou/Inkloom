package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import app.inkloom.engine.v5.surface.PixelTileFormat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectLinesTest {
    private val w = 400
    private val h = 300

    @Test fun focusLinesRunFromOutsideThePageToTheInnerEllipse() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.FOCUS, count = 60, innerWidth = .5f, innerHeight = .4f, lengthJitter = .5f)
        val segments = EffectLines.segments(lines, w, h)
        assertEquals(60, segments.size)
        val corner = hypot(w / 2f, h / 2f)
        segments.forEach { s ->
            assertTrue(hypot(s.x0 - 200f, s.y0 - 150f) >= corner)
            val angle = atan2(s.y1 - 150f, s.x1 - 200f)
            val inner = EffectLines.ellipseRadius(100f, 60f, angle)
            assertTrue(hypot(s.x1 - 200f, s.y1 - 150f) >= inner - .01f)
            assertTrue(s.startWidth > 0f); assertEquals(0f, s.endWidth)
        }
    }

    @Test fun flashLinesBurstThickOutOfTheEllipse() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.FLASH, count = 40, innerWidth = .3f, innerHeight = .3f)
        EffectLines.segments(lines, w, h).forEach { s ->
            val angle = atan2(s.y0 - 150f, s.x0 - 200f)
            assertEquals(EffectLines.ellipseRadius(60f, 45f, angle), hypot(s.x0 - 200f, s.y0 - 150f), .01f)
            assertTrue(hypot(s.x1 - 200f, s.y1 - 150f) > hypot(s.x0 - 200f, s.y0 - 150f))
            assertTrue(s.startWidth > 0f); assertEquals(0f, s.endWidth)
        }
    }

    @Test fun speedLinesAreParallelAndPointedAtBothEnds() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.SPEED, count = 30, angleDegrees = 30f)
        val segments = EffectLines.segments(lines, w, h)
        assertEquals(60, segments.size)
        segments.forEach { s ->
            val angle = Math.toDegrees(atan2(s.y1 - s.y0, s.x1 - s.x0).toDouble())
            assertEquals(30.0, angle, .01)
        }
        segments.chunked(2).forEach { (a, b) -> assertEquals(0f, a.startWidth); assertEquals(0f, b.endWidth); assertEquals(a.endWidth, b.startWidth) }
    }

    @Test fun theSeedFixesTheLines() {
        val lines = LayerGenerator.EffectLines(count = 50, seed = 7)
        assertEquals(EffectLines.segments(lines, w, h), EffectLines.segments(lines, w, h))
        assertNotEquals(EffectLines.segments(lines, w, h), EffectLines.segments(lines.copy(seed = 8), w, h))
    }

    @Test fun renderedLayerLeavesTheCentreEmptyAndInksTheEdges() {
        val lines = LayerGenerator.EffectLines(count = 200, thickness = 10f, colorArgb = 0xFF2040A0)
        val pixels = GeneratedLayerRenderer.render(lines, w, h, 300f, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        assertEquals(0, pixels.pixelAt(200, 150))
        val inked = (0 until w).count { x -> (pixels.pixelAt(x, 2) ushr 24) > 0 }
        assertTrue(inked > w / 4)
        val solid = (0 until w).map { pixels.pixelAt(it, 2) }.first { it ushr 24 == 255 }
        assertEquals(0x2040A0, solid and 0xFFFFFF)
    }

    @Test fun coverageStaysInsideThePage() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.SPEED, count = 400, thickness = 60f, angleDegrees = 89.9f)
        val coverage = EffectLines.coverage(lines, 37, 23)
        assertEquals(37 * 23, coverage.size)
        assertTrue(coverage.any { it.toInt() != 0 })
        assertTrue(abs(EffectLines.ellipseRadius(0f, 5f, 1f)) == 0f)
    }

    @Test fun effectLinesSurviveSavingTheDocument() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.FLASH, centerX = .3f, count = 77, lengthJitter = .6f, thickness = 4f, seed = 42)
        val document = InkDocument(id = "doc", title = "Doc", pages = listOf(InkPage(layers = defaultInkLayers() + InkLayer(name = "Effect lines 1", generator = lines))))
        val restored = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(document))
        assertEquals(lines, restored.pages.single().layers.last().generator)
    }

    @Test fun groupingLeavesGapsBetweenBundlesOfLines() {
        val plain = LayerGenerator.EffectLines(EffectLineKind.FOCUS, count = 60)
        val grouped = plain.copy(grouping = 5, groupGap = 3)
        assertTrue(EffectLines.segments(grouped, w, h).size in 30..45)
        assertEquals(60, EffectLines.segments(plain, w, h).size)
    }

    @Test fun fillCenterPaintsInsideTheReferenceEllipseUnderTheLines() {
        val lines = LayerGenerator.EffectLines(EffectLineKind.FOCUS, count = 40, fillCenter = true, fillArgb = 0xFFFF0000, fillOpacity = 1f)
        val snapshot = GeneratedLayerRenderer.render(lines, w, h, 300f, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        val centre = snapshot.pixelAt(w / 2, h / 2)
        assertEquals(0xFFFF0000.toInt(), centre)
    }

    @Test fun aSubToolKeepsWhereTheLinesAre() {
        val placed = LayerGenerator.EffectLines(EffectLineKind.FOCUS, centerX = .3f, centerY = .7f, colorArgb = 0xFF336699)
        val dense = EffectLineSubTools.forKind(EffectLineKind.FOCUS).first { it.key == "dense" }.applied(placed)
        assertEquals(.3f to .7f, dense.centerX to dense.centerY)
        assertEquals(0xFF336699, dense.colorArgb)
        assertTrue(EffectLineSubTools.forKind(EffectLineKind.FOCUS).first { it.key == "dense" }.matches(dense))
    }
}

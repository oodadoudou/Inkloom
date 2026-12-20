package app.inkloom.engine.v5.raster

import app.inkloom.document.TextureComposite
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.TileWorkers
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicIntegerArray

/** Large dabs share their tiles between threads; the picture must not depend on that. */
class SharedTilePaintTest {
    @Test fun `every item is done once and a problem on any thread is reported`() {
        val counts = AtomicIntegerArray(200)
        TileWorkers.forEach((0 until 200).toList(), together = true) { counts.incrementAndGet(it) }
        assertTrue((0 until 200).all { counts.get(it) == 1 })
        assertThrows(IllegalStateException::class.java) {
            TileWorkers.forEach((0 until 50).toList(), together = true) { check(it != 31) }
        }
    }

    private val tip = BrushTipMask(32, 32, ByteArray(1024) { i -> (255 - ((i % 32 - 16) * (i % 32 - 16) + (i / 32 - 16) * (i / 32 - 16)) * .9f).toInt().coerceIn(0, 255).toByte() })
    private val texture = BrushTipMask(16, 16, ByteArray(256) { (it * 73 % 256).toByte() })

    private fun paint(definition: StampBrushDefinition, dual: List<StampBrushDefinition>, clip: DabClip?): IntArray {
        val surface = PixelTileSurface(900, 700)
        val session = StampPaintOp(surface, definition, secondaryDefinitions = dual, clip = clip)
            .begin(PaintOpContext(7L, surface.revision, "test")) as PublishablePaintOpSession
        for (step in 0L..2L) session.apply(PaintBatch(7L, step, List(4) { i ->
            val at = step * 4 + i
            StrokeSample(at, DocumentPoint(180f + at * 45f, 350f + at % 3 * 30f), at * 4_000_000L, .4f + at * .05f, 0f, 0f)
        }, null, false))
        session.finish(PaintBatch.empty(7L, 3L, true))
        session.publish().record.close()
        return surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, 900, 700))
    }

    @Test fun `a large brush paints the same on several threads as on one`() {
        val brush = StampBrushDefinition(diameterPixels = 300f, colorArgb = 0xff204060.toInt(), spacingRatio = .1f, tips = listOf(tip), flow = .6f,
            grain = texture, grainDensity = .7f, grainMovement = 1f, randomRotationRadians = 1f)
        val modes = listOf(TextureComposite.MULTIPLY, TextureComposite.SUBTRACT, TextureComposite.OUTLINE, TextureComposite.HEIGHT)
        for (mode in modes) for (perPlot in listOf(true, false)) for (dual in listOf(false, true)) {
            val definition = brush.copy(grainMode = mode, grainPerPlot = perPlot)
            val second = if (dual) listOf(brush.copy(diameterPixels = 220f, grainMode = mode, grainPerPlot = perPlot)) else emptyList()
            // A clip keeps everything on one thread; this one lets every pixel through.
            val alone = paint(definition, second, DabClip { _, _, _, _ -> 1f })
            assertTrue("the stroke paints", alone.count { it != 0 } > 50_000)
            assertArrayEquals("${TextureComposite.displayName(mode)} by each plot $perPlot dual $dual", alone, paint(definition, second, null))
        }
    }

    @Test fun `a pixel painted in full still takes the next colour`() {
        val surface = PixelTileSurface(400, 400)
        val session = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 200f, colorArgb = 0xff204060.toInt(), spacingRatio = .1f,
            tips = listOf(tip), hueJitterDegrees = 180f)).begin(PaintOpContext(7L, surface.revision, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(7L, 0L, List(2) { StrokeSample(it.toLong(), DocumentPoint(180f + it * 40f, 200f), it * 4_000_000L, 1f, 0f, 0f) }, null, false))
        session.finish(PaintBatch.empty(7L, 1L, true))
        session.publish().record.close()
        assertTrue((150..250).map { surface.pixelAt(it, 200) }.toSet().size > 1)
    }
}

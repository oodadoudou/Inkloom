package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Test

/** A CSP grey tip paints its black in the main colour and its white in the sub colour. */
class GreyTipColorTest {
    @Test fun `the tip's black half paints the main colour and its white half the sub colour`() {
        // Opaque everywhere; the left half black (share 0), the right half white (share 255).
        val share = BrushTipMask(16, 16, ByteArray(256) { i -> if (i % 16 < 8) 0 else 255.toByte() })
        val tip = BrushTipMask(16, 16, ByteArray(256) { 255.toByte() }, subShare = share)
        val surface = PixelTileSurface(64, 64)
        val op = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 32f, colorArgb = 0xff000000.toInt(),
            subColorArgb = 0xffffffff.toInt(), tips = listOf(tip)))
        val session = op.begin(PaintOpContext(1L, surface.revision, "grey tip")) as PublishablePaintOpSession
        session.apply(PaintBatch(1L, 0L, listOf(StrokeSample(0L, DocumentPoint(32f, 32f), 0L, 1f, 0f, 0f)), null, false))
        session.finish(PaintBatch.empty(1L, 1L, true))
        session.publish().record.close()
        assertEquals("black half in the main colour", 0xff000000.toInt(), surface.pixelAt(22, 32))
        assertEquals("white half in the sub colour", 0xffffffff.toInt(), surface.pixelAt(42, 32))
    }
}

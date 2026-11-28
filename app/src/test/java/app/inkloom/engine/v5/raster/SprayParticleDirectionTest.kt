package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** CSP's Direction of particle: Spray toward center turns each particle at the centre. */
class SprayParticleDirectionTest {
    /** A thin bar: its long axis is the particle's direction. */
    private val bar = BrushTipMask(16, 16, ByteArray(256) { i -> if (i / 16 in 7..8) 255.toByte() else 0 })

    private fun spray(towardCenter: Boolean): PixelTileSurface {
        val surface = PixelTileSurface(160, 160)
        val op = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 14f, colorArgb = 0xff000000.toInt(), tips = listOf(bar),
            scatterRadiusPixels = 60f, particlesPerPlot = 12, particlesTowardCenter = towardCenter, renderSeed = 5))
        val session = op.begin(PaintOpContext(1L, surface.revision, "spray")) as PublishablePaintOpSession
        session.apply(PaintBatch(1L, 0L, listOf(StrokeSample(0L, DocumentPoint(80f, 80f), 0L, 1f, 0f, 0f)), null, false))
        session.finish(PaintBatch.empty(1L, 1L, true))
        session.publish().record.close()
        return surface
    }

    /** How much painted pixels lie along the radius through their own spot (1) rather than across it (0). */
    private fun radialness(surface: PixelTileSurface): Float {
        var along = 0; var across = 0
        for (y in 1 until 159) for (x in 1 until 159) {
            if (surface.pixelAt(x, y) ushr 24 < 128) continue
            val angle = atan2(y - 80f, x - 80f)
            fun painted(d: Float) = surface.pixelAt((x + cos(angle) * d).toInt(), (y + sin(angle) * d).toInt()) ushr 24 >= 128
            fun paintedAcross(d: Float) = surface.pixelAt((x - sin(angle) * d).toInt(), (y + cos(angle) * d).toInt()) ushr 24 >= 128
            if (painted(4f) && painted(-4f)) along++
            if (paintedAcross(4f) && paintedAcross(-4f)) across++
        }
        return along.toFloat() / (along + across).coerceAtLeast(1)
    }

    @Test fun `spray toward center points the particles at the centre`() {
        val toward = radialness(spray(true))
        val none = radialness(spray(false))
        assertTrue("toward centre $toward vs none $none", toward > .75f && toward > none + .2f)
    }
}

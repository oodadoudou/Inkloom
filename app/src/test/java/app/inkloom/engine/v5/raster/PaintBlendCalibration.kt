package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface

/**
 * Prints the colour along a paint-blend stroke drawn across a red band, laid out like the sample
 * strokes the formulas are matched against: a 60 px red band ending at x 205, then a 30 px stroke
 * from x 86 to 527, read on white. The profiles go to the test's standard output.
 */
class PaintBlendCalibration {
    private val RED = 0xffff0000.toInt()
    private val BLUE = 0xff580bef.toInt()

    private fun stroke(surface: PixelTileSurface, op: PaintOp, from: Float, to: Float, transaction: Long) {
        val session = op.begin(PaintOpContext(transaction, surface.revision, "calibration")) as PublishablePaintOpSession
        val steps = ((to - from) / 2f).toInt()
        val samples = (0..steps).map { i -> StrokeSample(i.toLong(), DocumentPoint(from + (to - from) * i / steps, 40f), i * 4_000_000L, 1f, 0f, 0f) }
        session.apply(PaintBatch(transaction, 0L, samples, null, false))
        session.finish(PaintBatch.empty(transaction, 1L, true))
        session.publish().record.close()
    }

    fun profile(mix: WetMixSettings, hardness: Float = .85f, spacing: Float = .1f): List<Triple<Int, Int, Int>> {
        val surface = PixelTileSurface(600, 80)
        stroke(surface, DryInkPaintOp(surface, DryInkDefinition(60f, RED, minimumPressureScale = 1f)), 40f, 175f, 1L)
        stroke(surface, WetPaintOp(surface, WetPaintDefinition(diameterPixels = 30f, colorArgb = BLUE, hardness = hardness, charge = 1f,
            attack = 1f, spacingRatio = spacing, mixSettings = mix.copy(mixMode = ColorMixMode.PAINT_BLEND))), 86f, 527f, 2L)
        return (0 until 23).map { i ->
            val x = (12 + i * 23.2f).toInt()
            val p = surface.pixelAt(x, 40)
            val a = (p ushr 24) / 255f
            fun onWhite(c: Int) = (c + 255 * (1f - a)).toInt().coerceIn(0, 255)
            Triple(onWhite((p ushr 16) and 255), onWhite((p ushr 8) and 255), onWhite(p and 255))
        }
    }

    @org.junit.Test fun printProfiles() {
        listOf(
            "brush b50 p0" to WetMixSettings(blending = .5f, persistence = 0f, paintTool = app.inkloom.document.PaintTool.BRUSH),
            "brush b50 p50" to WetMixSettings(blending = .5f, persistence = .5f, paintTool = app.inkloom.document.PaintTool.BRUSH),
            "watercolor b30 w30 p50" to WetMixSettings(blending = .3f, water = .3f, persistence = .5f),
        ).forEach { (name, mix) ->
            println("== $name")
            profile(mix).forEachIndexed { i, c -> println("${(12 + i * 23.2f).toInt()}px $c") }
        }
    }
}

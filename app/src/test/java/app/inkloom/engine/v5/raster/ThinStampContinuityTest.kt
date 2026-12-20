package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.DabTransferMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertTrue
import org.junit.Test

class ThinStampContinuityTest {
    @Test fun subpixelSolidStrokeCannotDisappearBetweenPixelCenters() {
        for (diameter in listOf(.1f, .2f, .5f, 1f, 1.5f)) for (offset in listOf(0f, .2f, .5f, .8f)) for (slope in listOf(0f, .2f)) for (wet in listOf(false, true)) {
            val surface = PixelTileSurface(96, 48)
            val tips = listOf(BrushTipMask(1, 1, byteArrayOf(-1)))
            val op: PaintOp = if (wet) WetPaintOp(surface, WetPaintDefinition(diameter, 0xff000000.toInt(),
                tips = tips, charge = 1f, dilution = 0f, attack = 1f, pull = 0f, spacingRatio = .1f))
                else StampPaintOp(surface, StampBrushDefinition(diameterPixels = diameter,
                    colorArgb = 0xff000000.toInt(), tips = tips, spacingRatio = .1f))
            val session = op.begin(PaintOpContext(1, 0, "thin")) as PublishablePaintOpSession
            val samples = listOf(StrokeSample(1, DocumentPoint(8f, 20f + offset), 1, 1f, 0f, 0f),
                StrokeSample(2, DocumentPoint(88f, 20f + offset + 80f * slope), 2, 1f, 0f, 0f))
            session.apply(PaintBatch(1, 0, samples, null, false))
            session.finish(PaintBatch.empty(1, 1, true))
            session.publish().record.close()
            for (x in 10..86) assertTrue("Missing thin ink: diameter=$diameter offset=$offset x=$x",
                ((18 + ((x - 8) * slope).toInt())..(23 + ((x - 8) * slope).toInt())).any { y -> surface.pixelAt(x, y) ushr 24 > 0 })
        }
    }

    @Test fun aVerySmallThicknessFlattensATipToOnePixelAndNotToNothing() {
        for (size in listOf(2f, 12f)) for (vertical in listOf(true, false)) {
            val surface = PixelTileSurface(96, 48)
            val session = StampPaintOp(surface, StampBrushDefinition(diameterPixels = size, colorArgb = 0xff000000.toInt(),
                tips = listOf(BrushTipMask(1, 1, byteArrayOf(-1))), spacingRatio = .5f, roundness = .01f, thicknessVertical = vertical,
                antiAlias = app.inkloom.document.BrushAntiAlias.STRONG)).begin(PaintOpContext(1, 0, "flat")) as PublishablePaintOpSession
            session.apply(PaintBatch(1, 0, listOf(StrokeSample(1, DocumentPoint(40.5f, 20.5f), 1, 1f, 0f, 0f)), null, false))
            session.finish(PaintBatch.empty(1, 1, true))
            session.publish().record.close()
            assertTrue("size=$size vertical=$vertical", surface.pixelAt(40, 20) ushr 24 > 60)
            val (x, y) = if (vertical) 40 to 23 else 43 to 20
            assertTrue("still flat", surface.pixelAt(x, y) ushr 24 == 0)
        }
    }

    @Test fun faintSubpixelWetInkUnderGrainStaysVisible() {
        // A low-pressure liner: a 0.09 px wet tip, glaze-weak deposits and a grain that lets
        // through an eighth of the ink. Each pixel holds well under half an alpha level, and
        // rounding that to zero cut the line into dashes.
        for (offset in listOf(0f, .25f, .5f)) {
            val surface = PixelTileSurface(96, 48)
            val op = WetPaintOp(surface, WetPaintDefinition(.5f, 0xff000000.toInt(), hardness = 1f,
                tips = listOf(BrushTipMask(1, 1, byteArrayOf(-1))), grain = BrushTipMask(1, 1, byteArrayOf(32)),
                grainDensity = 1f, charge = .15f, dilution = 0f, attack = .7f, pull = .5f, spacingRatio = .01f,
                transferMode = DabTransferMode.INTENSE_BLENDING))
            val session = op.begin(PaintOpContext(1, 0, "faint")) as PublishablePaintOpSession
            val samples = listOf(StrokeSample(1, DocumentPoint(8f, 20f + offset), 1, 1f, 0f, 0f, sizeScale = .18f, opacityScale = .77f),
                StrokeSample(2, DocumentPoint(88f, 20f + offset), 2, 1f, 0f, 0f, sizeScale = .18f, opacityScale = .77f))
            session.apply(PaintBatch(1, 0, samples, null, false))
            session.finish(PaintBatch.empty(1, 1, true))
            session.publish().record.close()
            val missing = (10..86).filter { x -> (18..23).none { y -> surface.pixelAt(x, y) ushr 24 > 0 } }
            assertTrue("Faint wet ink vanished: offset=$offset columns=$missing", missing.isEmpty())
        }
    }
}

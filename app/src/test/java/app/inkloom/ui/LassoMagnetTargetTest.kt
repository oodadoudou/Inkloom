package app.inkloom.ui

import app.inkloom.document.LineArtMagnet
import app.inkloom.settings.LassoMagnetTarget
import app.inkloom.settings.StrokeInputTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoMagnetTargetTest {
    /** A 100 × 100 page with one line across it at y = 0.505. */
    private val magnet = LineArtMagnet(100, 100, ByteArray(100 * 100) { if (it / 100 == 50) 255.toByte() else 0 })

    private fun pen(target: LassoMagnetTarget) = PenStrokeInput(StrokeInputTool.LASSO).apply {
        begin(1000f, 1f, magnet = LassoMagnetSnap(magnet, 50f, target))
    }

    @Test fun polylineSnapsTheJoinBetweenContactsButNotTheDrawnLine() {
        val pen = pen(LassoMagnetTarget.POLYLINE)
        val join = pen.join(.1f, .48f, .9f, .48f)
        assertTrue(join.isNotEmpty())
        join.forEach { (_, y) -> assertEquals(.505f, y, 1e-4f) }
        assertEquals(.48f, pen.steady(.3f, .48f).second, 1e-6f)
    }

    @Test fun freehandSnapsTheDrawnLineAndLeavesJoinsStraight() {
        val pen = pen(LassoMagnetTarget.FREEHAND)
        assertTrue(pen.join(.1f, .48f, .9f, .48f).isEmpty())
        assertEquals(.505f, pen.steady(.3f, .48f).second, 1e-4f)
    }
}

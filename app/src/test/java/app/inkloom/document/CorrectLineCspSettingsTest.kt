package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.pixels
import app.inkloom.document.VectorEditFixtures.width
import app.inkloom.settings.LineWidthProcess
import app.inkloom.settings.PinchEnds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CorrectLineCspSettingsTest {
    @Test fun pinchWithOneEndFixedKeepsTheFarEndAndMovesTheNearOne() {
        val line = VectorLayerContent(listOf(dense(20f, 50f, 180f, 50f)))
        val pulled = VectorLineShape.pinch(line, frame, path(60f, 50f, 60f, 80f), 6f, .5f,
            VectorLineShape.PinchSettings(area = 200f, ends = PinchEnds.FIX_ONE)).strokes.single()
        assertEquals("the far end stays", 50f, pixels(pulled).last().second, .01f)
        assertTrue("the near end follows", pixels(pulled).first().second > 51f)
    }

    @Test fun connectLeavesLinesOfAnotherColourUnlessAskedAndObeysTheLevel() {
        val a = dense(20f, 50f, 90f, 50f, id = "a")
        val b = dense(110f, 50f, 180f, 50f, id = "b").copy(colorArgb = 0xFFFF0000.toInt())
        val content = VectorLayerContent(listOf(a, b))
        val bridge = path(88f, 50f, 112f, 50f)
        assertEquals(2, VectorLineJoin.connect(content, frame, bridge, 6f, different = false).strokes.size)
        assertEquals(1, VectorLineJoin.connect(content, frame, bridge, 6f, different = true).strokes.size)
        assertEquals("ends 20 px apart are beyond a level of 10", 2, VectorLineJoin.connect(content, frame, bridge, 6f, maxGap = 10f).strokes.size)
    }

    @Test fun thickenAddsTheSetWidthWhereTheBrushPasses() {
        val stroke = dense(20f, 50f, 180f, 50f)
        val values = VectorLineWidthEdit.WidthValues(add = 3f, subtract = 1f, multiply = 1.1f, divide = .9f, constant = 5f, addPoints = false)
        val thick = VectorLineWidthEdit.process(stroke, frame, path(95f, 50f, 105f, 50f), 8f, LineWidthProcess.THICKEN, 0f, 0f, false, values)
        val at = pixels(thick).indexOfFirst { abs(it.first - 100f) < .5f }
        assertEquals(width(stroke, at) + 3f, width(thick, at), .05f)
    }

    @Test fun deleteShortLinesUsesItsOwnLength() {
        val tiny = dense(100f, 50f, 104f, 50f, step = 1f)
        val longer = dense(100f, 70f, 108f, 70f, step = 1f)
        val options = app.inkloom.settings.VectorEditOptions(simplifyDeleteShort = true, deleteShortLength = 5f)
        val gesture = VectorCorrectionGesture(path(95f, 50f, 112f, 50f, 112f, 70f, 95f, 70f), 2f, 6f, .5f, 4f, 1f, options)
        val kept = VectorCorrection.apply(VectorLayerContent(listOf(tiny, longer)), frame, CorrectLineMode.SIMPLIFY, gesture)
        assertEquals(listOf(longer.id), kept.strokes.map { it.id })
    }
}

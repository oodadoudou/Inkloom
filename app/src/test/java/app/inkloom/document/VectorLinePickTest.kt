package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorLinePickTest {
    private val thin = dense(10f, 40f, 190f, 40f, diameter = 1f, id = "thin")
    private val thick = dense(10f, 60f, 190f, 60f, diameter = 8f, id = "thick")
    private val content = VectorLayerContent(listOf(thin, thick))

    @Test fun aTapOnALinePicksIt() {
        assertEquals("thin", VectorLinePick.hit(content, frame, 50f, 41f, slop = 2f))
        assertEquals("thick", VectorLinePick.hit(content, frame, 50f, 66f, slop = 2f))
    }

    @Test fun theDrawnWidthCounts() {
        // 8 px from the thick line's centre is inside its 16 px width; the thin line is 12 px away.
        assertEquals("thick", VectorLinePick.hit(content, frame, 50f, 52f, slop = 1f))
    }

    @Test fun aTapAwayFromLinesPicksNothing() {
        assertNull(VectorLinePick.hit(content, frame, 50f, 10f, slop = 3f))
        assertNull(VectorLinePick.hit(VectorLayerContent(), frame, 50f, 40f, slop = 3f))
    }

    @Test fun theUpperLineWinsATie() {
        val upper = thin.copy(id = "upper")
        assertEquals("upper", VectorLinePick.hit(VectorLayerContent(listOf(thin, upper)), frame, 50f, 40f, slop = 2f))
    }

    @Test fun addingTogglesAndATapElsewhereClears() {
        assertEquals(setOf("a"), VectorLinePick.toggled(setOf("b"), "a", adding = false))
        assertEquals(setOf("a", "b"), VectorLinePick.toggled(setOf("b"), "a", adding = true))
        assertEquals(setOf("b"), VectorLinePick.toggled(setOf("a", "b"), "a", adding = true))
        assertEquals(emptySet<String>(), VectorLinePick.toggled(setOf("a"), null, adding = false))
        assertEquals(setOf("a"), VectorLinePick.toggled(setOf("a"), null, adding = true))
    }

    @Test fun editsChangeOnlyThePickedLines() {
        val picked = setOf("thick")
        val recolored = VectorLinePick.recolored(content, picked, 0xFFFF0000.toInt())
        assertSame(thin, recolored.strokes[0])
        assertEquals(0xFFFF0000.toInt(), recolored.strokes[1].colorArgb)
        val resized = VectorLinePick.resized(content, picked, 3f)
        assertEquals(3f, resized.strokes[1].diameter)
        assertEquals(3f, VectorLinePick.width(resized, picked))
        assertNull(VectorLinePick.width(content, setOf("thin", "thick")))
        val style = VectorPenStyle(.5f, .2f, .7f)
        val restyled = VectorLinePick.restyled(content, picked, style)
        assertEquals(style, VectorPenStyle.of(restyled.strokes[1]))
        assertEquals(listOf("thin"), VectorLinePick.deleted(content, picked).strokes.map { it.id })
        assertSame(content, VectorLinePick.deleted(content, setOf("missing")))
        assertSame(content, VectorLinePick.recolored(content, picked, thick.colorArgb))
    }

    @Test fun handlesAreTheControlPoints() {
        val handles = VectorLinePick.handles(content, frame, setOf("thin"))
        assertEquals(2, handles.size)
        assertEquals(10f, handles.first().first, .01f)
        assertEquals(190f, handles.last().first, .01f)
        assertTrue(VectorLinePick.handles(content, frame, emptySet()).isEmpty())
    }
}

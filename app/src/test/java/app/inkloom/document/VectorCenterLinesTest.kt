package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorCenterLinesTest {
    /** Pixels reachable from (x, y) through unset pixels, moving to any of the 8 neighbours. */
    private fun flood(mask: BooleanArray, x: Int, y: Int): BooleanArray {
        val w = frame.width; val h = frame.height
        val reached = BooleanArray(mask.size)
        val queue = ArrayDeque<Int>().apply { add(y * w + x) }
        reached[y * w + x] = true
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            for (dy in -1..1) for (dx in -1..1) {
                val nx = i % w + dx; val ny = i / w + dy
                if (nx !in 0 until w || ny !in 0 until h) continue
                val j = ny * w + nx
                if (!reached[j] && !mask[j]) { reached[j] = true; queue.add(j) }
            }
        }
        return reached
    }

    @Test fun plottedSegmentsStepOnlyToEdgeNeighbours() {
        val mask = BooleanArray(frame.width * frame.height)
        VectorCenterLines.plot(mask, frame.width, frame.height, 10.5f, 10.5f, 60.3f, 47.9f)
        val set = mask.indices.filter { mask[it] }
        set.forEach { i ->
            val x = i % frame.width; val y = i / frame.width
            if (x == 10 && y == 10) return@forEach
            val edgeNeighbour = listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).any { (nx, ny) -> mask[ny * frame.width + nx] }
            assertTrue("pixel $x,$y joins the line by an edge", edgeNeighbour)
        }
        assertTrue(mask[47 * frame.width + 60])
    }

    @Test fun aDiagonalCentreLineBlocksAnEightWayFill() {
        val diagonal = VectorLayerContent(listOf(dense(0f, 0f, 199.9f, 99.9f)))
        val mask = VectorCenterLines.mask(listOf(diagonal), frame, closeGap = 0f)
        assertFalse("the fill stays on its side", flood(mask, 150, 10)[50 * frame.width + 10])
    }

    @Test fun linesThatVisiblyMeetAreBridgedAtTheirCentres() {
        // Four 8 px wide sides whose centre lines stop 3 px short of each other: closed as drawn.
        val square = VectorLayerContent(listOf(
            dense(40f, 20f, 117f, 20f, diameter = 4f), dense(120f, 23f, 120f, 77f, diameter = 4f),
            dense(117f, 80f, 43f, 80f, diameter = 4f), dense(40f, 77f, 40f, 23f, diameter = 4f),
        ))
        val closed = VectorCenterLines.mask(listOf(square), frame, closeGap = 0f)
        assertFalse("the inside does not leak out", flood(closed, 80, 50)[5 * frame.width + 5])
        assertEquals(8, VectorCenterLines.bridges(square.strokes.map { PixelLine(it, frame) }, 0f).size)
        // Thin sides do not reach each other, so the gaps stay open.
        val thin = VectorLayerContent(square.strokes.map { it.copy(diameter = .5f) })
        assertTrue("thin sides leave gaps", flood(VectorCenterLines.mask(listOf(thin), frame, closeGap = 0f), 80, 50)[5 * frame.width + 5])
        assertFalse("close gap bridges them", flood(VectorCenterLines.mask(listOf(thin), frame, closeGap = 6f), 80, 50)[5 * frame.width + 5])
    }

    @Test fun theFillReachesTheCentreOfTheInk() {
        val wide = VectorLayerContent(listOf(dense(100f, 0f, 100f, 99f, diameter = 10f)))
        val reached = flood(VectorCenterLines.mask(listOf(wide), frame, closeGap = 0f), 20, 50)
        assertTrue("one pixel short of the centre is filled, under the ink", reached[50 * frame.width + 99])
        assertFalse(reached[50 * frame.width + 100])
    }

    @Test fun aLoopDrawnAsOneLineClosesOnItself() {
        val loop = VectorLayerContent(listOf(VectorEditFixtures.line(30f, 30f, 90f, 30f, 90f, 80f, 30f, 80f, 30f, 34f, diameter = 4f)))
        assertFalse(flood(VectorCenterLines.mask(listOf(loop), frame, closeGap = 0f), 60, 55)[5 * frame.width + 5])
    }
}

package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObjectSnapTest {
    private val other = SnapBox(100f, 100f, 200f, 150f)

    @Test
    fun aDraggedObjectSnapsItsEdgeToANearbyObjectAndShowsTheLine() {
        val result = ObjectSnap.snap(SnapBox(205f, 300f, 255f, 340f), listOf(other), null, threshold = 8f)
        assertEquals(-5f, result.dx, .001f)
        assertEquals(200f, result.guideX!!, .001f)
        assertNull(result.guideY)
    }

    @Test
    fun anObjectFarFromEverythingStaysWhereItWasDropped() {
        val result = ObjectSnap.snap(SnapBox(400f, 400f, 450f, 450f), listOf(other), SnapBox(0f, 0f, 1000f, 1000f), threshold = 8f)
        assertEquals(SnapResult(), result)
    }
}

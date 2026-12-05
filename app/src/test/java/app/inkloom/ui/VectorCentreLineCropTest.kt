package app.inkloom.ui

import app.inkloom.document.PageCrop
import app.inkloom.document.VectorStroke
import org.junit.Assert.assertEquals
import org.junit.Test

class VectorCentreLineCropTest {
    // A line from (.6, .2) to (.8, .4) of the whole page, as x, y, pressure triples.
    private val line = VectorStroke(points = listOf(.6f, .2f, 1f, .8f, .4f, 1f), colorArgb = -16777216, diameter = 4f)

    @Test fun alignToVectorCentreLineUsesTheLinesWhereTheyAre() {
        val box = vectorCentreBox(listOf(line))!!
        assertEquals(.6f, box.left, 1e-6f); assertEquals(.2f, box.top, 1e-6f)
        assertEquals(.8f, box.right, 1e-6f); assertEquals(.4f, box.bottom, 1e-6f)
    }

    @Test fun theMagneticLassoSnapsToVectorLinesWhereTheyShowOnACroppedPage() {
        val path = LassoMagnets.visiblePaths(listOf(line), PageCrop(left = .5f)).single()
        assertEquals(.2f, path[0], 1e-5f); assertEquals(.2f, path[1], 1e-5f)
        assertEquals(.6f, path[2], 1e-5f); assertEquals(.4f, path[3], 1e-5f)
    }
}

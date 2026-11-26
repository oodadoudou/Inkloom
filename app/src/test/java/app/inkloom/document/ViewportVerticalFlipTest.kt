package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewportVerticalFlipTest {
    private val width = 800f
    private val height = 600f

    @Test fun aVerticallyFlippedViewShowsThePageTopAtTheBottom() {
        val plain = ViewportTransform.pageToView(100f, 100f, width, height, ViewportState(1f, 0f, 0f))
        val flipped = ViewportTransform.pageToView(100f, 100f, width, height, ViewportState(1f, 0f, 0f, flippedVertically = true))
        assertEquals(plain.first, flipped.first, .001f)
        assertEquals(500f, flipped.second, .001f)
    }

    @Test fun bothFlipsTogetherTurnThePageHalfWayRound() {
        val both = ViewportTransform.pageToView(100f, 100f, width, height, ViewportState(1f, 0f, 0f, mirrored = true, flippedVertically = true))
        val turned = ViewportTransform.pageToView(100f, 100f, width, height, ViewportState(1f, 0f, 0f, 180f))
        assertEquals(turned.first, both.first, .01f)
        assertEquals(turned.second, both.second, .01f)
    }

    @Test fun mappingRoundTripsWithEveryFlipZoomPanAndRotation() {
        listOf(false, true).forEach { mirror -> listOf(false, true).forEach { flip ->
            listOf(0f, 37f, -135f).forEach { rotation ->
                val viewport = ViewportState(2.25f, 84f, -57f, rotation, mirror, flip)
                listOf(0f to 0f, 123.5f to 456.25f, width to height).forEach { (x, y) ->
                    val view = ViewportTransform.pageToView(x, y, width, height, viewport)
                    val back = ViewportTransform.viewToPage(view.first, view.second, width, height, viewport)
                    assertEquals("x mirror=$mirror flip=$flip rotation=$rotation", x, back.first, .01f)
                    assertEquals("y mirror=$mirror flip=$flip rotation=$rotation", y, back.second, .01f)
                }
            }
        } }
    }

    @Test fun sanitizingPanningAndZoomingKeepTheFlip() {
        val viewport = ViewportState(1f, 0f, 0f, 0f, flippedVertically = true)
        assertTrue(ViewportTransform.sanitize(viewport).flippedVertically)
        assertTrue(ViewportTransform.panByScreen(viewport, 10f, 5f).flippedVertically)
        assertTrue(ViewportTransform.zoomAroundScreen(viewport, 2f, 10f, 10f).flippedVertically)
        assertTrue(ViewportTransform.zoomAround(viewport, 2f, 10f, 10f).flippedVertically)
    }
}

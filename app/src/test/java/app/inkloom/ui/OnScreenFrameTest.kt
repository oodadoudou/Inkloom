package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class OnScreenFrameTest {
    @Test fun `the on-screen area is the shown page width at the chosen aspect, centred down the window`() {
        val frame = onScreenFrame(100f, 460f, 1000f, 9f, 16f)
        assertEquals(listOf(100f, 180f, 460f, 820f), frame.toList())
    }
}

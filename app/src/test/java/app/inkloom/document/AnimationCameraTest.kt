package app.inkloom.document

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationCameraTest {
    @Test fun atRestTheCameraShowsTheWholePage() {
        assertTrue(CameraFraming.outputFromPage(CameraPose.IDENTITY, 200f, 100f).isIdentity)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f), CameraFraming.frameCorners(CameraPose.IDENTITY, 200f, 100f), 1e-5f)
    }

    @Test fun zoomingInFramesASmallerPartAroundTheCentre() {
        val pose = CameraPose(centerX = .25f, centerY = .5f, zoom = 2f)
        val map = CameraFraming.outputFromPage(pose, 200f, 100f)
        // The camera centre lands in the middle of the output, and distances double.
        assertEquals(100f, map.mapX(50f, 50f), 1e-4f); assertEquals(50f, map.mapY(50f, 50f), 1e-4f)
        assertEquals(120f, map.mapX(60f, 50f), 1e-4f)
        assertArrayEquals(floatArrayOf(0f, .25f, .5f, .25f, .5f, .75f, 0f, .75f), CameraFraming.frameCorners(pose, 200f, 100f), 1e-5f)
    }

    @Test fun aTurnedCameraTurnsItsFrameAndTheOutputTheOtherWay() {
        val pose = CameraPose(rotation = 90f)
        val corners = CameraFraming.frameCorners(pose, 100f, 100f)
        // A quarter turn clockwise: the frame's top left corner sits at the page's top right.
        assertEquals(1f, corners[0], 1e-5f); assertEquals(0f, corners[1], 1e-5f)
        val map = CameraFraming.outputFromPage(pose, 100f, 100f)
        // What was at the right of the centre shows above it.
        assertEquals(50f, map.mapX(60f, 50f), 1e-4f); assertEquals(40f, map.mapY(60f, 50f), 1e-4f)
    }

    @Test fun cameraKeysInterpolateAndEditsDropAnEmptyTrack() {
        val track = CameraTrack(listOf(CameraKey(0), CameraKey(4, centerX = .7f, zoom = 3f, ease = KeyEase.EASE)))
        val half = track.at(2)
        assertEquals(.6f, half.centerX, 1e-5f); assertEquals(2f, half.zoom, 1e-5f)
        assertEquals(CameraPose(.7f, .5f, 3f, 0f), track.at(9))
        val page = CameraFraming.setPose(InkPage(), 6, CameraPose(zoom = 2f))
        assertEquals(listOf(6), page.camera!!.keys.map { it.frame })
        assertNull(CameraFraming.update(page) { it.without(6) }.camera)
        val state = AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, 0)
        assertEquals(2f, state.camera!!.zoom, 0f)
        assertEquals("a camera alone makes a clip of its keys", 7, AnimationClock.length(page, AnimationClock.WHOLE_PAGE))
    }
}

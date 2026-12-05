package app.inkloom.document

import app.inkloom.settings.CommandCatalog
import app.inkloom.ui.AnimationKeyCommands
import app.inkloom.ui.FrameHandleDrag
import app.inkloom.ui.KeyframeCanvasMath
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframesAsCspTest {
    @Test fun holdKeepsTheValueUntilTheNextKey() {
        val motion = LayerMotion(listOf(MotionKey(0, x = 0f, ease = KeyEase.HOLD), MotionKey(10, x = 100f)))
        assertEquals(0f, motion.at(9).x, 0f)
        assertEquals(100f, motion.at(10).x, 0f)
        val linear = LayerMotion(listOf(MotionKey(0, x = 0f), MotionKey(10, x = 100f)))
        assertEquals(50f, linear.at(5).x, .01f)
    }

    @Test fun theCentreOfRotationIsWhereTheLayerTurnsAbout() {
        // A quarter turn about the page's top left moves the page centre; about the centre it stays.
        val aboutCorner = LayerPose(rotation = 90f, pivotX = 0f, pivotY = 0f).matrix(1f, 50f, 50f)
        val aboutCentre = LayerPose(rotation = 90f).matrix(1f, 50f, 50f)
        assertEquals(50f, aboutCentre.mapX(50f, 50f), .01f)
        assertTrue(kotlin.math.abs(aboutCorner.mapX(50f, 50f) - 50f) > 10f)
    }

    @Test fun keyframesTurnedOffKeepTheirKeysButNothingMoves() {
        val motion = LayerMotion(listOf(MotionKey(0, x = 40f)), enabled = false)
        assertEquals(LayerPose.IDENTITY, motion.at(0))
        assertEquals(1, motion.keys.size)
    }

    @Test fun olderKeysReadWithTheCentreAsPivotAndTheirInterpolation() {
        val key = Json.decodeFromString(MotionKey.serializer(), """{"frame":3,"x":5.0,"ease":"EASE"}""")
        assertEquals(.5f, key.pivotX, 0f); assertEquals(KeyEase.EASE, key.ease)
        assertTrue(Json.decodeFromString(LayerMotion.serializer(), """{"keys":[]}""").enabled)
    }

    @Test fun theObjectToolsFrameMovesScalesAndTurnsTheKey() {
        val moved = KeyframeCanvasMath.posed(LayerPose(), FrameHandleDrag.Change(20f, -10f, 1f, 0f), unit = 2f)
        assertEquals(10f, moved.x, 0f); assertEquals(-5f, moved.y, 0f)
        assertEquals(2f, KeyframeCanvasMath.posed(LayerPose(), FrameHandleDrag.Change(0f, 0f, 2f, 0f), 1f).scale, 0f)
        // A camera frame made bigger shows more: it zooms out.
        assertEquals(.5f, KeyframeCanvasMath.cameraPosed(CameraPose(), FrameHandleDrag.Change(0f, 0f, 2f, 0f), 100, 100).zoom, .001f)
        val frame = KeyframeCanvasMath.cameraFrame(CameraPose(zoom = 2f), 100, 100)
        assertEquals(25f, frame.halfWidth, 0f)
    }

    @Test fun editTrackCommandsKeyTheSelectedLayerAtTheCurrentFrame() {
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A")), transport = AnimationTransport(frame = 0))
        val keyed = AnimationKeyCommands.run(page, "a", CommandCatalog.ANIMATION_ADD_KEYFRAME)
        assertEquals(listOf(0), keyed.layers.single().motion!!.keys.map { it.frame })
        val held = AnimationKeyCommands.run(keyed, "a", CommandCatalog.ANIMATION_KEY_HOLD)
        assertEquals(KeyEase.HOLD, held.layers.single().motion!!.keys.single().ease)
        val off = AnimationKeyCommands.run(held, "a", CommandCatalog.ANIMATION_ENABLE_KEYFRAMES)
        assertTrue(!off.layers.single().motion!!.enabled)
    }

    @Test fun addKeyframeWithTheLayersKeyframesOffChangesNothing() {
        // A key at frame 0 moved 40 px; keyframes then turned off. An auto action's Add keyframe at frame 5 must not key the layer back to rest.
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A", motion = LayerMotion(listOf(MotionKey(0, x = 40f)), enabled = false))),
            transport = AnimationTransport(frame = 5))
        assertEquals(page, AnimationKeyCommands.run(page, "a", CommandCatalog.ANIMATION_ADD_KEYFRAME))
        assertEquals(page, AnimationKeyCommands.run(page, "a", CommandCatalog.ANIMATION_DELETE_KEYFRAME))
    }
}

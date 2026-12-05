package app.inkloom.document

import app.inkloom.ui.AnimationKeyCommands
import app.inkloom.ui.KeyframeCanvasMath
import app.inkloom.ui.KeyframeGraphCurves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationLeftoversTest {
    private fun animationPage(): InkPage {
        val folder = InkLayer(id = "f", name = "F", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = listOf(AnimationCel("a", 2), AnimationCel("b", 3)), current = "a"))
        return InkPage(layers = listOf(folder, InkLayer(id = "a", name = "1", parentId = "f"), InkLayer(id = "b", name = "2", parentId = "f")))
    }

    @Test fun deletingACelLayerLeavesItsFramesEmptyAndUndoBringsThemBack() {
        val page = animationPage()
        val edit = LayerTreeEdit.create(page, LayerTreeAction.DELETE, "a")
        val deleted = checkNotNull(edit.apply(page, false))
        val cels = deleted.layers.first { it.id == "f" }.animation!!.cels
        assertEquals(listOf(AnimationCel.EMPTY to 2, "b" to 3), cels.map { it.layerId to it.frames })
        val undone = checkNotNull(edit.apply(deleted, true))
        assertEquals(listOf("a", "b"), undone.layers.first { it.id == "f" }.animation!!.cels.map { it.layerId })
    }

    @Test fun withThePreferenceOffADeletedCelStaysOnTheTrack() {
        val page = animationPage()
        val deleted = checkNotNull(LayerTreeEdit.create(page, LayerTreeAction.DELETE, "a", removeCels = false).apply(page, false))
        assertEquals(listOf("a", "b"), deleted.layers.first { it.id == "f" }.animation!!.cels.map { it.layerId })
    }

    @Test fun movingACelOutOfItsFolderTakesItOffTheTrack() {
        val page = animationPage().let { it.copy(layers = it.layers + InkLayer(id = "x", name = "X")) }
        val edit = LayerOrderEdit.create(page, "b", setOf("b"), LayerDrop("x", LayerDropPosition.ABOVE), removeCels = true)
        val moved = checkNotNull(edit.apply(page, false))
        assertEquals(listOf("a", AnimationCel.EMPTY), moved.layers.first { it.id == "f" }.animation!!.cels.map { it.layerId })
        val undone = checkNotNull(edit.apply(moved, true))
        assertEquals(listOf("a", "b"), undone.layers.first { it.id == "f" }.animation!!.cels.map { it.layerId })
    }

    @Test fun trackLabelsFollowInsertedAndDeletedFrames() {
        val page = AnimationLabels.createTrackLabel(AnimationLabels.createTrackLabel(animationPage(), "f", 1, "A"), "f", 3, "B")
        val inserted = Timesheet.insertFrame(page, "f", 0, labels = true)
        assertEquals(listOf(2, 4), inserted.layers.first { it.id == "f" }.animation!!.labels.map { it.frame })
        val deleted = Timesheet.deleteFrame(page, "f", 1, labels = true)
        assertEquals(listOf("B" to 2), deleted.layers.first { it.id == "f" }.animation!!.labels.map { it.text to it.frame })
        val unlinked = Timesheet.insertFrame(page, "f", 0)
        assertEquals(listOf(1, 3), unlinked.layers.first { it.id == "f" }.animation!!.labels.map { it.frame })
    }

    @Test fun aMovedBlockTakesItsLabelsAlong() {
        val page = AnimationLabels.createTrackLabel(animationPage(), "f", 0, "A")
        val moved = AnimationTrack.move(page, "f", 0, 6, labels = true)
        assertEquals(listOf(6), moved.layers.first { it.id == "f" }.animation!!.labels.map { it.frame })
    }

    @Test fun inbetweenMarksShowAsCirclesOnTheirFrame() {
        val page = AnimationLabels.createInbetween(animationPage(), "f", 2, TrackLabelKind.INBETWEEN_FILLED)
        assertEquals("●", page.layers.first { it.id == "f" }.animation!!.labels.single().shown)
    }

    @Test fun celsPastTheEndExtendTheTimelineWhenAsked() {
        val before = animationPage().copy(timeline = PageTimeline(frames = 5))
        val after = AnimationTrack.move(before, "f", 1, 8)
        assertEquals(11, AnimationClipLength.extended(before, after, on = true).timeline!!.frames)
        assertEquals(5, AnimationClipLength.extended(before, after, on = false).timeline!!.frames)
    }

    @Test fun theLightTableSubColourTakesTheLightParts() {
        val tint = AnimationColorMode.MONOCHROME.tint(0xFF3366CCL, 0xFFFFEEDDL)!!
        assertEquals(0xFFFFEEDDL, tint.lightArgb)
    }

    @Test fun bezierHandlesShapeTheCurveBetweenKeys() {
        val slowStart = LayerMotion(listOf(MotionKey(0, x = 0f, curve = listOf(.9f, 0f, 1f, .1f)), MotionKey(10, x = 100f)))
        assertTrue(slowStart.at(5).x < 20f)
        val handles = KeyframeGraphCurves.handles(listOf(0 to 0f, 10 to 100f), mapOf(0 to listOf(.25f, 0f, .75f, 1f)), 0)!!
        assertEquals(2.5f to 0f, handles[0])
        val moved = KeyframeGraphCurves.moved(listOf(0 to 0f, 10 to 100f), mapOf(0 to listOf(.25f, 0f, .75f, 1f)), 0, 0, 5f, 50f)!!
        assertEquals(listOf(.5f, .5f, .75f, 1f), moved)
    }

    @Test fun previousAndNextKeyframeAndPasteAKey() {
        val page = InkPage(layers = listOf(InkLayer(id = "a", name = "A", motion = LayerMotion(listOf(MotionKey(2), MotionKey(7))))),
            transport = AnimationTransport(frame = 4))
        assertEquals(7, AnimationKeyCommands.keyframeStep(page, "a", 1))
        assertEquals(2, AnimationKeyCommands.keyframeStep(page, "a", -1))
        assertNull(AnimationKeyCommands.keyframeStep(page.copy(transport = AnimationTransport(frame = 7)), "a", 1))
        val pasted = AnimationKeyCommands.paste(page, "a", 4, MotionKey(2, x = 30f))
        assertEquals(30f, pasted.layers.single().motion!!.keyAt(4)!!.pose.x, 0f)
    }

    @Test fun theKeyframeFrameFramesTheLayersDrawing() {
        val frame = KeyframeCanvasMath.layerFrame(LayerPose(), 100, 100, 1f, floatArrayOf(10f, 20f, 30f, 60f))
        assertEquals(20f, frame.cx, 0f); assertEquals(40f, frame.cy, 0f)
        assertEquals(10f, frame.halfWidth, 0f); assertEquals(20f, frame.halfHeight, 0f)
    }

    @Test fun aKeyDraggedInTheGraphStopsShortOfItsNeighbours() {
        // Keys at 0, 5 and 10: the middle one dragged onto 10 lands on 9 and the key at 10 stays.
        assertEquals(9, KeyframeGraphCurves.between(listOf(0, 5, 10), 5, 10))
        assertEquals(1, KeyframeGraphCurves.between(listOf(0, 5, 10), 5, -3))
        assertEquals(7, KeyframeGraphCurves.between(listOf(0, 5, 10), 5, 7))
        assertEquals(0, KeyframeGraphCurves.between(listOf(5), 5, -2))
    }
}

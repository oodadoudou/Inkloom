package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationSequenceExportTest {
    @Test fun filesAreNamedAsCspNamesThemWithPrefixSeparatorStartNumberAndSuffix() {
        val plain = AnimationExportOptions(100)
        assertEquals("0001.png", AnimationExportFrames.fileName(plain, 0, 3))
        assertEquals("10000.png", AnimationExportFrames.fileName(plain, 9999, 10000))
        // No separator: spaces between the parts.
        assertEquals("walk 0005 v2.jpg", AnimationExportFrames.fileName(plain.copy(prefix = "walk", suffix = "v2", startNumber = 5,
            imageFormat = SequenceImageFormat.JPEG), 0, 3))
        assertEquals("walk_0002.webp", AnimationExportFrames.fileName(plain.copy(prefix = "walk", separator = "_",
            imageFormat = SequenceImageFormat.WEBP), 1, 3))
    }

    @Test fun theRangeAndFrameRateChooseTheImagesWithoutChangingTheRunningTime() {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(frameRate = 12, cels = listOf(AnimationCel("a", 6), AnimationCel("b", 6))))
        val page = InkPage(layers = listOf(folder, InkLayer(id = "a", name = "a", parentId = "f"), InkLayer(id = "b", name = "b", parentId = "f")))
        val (all, rate) = AnimationExportFrames.states(page, "f", AnimationExportOptions(100))
        assertEquals(12 to 12, all.size to rate)
        // Half the frame rate: half the images, each the frame playing at its moment.
        val (half, halfRate) = AnimationExportFrames.states(page, "f", AnimationExportOptions(100, frameRate = 6))
        assertEquals(6 to 6, half.size to halfRate)
        assertEquals(listOf("a", "a", "a", "b", "b", "b"), half.map { it.cels.getValue("f") })
        // Frames 4 to 7 only.
        val range = AnimationExportFrames.states(page, "f", AnimationExportOptions(100, start = 4, end = 7)).first
        assertEquals(listOf("a", "a", "b", "b"), range.map { it.cels.getValue("f") })
        // The GIF's times follow the chosen rate: two runs of three images at 6 fps are half a second each.
        assertEquals(listOf(50, 50), AnimationExportFrames.runs(half, halfRate).map { it.second })
    }

    @Test fun everyPlayedFrameIsAFileSoHeldCelsRepeat() {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER, animation = AnimationFolder(
            cels = listOf(AnimationCel("a", 2), AnimationCel("b"), AnimationCel("gone"), AnimationCel("c", 3))))
        val page = InkPage(layers = listOf(folder) + listOf("a", "b", "c").map { InkLayer(id = it, name = it, parentId = "f") })
        assertEquals(listOf("a", "a", "b", "c", "c", "c"), AnimationSequenceExport.frameCels(page, "f"))

        // The play order applies, as in the other exports.
        val pingPong = AnimationEdits.update(page, "f") { it.copy(playOrder = AnimationPlayOrder.PING_PONG) }
        assertEquals(listOf("a", "a", "b", "c", "c", "c", "b"), AnimationSequenceExport.frameCels(pingPong, "f"))
        assertTrue(AnimationSequenceExport.frameCels(page, "missing").isEmpty())
    }
}

package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationSequenceExportTest {
    @Test fun framesAreNumberedFromOneWithFourDigitsOrMore() {
        assertEquals("frame_0001.png", AnimationSequenceExport.fileName(0, 3))
        assertEquals("frame_0012.png", AnimationSequenceExport.fileName(11, 12))
        assertEquals("frame_9999.png", AnimationSequenceExport.fileName(9998, 9999))
        assertEquals("frame_00001.png", AnimationSequenceExport.fileName(0, 10000))
        assertEquals("frame_10000.png", AnimationSequenceExport.fileName(9999, 10000))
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

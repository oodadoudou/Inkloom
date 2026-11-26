package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class AnimationPlayOrderTest {
    private val cels = listOf(AnimationCel("a", 1), AnimationCel("b", 2), AnimationCel("c", 1))

    @Test fun celsPlayForwardBackwardOrThereAndBack() {
        assertEquals(listOf("a", "b", "c"), AnimationFolder(cels = cels).played.map { it.layerId })
        assertEquals(listOf("c", "b", "a"), AnimationFolder(cels = cels, playOrder = AnimationPlayOrder.REVERSE).played.map { it.layerId })
        val pingPong = AnimationFolder(cels = cels, playOrder = AnimationPlayOrder.PING_PONG)
        assertEquals("the ends are not shown twice", listOf("a", "b", "c", "b"), pingPong.played.map { it.layerId })
        assertEquals(6, pingPong.playedFrames)
        assertEquals(listOf("a", "b", "b", "c", "b", "b", "a"), (0..6).map { AnimationEdits.celAt(pingPong, it)?.layerId })
    }

    @Test fun animationsSavedBeforePlayOrdersPlayForward() {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER, animation = AnimationFolder(cels = cels))
        val document = InkDocument(title = "Walk", pages = listOf(InkPage(layers = listOf(folder))))
        val json = DocumentCheckpointCodec.encode(document).replace(Regex(",?\"playOrder\":\"[A-Z_]+\""), "")
        assertEquals(AnimationPlayOrder.FORWARD, DocumentCheckpointCodec.decode(json).pages.single().layers.single().animation?.playOrder)
    }

    @Test fun aChosenTagPlaysOnlyItsRunInItsOwnOrder() {
        val walk = AnimationTag("Walk", 1, 2, AnimationPlayOrder.PING_PONG)
        val folder = AnimationFolder(cels = cels + AnimationCel("d"), tags = listOf(walk), playTag = "Walk")
        assertEquals(listOf("b", "c"), folder.played.map { it.layerId })
        assertEquals("a stale tag name plays everything", listOf("a", "b", "c", "d"), folder.copy(playTag = "Gone").played.map { it.layerId })
        val out = AnimationTag("Out", 5, 9)
        assertEquals("a tag past the end plays the last cel", listOf("d"), folder.copy(tags = listOf(out), playTag = "Out").played.map { it.layerId })
    }
}

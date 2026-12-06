package app.inkloom.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class AutoActionFileTest {
    /** A shipped default .laf set, when its path is given with -PlafSample. */
    private val shipped = System.getProperty("laf.sample")?.let(::File)

    @Test fun theSampleSetReadsAndWritesBackByteForByte() {
        assumeTrue(shipped?.isFile == true)
        val bytes = shipped!!.readBytes()
        assertTrue(AutoActionFile.looksLike(bytes))
        val root = AutoActionFile.decode(bytes)
        assertArrayEquals(bytes, AutoActionFile.encode(root))
        val (name, actions) = AutoActionFile.actions(root)
        assertEquals("Default", name)
        assertEquals("Create draft layer", actions.first().name)
        assertEquals(listOf(ShortcutAction.NEW_LAYER.name, CommandCatalog.LAYER_COLOR, CommandCatalog.DRAFT_LAYER), actions.first().steps)
    }

    @Test fun anInkloomSetGoesOutAsLafAndComesBackTheSame() {
        val action = AutoAction("a", "Clip and fill", listOf(CommandCatalog.CLIP_LAYER, CommandCatalog.FILL_SELECTION, "ext:adjustmentactionhsv"),
            skipped = setOf(1), asking = setOf(2))
        val bytes = AutoActionFile.encode(AutoActionFile.of("Mine", listOf(action)))
        assertTrue(AutoActionFile.looksLike(bytes))
        val (name, back) = AutoActionFile.actions(AutoActionFile.decode(bytes)) { "b" }
        assertEquals("Mine", name)
        val read = back.single()
        assertEquals(action.steps, read.steps)
        assertEquals(setOf(1), read.skipped); assertEquals(setOf(2), read.asking)
        val root = AutoActionFile.decode(bytes)
        val kinds = ((root["actionArray"] as AutoActionFile.Node).items!!.single() as AutoActionFile.Node)["actionItemArray"].let { it as AutoActionFile.Node }
            .items!!.map { ((it as AutoActionFile.Node)["actionItemKind"] as AutoActionFile.Text).text }
        assertEquals(listOf("layeractionchangebelowclip", "editactionpaint", "adjustmentactionhsv"), kinds)
    }

    @Test fun aStepsOwnParametersSurviveTheRoundTrip() {
        assumeTrue(shipped?.isFile == true)
        val (_, actions) = AutoActionFile.actions(AutoActionFile.decode(shipped!!.readBytes()))
        val again = AutoActionFile.actions(AutoActionFile.decode(AutoActionFile.encode(AutoActionFile.of("Default", actions)))).second
        assertEquals(actions.map { it.settings }, again.map { it.settings })
    }
}

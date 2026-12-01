package app.inkloom.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CspActionFileTest {
    /** CSP's own default set, where CSP is installed on the machine running the tests. */
    private val shipped = File("/Applications/CLIP STUDIO 1.5/App/Settings/PAINT/Action/english/default.laf")

    @Test fun cspsOwnSetReadsAndWritesBackByteForByte() {
        assumeTrue(shipped.isFile)
        val bytes = shipped.readBytes()
        assertTrue(CspActionFile.looksLike(bytes))
        val root = CspActionFile.decode(bytes)
        assertArrayEquals(bytes, CspActionFile.encode(root))
        val (name, actions) = CspActionFile.actions(root)
        assertEquals("Default", name)
        assertEquals("Create draft layer", actions.first().name)
        assertEquals(listOf(ShortcutAction.NEW_LAYER.name, CommandCatalog.LAYER_COLOR, CommandCatalog.DRAFT_LAYER), actions.first().steps)
    }

    @Test fun anInkloomSetGoesOutAsLafAndComesBackTheSame() {
        val action = AutoAction("a", "Clip and fill", listOf(CommandCatalog.CLIP_LAYER, CommandCatalog.FILL_SELECTION, "csp:adjustmentactionhsv"),
            skipped = setOf(1), asking = setOf(2))
        val bytes = CspActionFile.encode(CspActionFile.of("Mine", listOf(action)))
        assertTrue(CspActionFile.looksLike(bytes))
        val (name, back) = CspActionFile.actions(CspActionFile.decode(bytes)) { "b" }
        assertEquals("Mine", name)
        val read = back.single()
        assertEquals(action.steps, read.steps)
        assertEquals(setOf(1), read.skipped); assertEquals(setOf(2), read.asking)
        val root = CspActionFile.decode(bytes)
        val kinds = ((root["actionArray"] as CspActionFile.Node).items!!.single() as CspActionFile.Node)["actionItemArray"].let { it as CspActionFile.Node }
            .items!!.map { ((it as CspActionFile.Node)["actionItemKind"] as CspActionFile.Text).text }
        assertEquals(listOf("layeractionchangebelowclip", "editactionpaint", "adjustmentactionhsv"), kinds)
    }

    @Test fun aStepsCspParametersSurviveTheRoundTrip() {
        assumeTrue(shipped.isFile)
        val (_, actions) = CspActionFile.actions(CspActionFile.decode(shipped.readBytes()))
        val again = CspActionFile.actions(CspActionFile.decode(CspActionFile.encode(CspActionFile.of("Default", actions)))).second
        assertEquals(actions.map { it.settings }, again.map { it.settings })
    }
}

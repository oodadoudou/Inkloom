package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoActionsTest {
    @Test fun `auto actions round trip and keep step order`() {
        val actions = listOf(AutoAction("a", "Inks", listOf("NEW_LAYER", "layer.clear", "NEW_LAYER")), AutoAction("b", "Empty"))
        assertEquals(actions, AutoActionCodec.decode(AutoActionCodec.encode(actions)))
    }

    @Test fun `broken or missing values decode to none and bad entries are dropped`() {
        assertTrue(AutoActionCodec.decode(null).isEmpty())
        assertTrue(AutoActionCodec.decode("not json").isEmpty())
        val mixed = """[{"name":"no id"},{"id":"a","name":"Ok","steps":["UNDO",""]},{"id":"a","name":"Duplicate"}]"""
        assertEquals(listOf(AutoAction("a", "Ok", listOf("UNDO"))), AutoActionCodec.decode(mixed))
    }

    @Test fun `names stay as typed within the limit and new names do not repeat`() {
        val typing = AutoActions.normalize(listOf(AutoAction("a", "Ink ")))
        assertEquals("a space being typed is kept", "Ink ", typing.single().name)
        assertEquals(AutoActions.MAX_NAME_LENGTH, AutoActions.normalize(listOf(AutoAction("a", "x".repeat(99)))).single().name.length)
        val taken = listOf(AutoAction("a", "Auto action 2"))
        assertEquals("Auto action 3", AutoActions.nextName(taken, "Auto action"))
        assertEquals(AutoActions.MAX_STEPS, AutoActions.normalize(listOf(AutoAction("a", "", List(500) { "UNDO" }))).single().steps.size)
    }

    @Test fun `replacing and removing actions keeps the others in place`() {
        val actions = listOf(AutoAction("a", "A"), AutoAction("b", "B"))
        val renamed = AutoActions.withAction(actions, AutoAction("a", "A2", listOf("REDO")))
        assertEquals(listOf("A2", "B"), renamed.map(AutoAction::name))
        assertEquals(listOf("b"), AutoActions.without(renamed, "a").map(AutoAction::id))
        assertEquals(3, AutoActions.withAction(actions, AutoAction("c", "C")).size)
    }
}

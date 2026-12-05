package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class BalloonCarriedTextTest {
    @Test fun aBalloonAndItsTextMovedTogetherMoveOnce() {
        val text = PageElement.Text(id = "t", x = .3f, y = .3f, text = "Hi")
        val balloon = PageElement.Balloon(id = "b", x = .25f, y = .25f, textId = "t")
        val page = InkPage(elements = listOf(balloon, text))
        val group = listOf(balloon.copy(x = .35f), text.copy(x = .4f))

        // Written one by one, as a group move or an alignment writes them, each through the balloon link.
        val written = BalloonLinks.withoutCarriedTexts(group).fold(page) { current, element ->
            val updates = BalloonLinks.upserts(current, element) { it }
            current.copy(elements = current.elements.map { old -> updates.firstOrNull { it.id == old.id } ?: old })
        }

        assertEquals(.35f, written.elements.first { it.id == "b" }.x, 1e-4f)
    }
}

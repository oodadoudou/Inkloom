package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BalloonLinkCopyTest {
    private val text = PageElement.Text(id = "t", x = .1f, y = .1f, text = "Hi", layerId = "b")
    private val balloon = PageElement.Balloon(id = "bal", x = .1f, y = .1f, textId = "t", layerId = "b")

    @Test fun copiedBalloonsKeepTheirOwnTextsCopy() {
        val copies = BalloonLinks.copied(listOf(balloon, text)) { element ->
            when (element) {
                is PageElement.Balloon -> element.copy(id = "bal2", textId = null)
                is PageElement.Text -> element.copy(id = "t2")
                else -> element
            }
        }
        assertEquals("t2", (copies[0] as PageElement.Balloon).textId)
        assertNotEquals("t", (copies[0] as PageElement.Balloon).textId)
    }
}

package app.inkloom.ui

import androidx.compose.ui.text.TextRange
import app.inkloom.document.PageElement
import app.inkloom.document.TextLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextManualKerningTest {
    private val manual = PageElement.Text(x = 0f, y = 0f, text = "ABC", layerId = "text", look = TextLook(kerning = false))

    @Test fun altRightAtTheCaretWidensTheSpaceAfterTheCharacterBeforeIt() {
        val wider = TextManualKerning.nudged(manual, TextRange(2), 3)!!
        assertEquals(.03f, TextManualKerning.kernAt(wider, TextRange(2))!!, 1e-6f)
        assertEquals(0f, TextManualKerning.kernAt(wider, TextRange(1))!!, 0f)
        assertEquals(manual.styles, TextManualKerning.nudged(wider, TextRange(2), -3)!!.styles)
    }

    @Test fun nothingKernsAtTheStartOrWithKerningMetrics() {
        assertNull(TextManualKerning.nudged(manual, TextRange(0), 1))
        assertNull(TextManualKerning.nudged(manual.copy(look = TextLook()), TextRange(2), 1))
    }
}

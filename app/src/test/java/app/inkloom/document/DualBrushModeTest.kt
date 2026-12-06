package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DualBrushModeTest {
    @Test fun `sut stored mode order resolves documented native modes`() {
        assertEquals(DualBrushMode.NORMAL, DualBrushMode.fromCode(0))
        assertEquals(DualBrushMode.NORMAL, DualBrushMode.fromCode(1))
        assertEquals(DualBrushMode.MULTIPLY, DualBrushMode.fromCode(2))
        assertEquals(DualBrushMode.SCREEN, DualBrushMode.fromCode(7))
        assertEquals(DualBrushMode.HEIGHT_LINEAR, DualBrushMode.fromCode(13))
        assertNull(DualBrushMode.fromCode(99))
    }
}

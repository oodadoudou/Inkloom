package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class TextureCompositeTest {
    @Test fun `normal preserves plateaus and balanced mid density`() {
        assertEquals(0f, TextureComposite.density(0f, 1f, 1f, TextureComposite.NORMAL), .0001f)
        assertEquals(1f, TextureComposite.density(1f, 0f, 1f, TextureComposite.NORMAL), .0001f)
        assertEquals(.6f, TextureComposite.density(.6f, .5f, 1f, TextureComposite.NORMAL), .0001f)
    }

    @Test fun `multiply subtract and compare use deterministic normalized density equations`() {
        assertEquals(.24f, TextureComposite.density(.6f, .4f, 1f, TextureComposite.MULTIPLY), .0001f)
        assertEquals("light parts take paint away", 0f, TextureComposite.density(.6f, .4f, 1f, TextureComposite.SUBTRACT), .0001f)
        assertEquals(.4f, TextureComposite.density(.6f, .8f, 1f, TextureComposite.SUBTRACT), .0001f)
        assertEquals(.5f, TextureComposite.density(.6f, .8f, .5f, TextureComposite.SUBTRACT), .0001f)
        assertEquals(.4f, TextureComposite.density(.6f, .4f, 1f, TextureComposite.DARKEN), .0001f)
    }

    @Test fun `compare selects texture without double-multiplying soft tip density`() {
        assertEquals(.4f, TextureComposite.density(.6f, .4f, 1f, TextureComposite.DARKEN), .0001f)
        assertEquals(.6f, TextureComposite.density(.6f, .8f, 1f, TextureComposite.DARKEN), .0001f)
    }

    @Test fun `height shows the pattern at a few percent and roughens only the rim at full strength`() {
        assertEquals(1f, TextureComposite.density(1f, 0f, 1f, TextureComposite.HEIGHT), .0001f)
        assertEquals(0f, TextureComposite.density(.05f, .5f, 1f, TextureComposite.HEIGHT), .0001f)
        assertEquals(0f, TextureComposite.density(1f, .2f, .05f, TextureComposite.HEIGHT), .0001f)
        assertEquals(.4f, TextureComposite.density(1f, .9f, .05f, TextureComposite.HEIGHT), .0001f)
    }

    @Test fun `outline responds to texture edges only on the soft brush edge`() {
        assertEquals(.5f, TextureComposite.density(.5f, .2f, 1f, TextureComposite.OUTLINE, textureEdge = 1f), .0001f)
        assertEquals(0f, TextureComposite.density(.5f, .8f, 1f, TextureComposite.OUTLINE, textureEdge = 0f), .0001f)
        assertEquals(1f, TextureComposite.density(1f, .2f, 1f, TextureComposite.OUTLINE, textureEdge = 0f), .0001f)
    }

    @Test fun `overlay color dodge and hard mix use their standard scalar blends`() {
        assertEquals(.375f, TextureComposite.density(.25f, .75f, 1f, TextureComposite.OVERLAY), .0001f)
        assertEquals(.5f, TextureComposite.density(.25f, .5f, 1f, TextureComposite.COLOR_DODGE), .0001f)
        assertEquals(0f, TextureComposite.density(.25f, .25f, 1f, TextureComposite.HARD_MIX), .0001f)
        assertEquals(1f, TextureComposite.density(.25f, .75f, 1f, TextureComposite.HARD_MIX), .0001f)
    }

    @Test fun `strength interpolates from authored tip to composed density`() {
        assertEquals(.375f, TextureComposite.density(.5f, .5f, .5f, TextureComposite.MULTIPLY), .0001f)
        assertEquals(.5f, TextureComposite.density(.5f, 0f, 0f, TextureComposite.HEIGHT), .0001f)
    }

    /** .sut stores the list position: G pen 0 Normal, pencils 2 Subtract, crayon 4 Outline. */
    @Test fun `codes read as sut stores them`() {
        assertEquals(listOf("Normal", "Multiply", "Subtract", "Darken", "Outline", "Overlay", "Color dodge", "Color burn", "Hard mix", "Height"),
            (0..9).map(TextureComposite::displayName))
        assertEquals(.4f, TextureComposite.density(.6f, .8f, 1f, 2), .0001f)
        assertEquals(0f, TextureComposite.density(.5f, .25f, 1f, TextureComposite.COLOR_BURN), .0001f)
    }

    @Test fun `modes saved under the old numbers keep their look`() {
        assertEquals(listOf(TextureComposite.NORMAL, TextureComposite.MULTIPLY, TextureComposite.SUBTRACT, TextureComposite.DARKEN,
            TextureComposite.OUTLINE, TextureComposite.OVERLAY, TextureComposite.COLOR_DODGE, TextureComposite.HARD_MIX, TextureComposite.HEIGHT),
            (1..9).map(TextureComposite::fromLegacy))
    }
}

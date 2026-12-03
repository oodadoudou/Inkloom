package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class CspTextureCompositeTest {
    @Test fun `normal preserves plateaus and balanced mid density`() {
        assertEquals(0f, CspTextureComposite.density(0f, 1f, 1f, CspTextureComposite.NORMAL), .0001f)
        assertEquals(1f, CspTextureComposite.density(1f, 0f, 1f, CspTextureComposite.NORMAL), .0001f)
        assertEquals(.6f, CspTextureComposite.density(.6f, .5f, 1f, CspTextureComposite.NORMAL), .0001f)
    }

    @Test fun `multiply subtract and compare use deterministic normalized density equations`() {
        assertEquals(.24f, CspTextureComposite.density(.6f, .4f, 1f, CspTextureComposite.MULTIPLY), .0001f)
        assertEquals(.2f, CspTextureComposite.density(.6f, .4f, 1f, CspTextureComposite.SUBTRACT), .0001f)
        assertEquals(0f, CspTextureComposite.density(.4f, .6f, 1f, CspTextureComposite.SUBTRACT), .0001f)
        assertEquals(.4f, CspTextureComposite.density(.6f, .4f, 1f, CspTextureComposite.DARKEN), .0001f)
    }

    @Test fun `compare selects texture without double-multiplying soft tip density`() {
        assertEquals(.4f, CspTextureComposite.density(.6f, .4f, 1f, CspTextureComposite.DARKEN), .0001f)
        assertEquals(.6f, CspTextureComposite.density(.6f, .8f, 1f, CspTextureComposite.DARKEN), .0001f)
    }

    @Test fun `height textures the antialiased edge but preserves the solid center`() {
        assertEquals(1f, CspTextureComposite.density(1f, 0f, 1f, CspTextureComposite.HEIGHT), .0001f)
        assertEquals(0f, CspTextureComposite.density(.5f, 0f, 1f, CspTextureComposite.HEIGHT), .0001f)
        assertEquals(.25f, CspTextureComposite.density(.5f, .5f, 1f, CspTextureComposite.HEIGHT), .0001f)
    }

    @Test fun `outline responds to texture edges only on the soft brush edge`() {
        assertEquals(.5f, CspTextureComposite.density(.5f, .2f, 1f, CspTextureComposite.OUTLINE, textureEdge = 1f), .0001f)
        assertEquals(0f, CspTextureComposite.density(.5f, .8f, 1f, CspTextureComposite.OUTLINE, textureEdge = 0f), .0001f)
        assertEquals(1f, CspTextureComposite.density(1f, .2f, 1f, CspTextureComposite.OUTLINE, textureEdge = 0f), .0001f)
    }

    @Test fun `overlay color dodge and hard mix use their standard scalar blends`() {
        assertEquals(.375f, CspTextureComposite.density(.25f, .75f, 1f, CspTextureComposite.OVERLAY), .0001f)
        assertEquals(.5f, CspTextureComposite.density(.25f, .5f, 1f, CspTextureComposite.COLOR_DODGE), .0001f)
        assertEquals(0f, CspTextureComposite.density(.25f, .25f, 1f, CspTextureComposite.HARD_MIX), .0001f)
        assertEquals(1f, CspTextureComposite.density(.25f, .75f, 1f, CspTextureComposite.HARD_MIX), .0001f)
    }

    @Test fun `strength interpolates from authored tip to composed density`() {
        assertEquals(.375f, CspTextureComposite.density(.5f, .5f, .5f, CspTextureComposite.MULTIPLY), .0001f)
        assertEquals(.5f, CspTextureComposite.density(.5f, 0f, 0f, CspTextureComposite.HEIGHT), .0001f)
    }

    /** CSP 1.5 stores the list position: G pen 0 Normal, pencils 2 Subtract, crayon 4 Outline. */
    @Test fun `codes read as CSP stores them`() {
        assertEquals(listOf("Normal", "Multiply", "Subtract", "Darken", "Outline", "Overlay", "Color dodge", "Color burn", "Hard mix", "Height"),
            (0..9).map(CspTextureComposite::displayName))
        assertEquals(.2f, CspTextureComposite.density(.6f, .4f, 1f, 2), .0001f)
        assertEquals(0f, CspTextureComposite.density(.5f, .25f, 1f, CspTextureComposite.COLOR_BURN), .0001f)
    }

    @Test fun `modes saved under the old numbers keep their look`() {
        assertEquals(listOf(CspTextureComposite.NORMAL, CspTextureComposite.MULTIPLY, CspTextureComposite.SUBTRACT, CspTextureComposite.DARKEN,
            CspTextureComposite.OUTLINE, CspTextureComposite.OVERLAY, CspTextureComposite.COLOR_DODGE, CspTextureComposite.HARD_MIX, CspTextureComposite.HEIGHT),
            (1..9).map(CspTextureComposite::fromLegacy))
    }
}

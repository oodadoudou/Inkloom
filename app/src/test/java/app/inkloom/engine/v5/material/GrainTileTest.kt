package app.inkloom.engine.v5.material

import org.junit.Assert.assertEquals
import org.junit.Test

class GrainTileTest {
    private val paper = BrushTipMask(4, 2, ByteArray(8) { 127 }, authoredWidth = 400, authoredHeight = 200)

    @Test fun `a texture with its own size does not grow with the brush`() {
        val small = GrainTile(paper, 10f, 50f, 0f, 2f)
        val large = GrainTile(paper, 300f, 50f, 0f, 2f)
        assertEquals(400f, small.width, .001f)
        assertEquals(200f, small.height, .001f)
        assertEquals(small.width, large.width, 0f)
    }

    @Test fun `other textures are measured in brush sizes`() {
        assertEquals(50f, GrainTile(paper, 100f, 50f, 0f, 0f).width, .001f)
        assertEquals(100f, GrainTile(paper, 200f, 50f, 0f, 0f).width, .001f)
    }
}

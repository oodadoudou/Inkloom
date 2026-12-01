package app.inkloom.ui

import androidx.compose.ui.geometry.Offset
import app.inkloom.document.ImageTiling
import app.inkloom.document.LayerGenerator
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageMaterialHandlesTest {
    // A 100 × 50 picture at 1:1 in the middle of a 1000 × 1000 page.
    private val material = LayerGenerator.ImageMaterial("/a.png", 100, 50)

    @Test fun `the corner handle scales about the centre`() {
        val dragged = ImageMaterialHandles.dragged(material, ImageMaterialHandle.SCALE, Offset(550f, 525f), Offset(600f, 550f), 1000f, 1000f)
        assertEquals(2f, dragged.scale, 1e-3f)
    }

    @Test fun `the knob turns the picture`() {
        val dragged = ImageMaterialHandles.dragged(material, ImageMaterialHandle.ROTATE, Offset(500f, 400f), Offset(600f, 500f), 1000f, 1000f)
        assertEquals(90f, dragged.angleDegrees, 1e-3f)
    }

    @Test fun `the middle moves a picture but slides a tiling pattern`() {
        val moved = ImageMaterialHandles.dragged(material, ImageMaterialHandle.MOVE, Offset(500f, 500f), Offset(600f, 500f), 1000f, 1000f)
        assertEquals(.6f, moved.centerX, 1e-4f)
        val tiled = material.copy(tiling = ImageTiling.BOTH)
        val slid = ImageMaterialHandles.dragged(tiled, ImageMaterialHandle.MOVE, Offset(500f, 500f), Offset(525f, 500f), 1000f, 1000f)
        assertEquals(.5f, slid.centerX, 1e-4f)
        assertEquals(.25f, slid.offsetX, 1e-4f)
    }
}

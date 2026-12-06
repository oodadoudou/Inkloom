package app.inkloom.settings

import app.inkloom.document.FillSubTool
import app.inkloom.document.map
import app.inkloom.engine.v5.raster.PaintSampleTransform
import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRulerSnappingTest {
    @Test fun eachToolKeepsItsOwnSnappingWithItsDefaults() {
        assertTrue("pens snap", ToolRulerSnapping.enabled("", RulerSnapTool.BRUSH))
        assertFalse("CSP's eraser does not, until turned on", ToolRulerSnapping.enabled("", RulerSnapTool.ERASER))
        assertFalse("Fill's Snap to symmetry ruler starts off", ToolRulerSnapping.enabled("", RulerSnapTool.FILL_SYMMETRY))
        val figureOff = ToolRulerSnapping.with("", RulerSnapTool.FIGURE, false)
        assertFalse(ToolRulerSnapping.enabled(figureOff, RulerSnapTool.FIGURE))
        assertTrue("turning one tool off leaves the others", ToolRulerSnapping.enabled(figureOff, RulerSnapTool.BRUSH))
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(toolRulerSnapping = figureOff))).getOrThrow().settings
        assertFalse("the switch survives a backup", ToolRulerSnapping.enabled(restored.toolRulerSnapping, RulerSnapTool.FIGURE))
    }

    @Test fun theSwitchFollowsTheSubTool() {
        assertEquals(RulerSnapTool.SELECTION, ToolRulerSnapping.target(EditorTool.SELECT, SelectionShape.BRUSH, FillSubTool.BUCKET))
        assertEquals(RulerSnapTool.AUTO_SELECT_SYMMETRY, ToolRulerSnapping.target(EditorTool.SELECT, SelectionShape.MAGIC_WAND, FillSubTool.BUCKET))
        assertEquals(RulerSnapTool.FILL_SYMMETRY, ToolRulerSnapping.target(EditorTool.FILL, SelectionShape.BRUSH, FillSubTool.LASSO_FILL))
        assertEquals(RulerSnapTool.BLEND, ToolRulerSnapping.target(EditorTool.SMUDGE, SelectionShape.BRUSH, FillSubTool.BUCKET))
        assertNull(ToolRulerSnapping.target(EditorTool.TEXT, SelectionShape.BRUSH, FillSubTool.BUCKET))
    }

    @Test fun aMirroredPointLandsWhereTheMirroredStrokeDoes() {
        // A vertical mirror line through x = 50, as the symmetrical ruler makes on a 100 px page.
        val mirror = PaintSampleTransform.reflection((Math.PI / 2).toFloat(), 50f, 50f)
        val (x, y) = mirror.map(10f, 30f)
        assertEquals(90f, x, 1e-3f)
        assertEquals(30f, y, 1e-3f)
        val outline = mirror.map(floatArrayOf(10f, 10f, 20f, 10f, 20f, 20f))
        assertEquals(listOf(90f, 10f, 80f, 10f, 80f, 20f), outline.map { kotlin.math.round(it * 1000f) / 1000f })
    }
}

package app.inkloom.ui

import app.inkloom.document.ShapeKind
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Test

/** CSP keeps Refer to per tool: picking an Auto select sub tool leaves the Fill tool's alone. */
class AutoSelectReferTest {
    private val actions = ToolSubtoolActions({}, {}, ShapeKind.RECTANGLE, {}, pictureFile = true)

    @Test fun pickingAnAutoSelectSubToolLeavesTheFillToolsReferAlone() {
        var picked = AppSettings(selectionShape = SelectionShape.RECTANGLE, referenceTarget = ReferenceTarget.SELECTED_LAYERS)
        toolSubtools(EditorTool.SELECT, picked, { picked = it }, actions).first { it.key == "AUTO_SELECT_REFERENCE_LAYER" }.onSelect()
        assertEquals(SelectionShape.MAGIC_WAND, picked.selectionShape)
        assertEquals(ReferenceTarget.SELECTED_LAYERS, picked.referenceTarget)
        toolSubtools(EditorTool.SELECT, picked, { picked = it }, actions).first { it.key == "MAGIC_WAND" }.onSelect()
        assertEquals(ReferenceTarget.SELECTED_LAYERS, picked.referenceTarget)
    }
}

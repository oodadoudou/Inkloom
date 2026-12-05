package app.inkloom.ui

import app.inkloom.document.ShapeKind
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoSelectSubtoolTest {
    private val actions = ToolSubtoolActions({}, {}, ShapeKind.RECTANGLE, {}, pictureFile = true)

    @Test fun eachAutoSelectSubToolRefersToItsOwnLayers() {
        var picked = AppSettings(selectionShape = SelectionShape.RECTANGLE, autoSelectReferenceTarget = ReferenceTarget.ACTIVE_LAYER)
        val subtools = { toolSubtools(EditorTool.SELECT, picked, { picked = it }, actions) }
        subtools().first { it.key == "AUTO_SELECT_REFERENCE_LAYER" }.onSelect()
        assertEquals(SelectionShape.MAGIC_WAND, picked.selectionShape)
        assertEquals(ReferenceTarget.REFERENCE_LAYERS, picked.autoSelectReferenceTarget)
        subtools().first { it.key == "AUTO_SELECT_OTHER_LAYERS" }.onSelect()
        assertEquals(ReferenceTarget.ALL_VISIBLE, picked.autoSelectReferenceTarget)
        assertEquals(listOf("AUTO_SELECT_OTHER_LAYERS"), subtools().filter(ToolSubtool::selected).map(ToolSubtool::key))
    }
}

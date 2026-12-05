package app.inkloom.ui

import app.inkloom.settings.SelectionMode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class PanelMemoryTest {
    @Test fun cornersAndSelectionDialogValuesAreKeptAcrossARestart() {
        val context = RuntimeEnvironment.getApplication()
        val corners = listOf(0xff112233.toInt(), 0xff445566.toInt(), 0xff778899.toInt(), 0xffaabbcc.toInt())
        val dialogs = SelectionDialogMemory(12.5f, false, .35f, SelectionMode.SUBTRACT, true)
        PanelMemory(context).apply { intermediateCorners = corners; selectionDialogs = dialogs }
        val restarted = PanelMemory(context)
        assertEquals(corners, restarted.intermediateCorners)
        assertEquals(dialogs, restarted.selectionDialogs)
    }
}

package app.inkloom

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushUsageState
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.BrushPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The compact brush list: rows per window, group tabs, the long-press menu and a drop onto a tab. */
class BrushLibraryWindowTest {
    @get:Rule val compose = createComposeRule()

    private fun brush(id: String, group: String, order: Int) = BrushPresetV5Import.convertDecodedSource(ImportedBrush(
        id = id, name = "Ink %02d".format(order), format = BrushFormat.IMAGE, compatibility = Compatibility.COMPLETE,
        sizeBytes = 1L, report = emptyList(), groupName = group, sortOrder = order,
    ))

    private var brushes by mutableStateOf((0 until 24).map { brush("ink-$it", if (it < 20) "Inks" else "Sketch", it) })

    private var width by mutableStateOf(340.dp)

    private fun show(startWidth: Dp, height: Dp, groupTabs: Boolean = false) {
        width = startWidth
        compose.setContent { Content(height, groupTabs) }
    }

    @androidx.compose.runtime.Composable
    private fun Content(height: Dp, groupTabs: Boolean) {
        Box(Modifier.size(width, height)) {
            BrushPanel(
                brushes = brushes, usage = BrushUsageState(), onUsage = {}, registeredGroups = emptyList(),
                selectedBrushId = null, requestedGroup = "Inks", settings = AppSettings(language = UiLanguage.ENGLISH),
                onClose = {}, onBrushSelected = {}, onImportBrushes = {}, onImportBrushFolder = {},
                brushImportFailureCount = 0, onOpenBrushImportFailures = {}, onBrushGridLayout = {}, onBrushCategoryWidth = {},
                onExportBrush = {}, onQuickBrushCommit = {}, onUpdateBrush = {}, onReplaceBrushes = { brushes = it },
                onReplaceGroups = {}, onDeleteBrush = {}, onReorderBrush = { _, _ -> },
                savedSize = { 123.4f }, groupTabs = groupTabs,
            )
        }
    }

    private fun fullRows(): Int {
        val list = compose.onNodeWithContentDescription("Brush presets").fetchSemanticsNode().boundsInRoot
        val rowHeight = 47f * compose.density.density
        return compose.onAllNodes(hasContentDescription("Brush preset Ink", substring = true)).fetchSemanticsNodes()
            .count { it.boundsInRoot.height >= rowHeight && it.boundsInRoot.bottom <= list.bottom + .5f }
    }

    @Test fun elevenRowsFitUnderTheTitleOfASixHundredDpWindow() {
        // A floating window's 32 dp title row sits above the library.
        show(340.dp, 568.dp)
        compose.onNodeWithContentDescription("Brush categories").assertIsDisplayed()
        assertTrue("rows: ${fullRows()}", fullRows() >= 11)
        compose.onAllNodesWithText("123 px")[0].assertIsDisplayed()
    }

    @Test fun aNarrowLibraryShowsGroupsAsTabsWithRecentFirst() {
        show(280.dp, 560.dp)
        revealBrushCategory(compose, "Brush group tabs"); compose.waitForIdle()
        compose.onNodeWithContentDescription("Brush group tabs").assertIsDisplayed()
        compose.onNodeWithContentDescription("Brush categories").assertDoesNotExist()
        compose.onNodeWithContentDescription("Resize brush categories").assertDoesNotExist()
        revealBrushCategory(compose, "Brush category Recent"); compose.waitForIdle()
        val recent = compose.onNodeWithContentDescription("Brush category Recent").fetchSemanticsNode().boundsInRoot
        revealBrushCategory(compose, "Brush category All"); compose.waitForIdle()
        val all = compose.onNodeWithContentDescription("Brush category All").fetchSemanticsNode().boundsInRoot
        assertTrue(recent.right <= all.left)
        revealBrushCategory(compose, "Brush group Sketch"); compose.waitForIdle()
        compose.onNodeWithContentDescription("Brush group Sketch").performClick()
        compose.onNodeWithContentDescription("Brush preset Ink 21").assertIsDisplayed()
    }

    @Test fun phoneWidthsKeepTheNameAndSizeInsideTheRow() {
        show(320.dp, 520.dp, groupTabs = true)
        for (phone in listOf(320.dp, 375.dp, 430.dp)) {
            width = phone
            compose.waitForIdle()
            revealBrushCategory(compose, "Brush group tabs"); compose.waitForIdle()
            compose.onNodeWithContentDescription("Brush group tabs").assertIsDisplayed()
            val panelRight = phone.value * compose.density.density
            val size = compose.onAllNodesWithText("123 px")[0].assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val row = compose.onNodeWithContentDescription("Brush preset Ink 00").fetchSemanticsNode().boundsInRoot
            assertTrue("$phone: size label $size inside row $row", size.right <= row.right + .5f && row.right <= panelRight + .5f)
            compose.onNodeWithText("Ink 00").assertIsDisplayed()
        }
    }

    @Test fun aLongPressOffersTheBrushActions() {
        show(340.dp, 568.dp)
        compose.onNodeWithContentDescription("Brush preset Ink 03").performTouchInput { longClick() }
        listOf("Pin", "Move to group", "Export", "Delete").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()
    }

    @Test fun aBrushDroppedOnAGroupTabMovesThereAndTheTabShowsTheDrop() {
        show(280.dp, 560.dp)
        revealBrushCategory(compose, "Brush group Sketch"); compose.waitForIdle()
        val tab = compose.onNodeWithContentDescription("Brush group Sketch")
        val idle = tab.captureToImage().toPixelMap().let { it[3, it.height / 2] }
        val target = tab.fetchSemanticsNode().boundsInRoot.center
        val row = compose.onNodeWithContentDescription("Brush preset Ink 02")
        val start = row.fetchSemanticsNode().boundsInRoot.center
        row.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(target - start, 300)
        }
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
        val hovered = tab.captureToImage().toPixelMap().let { it[3, it.height / 2] }
        assertTrue("the tab under the brush shows the drop: $idle -> $hovered", idle != hovered)
        tab.performTouchInput { moveTo(center); up() }
        compose.waitForIdle()
        assertEquals("Sketch", brushes.single { it.id == "ink-2" }.groupName)
        assertEquals("a move adds no copy", 24, brushes.size)
    }
}

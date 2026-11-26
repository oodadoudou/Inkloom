package app.inkloom

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerSearch
import app.inkloom.document.LayerSearchKind
import app.inkloom.document.LayerSearchStatus
import app.inkloom.ui.LayerSearchBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The layer panel's search row: name, type, status and colour filters. */
class LayerSearchBarWindowTest {
    @get:Rule val compose = createComposeRule()

    private var search by mutableStateOf(LayerSearch())

    private fun show() = compose.setContent { LayerSearchBar(search, { search = it }, Modifier.width(280.dp)) }

    @Test fun typingFiltersByNameAndClearEmptiesIt() {
        show()
        compose.onNodeWithContentDescription("Search layers").performTextInput("line")
        compose.waitForIdle()
        assertEquals("line", search.query)
        compose.onNodeWithContentDescription("Clear search").performClick()
        assertEquals("", search.query)
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test fun filtersToggleFromTheMenuAndClearTogether() {
        show()
        compose.onNodeWithContentDescription("Layer filters").performClick()
        compose.onNodeWithText("Vector").performClick()
        compose.onNodeWithText("Draft").performClick()
        compose.onNodeWithContentDescription("Red").performClick()
        compose.waitForIdle()
        assertEquals(setOf(LayerSearchKind.VECTOR), search.kinds)
        assertEquals(setOf(LayerSearchStatus.DRAFT), search.statuses)
        assertEquals(setOf(LayerPaletteColor.RED), search.colors)
        compose.onNodeWithText("Vector").assertIsSelected()
        compose.onNodeWithText("Vector").performClick()
        assertTrue(LayerSearchKind.VECTOR !in search.kinds)
        compose.onNodeWithText("Clear filters").performClick()
        compose.waitForIdle()
        assertEquals(LayerSearch(), search)
    }
}

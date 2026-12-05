package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FontListsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun listsKeepTheirFontsAndNamesStayDistinct() {
        val store = FontLists(folder.root)
        store.create("Manga"); store.create("Manga")
        store.setEntries("Manga", listOf("system:serif", "font:abc", "system:serif"))
        val reopened = FontLists(folder.root).list()
        assertEquals(listOf("Manga", "Manga 2"), reopened.map { it.name })
        assertEquals(listOf("system:serif", "font:abc"), reopened.first().entries)
        assertEquals(listOf("Manga 2"), store.delete("Manga").map { it.name })
    }
}

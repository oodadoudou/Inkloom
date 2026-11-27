package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimesheetCsvTest {
    private fun folder(id: String, name: String, vararg cels: Pair<String, Int>) = listOf(
        InkLayer(id = id, name = name, role = LayerRole.FOLDER, animation = AnimationFolder(cels = cels.map { AnimationCel(it.first, it.second) }))) +
        listOf(1, 2, 3).map { InkLayer(id = "$id$it", name = "$name $it", parentId = id) }

    private val page = InkPage(layers = folder("A", "Walk, fast", "A1" to 2, "A2" to 1) + folder("B", "FX", "B3" to 1))
    private fun cels(page: InkPage, id: String) = page.layers.first { it.id == id }.animation!!.cels.map { it.layerId to it.frames }

    @Test fun exportWritesNumbersHoldsAndQuotedNames() {
        val text = TimesheetCsv.encode(page)
        assertTrue(text.startsWith("\uFEFF"))
        assertEquals(listOf("Frame,\"Walk, fast\",FX", "1,1,3", "2,|,", "3,2,"), text.removePrefix("\uFEFF").trimEnd().split("\r\n"))
    }

    @Test fun importRoundTripsAndMatchesColumnsByName() {
        val edited = Timesheet.assign(page, "A", 1, "A3")
        val text = TimesheetCsv.encode(edited)
        val restored = TimesheetCsv.decode(page, text)
        assertEquals(cels(edited, "A"), cels(restored, "A"))
        assertEquals(cels(edited, "B"), cels(restored, "B"))
        // Columns may come in another order, with names in another case, holds left blank and drawings named.
        val sheet = "Frame;fx;Walk, fast\n1;FX 2;3\n2;;\n3;1;×\n4;|;1\n"
        val imported = TimesheetCsv.decode(page, sheet)
        assertEquals(listOf("B2" to 2, "B1" to 2), cels(imported, "B"))
        assertEquals(listOf("A3" to 2), cels(imported, "A"))
    }

    @Test fun badSheetsAreRefused() {
        assertTrue(runCatching { TimesheetCsv.decode(page, "Frame,Other\n1,1\n") }.isFailure)
        assertTrue(runCatching { TimesheetCsv.decode(page, "Frame,FX\n1,|\n") }.isFailure)
        assertTrue(runCatching { TimesheetCsv.decode(page, "Frame,FX\n1,9\n") }.isFailure)
        assertTrue(runCatching { TimesheetCsv.decode(page, "") }.isFailure)
    }

    @Test fun quotedFieldsMayHoldCommasQuotesAndLineBreaks() {
        assertEquals(listOf(listOf("a,b", "say \"hi\"", "two\nlines"), listOf("x", "")),
            TimesheetCsv.parse("\"a,b\",\"say \"\"hi\"\"\",\"two\nlines\"\r\nx,\r\n"))
    }
}

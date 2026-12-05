package app.inkloom.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSetExportTest {
    private val set = NamedColorSet("set", "肌色 Skin", listOf(
        ColorSetSwatch("a", 0xfff2c9a8.toInt(), "Light"),
        ColorSetSwatch("b", 0xff8a4b2f.toInt(), "影"),
        ColorSetSwatch("c", 0xff102030.toInt()),
    ))

    private fun colours(imported: ImportedColorSet) = imported.swatches.map { it.color to it.name }

    @Test fun `a set exported as cls reads back with its name, colours and colour names`() {
        val imported = ColorSetImport.decode("Skin.cls", ColorSetExport.cls(set))
        assertEquals("肌色 Skin", imported.name)
        assertEquals(set.swatches.map { it.color to it.name }, colours(imported))
    }

    @Test fun `a set exported as aco reads back with its colours and colour names`() {
        val imported = ColorSetImport.decode("Skin.aco", ColorSetExport.aco(set))
        assertEquals(set.swatches.map { it.color to it.name }, colours(imported))
    }

    @Test fun `a set holding the same unnamed colour twice keeps both tiles through cls and aco`() {
        val repeated = NamedColorSet("r", "Repeats", listOf(ColorSetSwatch("1", 0xff102030.toInt()), ColorSetSwatch("2", 0xffffffff.toInt()),
            ColorSetSwatch("3", 0xff102030.toInt())))
        val expected = repeated.swatches.map { it.color to it.name }
        assertEquals(expected, colours(ColorSetImport.decode("Repeats.cls", ColorSetExport.cls(repeated))))
        assertEquals(expected, colours(ColorSetImport.decode("Repeats.aco", ColorSetExport.aco(repeated))))
    }

    /** The start of CSP's own "Default color set" (shipped with CSP 1.5): Black, White and one unnamed colour. */
    private val cspDefault = hex(
        "534c4343 0001 2a000000 1100 44656661756c7420636f6c6f7220736574 00000000 1100 44656661756c7420636f6c6f7220736574" +
            " 04000000 03000000 3c000000" +
            " 14000000 000000ff 01000000 0a00 42006c00610063006b00" +
            " 14000000 ffffffff 01000000 0a00 57006800690074006500" +
            " 08000000 ff3264ff 00000000",
    )

    @Test fun `cls export writes the layout of CSP's own colour sets, and reads them`() {
        val default = NamedColorSet("d", "Default color set", listOf(
            ColorSetSwatch("1", 0xff000000.toInt(), "Black"), ColorSetSwatch("2", 0xffffffff.toInt(), "White"), ColorSetSwatch("3", 0xffff3264.toInt())))
        assertArrayEquals(cspDefault, ColorSetExport.cls(default))
        val imported = ColorSetImport.decode("001Start.cls", cspDefault)
        assertEquals("Default color set", imported.name)
        assertEquals(listOf(0xff000000.toInt() to "Black", 0xffffffff.toInt() to "White", 0xffff3264.toInt() to ""), colours(imported))
    }

    @Test fun `auto-register adds each picked colour once at the end of the set that asks for it`() {
        var library = ColorSetLibrary().createSet("Picks", id = "p").insertSwatch("p", 0xff111111.toInt(), id = "first")
            .selectSwatch("p", "first")
        val off = library.autoRegister(0xff222222.toInt())
        assertEquals(library, off)
        library = library.setAutoRegister("p", true)
        listOf(0xff222222, 0xff222222, 0xff333333, 0xff222222).forEach { library = library.autoRegister(it.toInt()) }
        assertEquals(listOf(0xff111111, 0xff222222, 0xff333333, 0xff222222).map { it.toInt() }, library.activeSet!!.swatches.map { it.color })
        assertEquals("first", library.activeSet!!.selectedSwatchId)
        // The switch and the view are kept with the colour sets, which the settings backup carries.
        val restored = ColorSetLibraryCodec.decode(ColorSetLibraryCodec.encode(library.withView(ColorSetView.LIST)))
        assertTrue(restored.activeSet!!.autoRegister)
        assertEquals(ColorSetView.LIST, restored.view)
    }

    @Test fun `a history colour goes to the end of the current set, or a new set when there is none`() {
        val fresh = ColorSetLibrary().appendToActive(0xff445566.toInt(), "Saved colors")
        assertEquals("Saved colors", fresh.activeSet!!.name)
        val next = fresh.appendToActive(0xff778899.toInt(), "Saved colors")
        assertEquals(listOf(0xff445566.toInt(), 0xff778899.toInt()), next.activeSet!!.swatches.map { it.color })
    }

    private fun hex(text: String): ByteArray = text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

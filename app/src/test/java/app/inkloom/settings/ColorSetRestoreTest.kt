package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorSetRestoreTest {
    private val red = 0xffff2222.toInt()
    private val blue = 0xff2255ff.toInt()
    private val mine = ColorSetLibrary().createSet("Skin", "skin").insertSwatch("skin", red, "Warm", id = "warm")

    @Test fun restoringABackupWithoutColorSetsKeepsTheUsersSets() {
        assertEquals(mine, ColorSetLibrary.restored(mine, null, emptyList(), "Saved colors"))
        val withOld = ColorSetLibrary.restored(mine, null, listOf(blue, red), "Saved colors")
        assertEquals(listOf("Skin", "Saved colors"), withOld.sets.map { it.name })
        assertEquals(mine.sets.first(), withOld.sets.first())
        assertEquals(listOf(blue, red), withOld.sets.last().swatches.map { it.color })
        assertEquals("skin", withOld.activeSetId)
        // Restoring the same old backup twice does not add its colours twice.
        assertEquals(withOld, ColorSetLibrary.restored(withOld, null, listOf(blue, red), "Saved colors"))
    }

    @Test fun aBackupWithColorSetsRestoresThem() {
        val backup = ColorSetLibrary().createSet("Sky", "sky")
        assertEquals(backup, ColorSetLibrary.restored(mine, backup, emptyList(), "Saved colors"))
    }
}

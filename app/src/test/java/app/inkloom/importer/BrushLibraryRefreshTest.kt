package app.inkloom.importer

import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reading the user's brushes again after an update loses, moves and renames none of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BrushLibraryRefreshTest {
    private fun brush(id: String, file: String = id, version: Int = 1, format: BrushFormat = BrushFormat.SUT, size: Float = 10f) =
        BrushPresetV5Import.convertOrReject(ImportedBrush(id = id, name = "brush $id", format = format, sha256 = file,
            compatibility = Compatibility.BASIC, sizeBytes = 1L, report = emptyList(), defaultSize = size, groupName = "mine")).copy(parserVersion = version)

    private fun refresh(brushes: List<ImportedBrush>, read: (ImportedBrush) -> List<ImportedBrush>) =
        BrushLibraryRefresh.refresh(brushes, { it.format == BrushFormat.SUT && it.parserVersion < 2 }, read)

    private fun reread(brush: ImportedBrush) = listOf(brush("new", brush.sha256!!, version = 2, size = 30f))

    @Test fun eachBrushIsReadAgainUnderItsOwnIdNameGroupAndPlace() {
        val refreshed = refresh(listOf(brush("a"), brush("b", version = 2), brush("c")), ::reread)
        assertEquals(listOf("a", "b", "c"), refreshed.map { it.id })
        assertEquals(listOf(30f, 10f, 30f), refreshed.map { it.defaultSize })
        assertEquals("brush c", refreshed[2].name)
        assertEquals("mine", refreshed[2].groupName)
        assertEquals("c", BrushPresetV5Codec.decodeOrNull(refreshed[2].v5PresetJson)!!.identity.id)
    }

    @Test fun aBrushThatCanNotBeReadAgainStaysAsItWas() {
        val old = brush("a")
        assertEquals(listOf(old), refresh(listOf(old)) { listOf(it.copy(compatibility = Compatibility.FAILED)) })
        assertEquals(listOf(old), refresh(listOf(old)) { listOf(it.copy(v5PresetJson = null)) })
        assertEquals(listOf(old), refresh(listOf(old)) { emptyList() })
    }

    @Test fun aFileIsReadAgainWithoutWhatAnOlderVersionReadFromIt() {
        val source = java.io.File.createTempFile("kept", ".sut").apply { writeBytes("SQLite format 3\u0000".encodeToByteArray() + ByteArray(64)) }
        val old = brush("a").copy(sourcePath = source.path, tipPreviewPath = "old-tip.png", tipPreviewPaths = listOf("old-tip.png"), renderSeed = 7)
        val fresh = BrushLibraryRefresh.asFirstImported(old, source)
        assertEquals(listOf("a", "brush a", "a", source.path, 7), listOf(fresh.id, fresh.name, fresh.sha256, fresh.sourcePath, fresh.renderSeed))
        assertEquals(null, fresh.tipPreviewPath)
        assertEquals(emptyList<String>(), fresh.tipPreviewPaths)
        assertEquals(null, fresh.v5PresetJson)
        source.delete()
    }

    @Test fun editedBrushesAndCopiesOfTheSameFileAreAllKept() {
        val edited = brush("edited", file = "f", format = BrushFormat.INKLOOM, size = 77f)
        val refreshed = refresh(listOf(edited, brush("plain", file = "f"), brush("twin", file = "f")), ::reread)
        assertEquals(listOf("edited", "plain", "twin"), refreshed.map { it.id })
        assertEquals(listOf(77f, 30f, 30f), refreshed.map { it.defaultSize })
    }

    @Test fun aFileOfSeveralBrushesIsReadOnceAndEachFindsItsOwn() {
        var reads = 0
        val refreshed = refresh(listOf(brush("x", file = "pack"), brush("y", file = "pack"))) {
            reads++
            listOf(brush("y", "pack", 2, size = 50f), brush("x", "pack", 2, size = 40f), brush("deleted", "pack", 2))
        }
        assertEquals(1, reads)
        assertEquals(listOf("x" to 40f, "y" to 50f), refreshed.map { it.id to it.defaultSize })
    }
}

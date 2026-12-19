package app.inkloom.importer

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A .sutg sub tool group comes apart into sub tools that read like single .sut files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SutGroupReaderTest {
    private val directory: File = Files.createTempDirectory("sutg").toFile()
    private val sources = File(directory, "sources").apply { mkdirs() }

    @After fun clean() { directory.deleteRecursively() }

    private class Tool(val name: String, val size: Float, val tip: Int? = null)

    /** A group as the source app writes it: a nameless root, its sub tools linked by next, and shared material files. */
    private fun group(fileName: String, tools: List<Tool>, reversedRows: Boolean = false, firstVariant: Int = 1001, folder: String? = null): File {
        val parts = tools.mapIndexed { index, tool ->
            val tip = tool.tip?.let { size -> File(directory, "tip-$size.png").apply { writeBytes(png(size)) }.absolutePath }
            File(directory, "part-$index.sut").also { SutBrushWriter.write(ImportedBrush(name = tool.name, format = BrushFormat.SUT, compatibility = Compatibility.HIGH,
                sizeBytes = 0L, report = emptyList(), defaultSize = tool.size, tipPreviewPath = tip, tipPreviewPaths = listOfNotNull(tip)), it) }
        }
        val file = File(directory, fileName).apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE Node (_PW_ID INTEGER PRIMARY KEY AUTOINCREMENT, NodeUuid BLOB, NodeName TEXT, NodeNextUuid BLOB, NodeFirstChildUuid BLOB, NodeVariantID INTEGER)")
            fun node(id: Int, name: String, next: Int, child: Int, variant: Int) = db.execSQL(
                "INSERT INTO Node (NodeUuid, NodeName, NodeNextUuid, NodeFirstChildUuid, NodeVariantID) VALUES (x'${"%032x".format(id)}', ?, x'${if (next == 0) "00" else "%032x".format(next)}', x'${if (child == 0) "00" else "%032x".format(child)}', $variant)", arrayOf(name))
            node(1, "", 0, if (folder == null) 10 else 2, 0)
            if (folder != null) node(2, folder, 0, 10, 0)
            val order = parts.indices.toList().let { if (reversedRows) it.reversed() else it }
            order.forEach { index -> node(10 + index, tools[index].name, if (index == parts.lastIndex) 0 else 11 + index, 0, firstVariant + index) }
            parts.forEachIndexed { index, part ->
                db.execSQL("ATTACH DATABASE ? AS part", arrayOf(part.absolutePath))
                if (index == 0) {
                    db.execSQL("CREATE TABLE Variant AS SELECT * FROM part.Variant WHERE 0")
                    db.execSQL("CREATE TABLE MaterialFile AS SELECT * FROM part.MaterialFile WHERE 0")
                }
                val columns = db.rawQuery("PRAGMA part.table_info(Variant)", null).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(1)) } }
                val known = db.rawQuery("PRAGMA main.table_info(Variant)", null).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(1)) } }
                columns.filterNot(known::contains).forEach { db.execSQL("ALTER TABLE main.Variant ADD COLUMN $it BLOB") }
                db.execSQL("INSERT INTO main.Variant (${columns.joinToString()}) SELECT ${columns.joinToString { if (it == "VariantID") "${firstVariant + index}" else it }} FROM part.Variant")
                db.execSQL("INSERT INTO main.MaterialFile SELECT * FROM part.MaterialFile")
                db.execSQL("DETACH DATABASE part")
            }
        }
        return file
    }

    private fun png(size: Int): ByteArray = ByteArrayOutputStream().also { output ->
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff000000.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, output)
    }.toByteArray()

    private fun read(tool: SutGroupReader.SubTool) = SutBrushParser(File(directory, "assets")).enrich(tool.source!!, tool.contentHash!!,
        ImportedBrush(name = "x", format = BrushFormat.SUT, compatibility = Compatibility.BASIC, sizeBytes = 1L, report = emptyList()))

    private val tools = listOf(Tool("Soft pencil", 12f), Tool("排线·细", 30f), Tool("Round pen", 7f))

    @Test fun everySubToolKeepsItsNameOrderAndSettings() {
        val split = SutGroupReader.split(group("线稿.sutg", tools, reversedRows = true), "线稿.sutg", sources)
        assertEquals("the group's own order, not the file's", tools.map { it.name }, split.map { it.name })
        assertEquals(listOf("线稿"), split.map { it.groupName }.distinct())
        split.zip(tools).forEach { (part, tool) ->
            assertNull(part.failure)
            val brush = read(part)
            assertEquals(tool.name, brush.name)
            assertEquals(tool.size, brush.defaultSize, .01f)
        }
        assertEquals("no work files stay behind", split.size, sources.listFiles()!!.size)
    }

    @Test fun eachSubToolTakesOnlyItsOwnTip() {
        val split = SutGroupReader.split(group("Tips.sutg", listOf(Tool("Wide", 10f, tip = 24), Tool("Plain", 10f), Tool("Small", 10f, tip = 12))), "Tips.sutg", sources)
        fun materials(tool: SutGroupReader.SubTool) = SQLiteDatabase.openDatabase(tool.source!!.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT count(*) FROM MaterialFile", null).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals("a tool without a tip has no material files", 0, materials(split[1]))
        assertTrue(materials(split[0]) >= 1 && materials(split[2]) >= 1)
    }

    @Test fun aGrownGroupOnlyBringsInWhatIsNew() {
        val before = SutGroupReader.split(group("Pens.sutg", tools), "Pens.sutg", sources)
        // Saved again later: other rows and ids, one tool changed and one added.
        val grown = SutGroupReader.split(group("Pens.sutg", listOf(tools[0], tools[1], Tool("Round pen", 9f), Tool("New", 5f)), reversedRows = true, firstVariant = 2400), "Pens (1).sutg", sources)
        assertEquals("a second download belongs to the same group", "Pens", grown.first().groupName)
        assertEquals(before.take(2).map { it.contentHash }, grown.take(2).map { it.contentHash })
        assertNotEquals(before[2].contentHash, grown[2].contentHash)
        fun brushes(split: List<SutGroupReader.SubTool>) = split.map { ImportedBrush(name = it.name, format = BrushFormat.SUT, compatibility = Compatibility.HIGH, sizeBytes = 1L, report = emptyList(), sha256 = it.contentHash) }
        assertEquals(listOf("Soft pencil", "排线·细", "Round pen", "Round pen", "New"), BrushGroupOperations.mergeImports(brushes(before), brushes(grown)).map { it.name })
    }

    @Test fun foldersInsideAGroupAndDownloadNames() {
        assertEquals(listOf("Set/A∕B"), SutGroupReader.split(group("Set.sutg", tools, folder = "A/B"), "Set.sutg", sources).map { it.groupName }.distinct())
        assertEquals("02 勾线·G笔钢笔", SutGroupReader.title("02 勾线·G笔钢笔 (2).sutg"))
        assertEquals(BrushFormat.SUT, group("Probe.sutg", tools).let { BrushFileProbe.probe(it.name, it.length(), it.inputStream()).format })
    }
}

package app.inkloom.document.clip

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Keeps written files structurally identical to the .clip template, and checks the rules the format
 * enforces (docs/clip-psd-format.md §4.1) that a reader of our own cannot notice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipTemplateStructureTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var templateDb: SQLiteDatabase
    private lateinit var written: File
    private lateinit var writtenDb: SQLiteDatabase

    private fun database(file: File, name: String): Pair<File, SQLiteDatabase> {
        val db = File(temp.root, name).also(ClipContainer.open(file)::extractDatabase)
        return db to SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }

    @Before fun setUp() {
        templateDb = database(ClipSamplePage.template, "template.sqlite").second
        written = File(temp.root, "written.clip").also { ClipSamplePage.write(ClipSamplePage.template, temp.root, it) }
        writtenDb = database(written, "written.sqlite").second
    }

    private fun SQLiteDatabase.strings(sql: String): List<String> = rawQuery(sql, null).use { c ->
        buildList { while (c.moveToNext()) add((0 until c.columnCount).joinToString("|") { c.getString(it) ?: "NULL" }) }
    }

    private fun SQLiteDatabase.longs(sql: String): List<Long> = rawQuery(sql, null).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    @Test fun schemaMatchesTheTemplate() {
        val schema = "SELECT type, name, sql FROM sqlite_master WHERE name <> 'Layer' ORDER BY name"
        assertEquals(templateDb.strings(schema), writtenDb.strings(schema))
        val layerColumns = "SELECT name, type FROM pragma_table_info('Layer')"
        // The writer adds only the columns the format adds on first use, in its order: the sample has a draft and a reference layer.
        assertEquals(templateDb.strings(layerColumns) + "OutputAttribute|INTEGER" + "ReferLayer|INTEGER", writtenDb.strings(layerColumns))
        assertTrue(writtenDb.strings("SELECT name FROM sqlite_master WHERE name = 'android_metadata'").isEmpty())
        val header = ByteArray(20).also { bytes -> RandomAccessFile(File(temp.root, "written.sqlite"), "r").use { it.readFully(bytes) } }
        assertEquals("rollback journal, not WAL", listOf<Byte>(1, 1), listOf(header[18], header[19]))
    }

    @Test fun rowsTheWriterDoesNotOwnAreKept() {
        val owned = setOf("Layer", "Mipmap", "MipmapInfo", "Offscreen", "LayerThumbnail", "ExternalChunk",
            "Canvas", "Project", "ElemScheme", "CanvasPreview", "sqlite_sequence")
        val tables = templateDb.strings("SELECT name FROM sqlite_master WHERE type = 'table'").filter { it !in owned }
        assertTrue(tables.containsAll(listOf("ParamScheme", "ExternalTableAndColumnName", "LayerComp", "AnimationCutBank")))
        for (table in tables) {
            val columns = templateDb.strings("SELECT name FROM pragma_table_info('$table')")
            val sql = "SELECT ${columns.joinToString(", ") { "quote(\"$it\")" }} FROM \"$table\""
            assertEquals(table, templateDb.strings(sql), writtenDb.strings(sql))
        }
        val elem = "SELECT TableName, ElemType FROM ElemScheme ORDER BY _PW_ID"
        assertEquals(templateDb.strings(elem), writtenDb.strings(elem))
    }

    @Test fun storageClassesAreTheReadableOnes() {
        assertEquals(listOf("text"), writtenDb.strings("SELECT DISTINCT typeof(ExternalID) FROM ExternalChunk"))
        assertEquals(listOf("blob"), writtenDb.strings("SELECT DISTINCT typeof(BlockData) FROM Offscreen"))
        assertEquals(listOf("blob"), writtenDb.strings("SELECT DISTINCT typeof(Attribute) FROM Offscreen"))
        assertEquals(listOf("text"), writtenDb.strings("SELECT DISTINCT typeof(LayerName) FROM Layer"))
        assertEquals(listOf("blob|integer|integer"), writtenDb.strings("SELECT typeof(ImageData), typeof(ImageWidth), typeof(ImageHeight) FROM CanvasPreview"))
        assertEquals(listOf("real|real|real"), writtenDb.strings("SELECT typeof(CanvasWidth), typeof(CanvasHeight), typeof(CanvasResolution) FROM Canvas"))
    }

    @Test fun chunksLinksAndCountsAreConsistent() {
        val container = ClipContainer.open(written)
        val rows = writtenDb.strings("SELECT ExternalID, Offset FROM ExternalChunk").map { it.split("|").let { (id, off) -> id to off.toLong() } }
        assertEquals(container.externalChunks.mapValues { it.value.offset }, rows.toMap())
        val blockIds = writtenDb.strings("SELECT CAST(BlockData AS TEXT) FROM Offscreen").toSet()
        assertTrue(blockIds.containsAll(container.externalChunks.keys))
        // MipmapCount is the chain length (the file fails to open otherwise).
        writtenDb.strings("SELECT MainId, MipmapCount, BaseMipmapInfo FROM Mipmap").forEach { row ->
            val (_, count, first) = row.split("|").map(String::toLong)
            var info = first; var length = 0
            while (info != 0L) { length++; info = writtenDb.longs("SELECT NextIndex FROM MipmapInfo WHERE MainId = $info").single() }
            assertEquals(row, count, length.toLong())
        }
        // Every raster layer's 100 % level has a chunk; root, folders and paper have none.
        writtenDb.strings("SELECT l.LayerType, CAST(o.BlockData AS TEXT) FROM Layer l JOIN Mipmap m ON m.MainId = l.LayerRenderMipmap " +
            "JOIN MipmapInfo i ON i.MainId = m.BaseMipmapInfo JOIN Offscreen o ON o.MainId = i.Offscreen").forEach { row ->
            val (type, id) = row.split("|")
            assertEquals(row, type.toLong() and 1L == 1L, id in container.externalChunks)
        }
        val links = "SELECT COUNT(*) FROM Layer l WHERE NOT EXISTS (SELECT 1 FROM Mipmap m WHERE m.MainId = l.LayerRenderMipmap) " +
            "OR NOT EXISTS (SELECT 1 FROM LayerThumbnail t WHERE t.MainId = l.LayerRenderThumbnail) " +
            "OR (l.LayerLayerMaskMipmap <> 0 AND NOT EXISTS (SELECT 1 FROM Mipmap m WHERE m.MainId = l.LayerLayerMaskMipmap))"
        assertEquals(listOf(0L), writtenDb.longs(links))
        assertEquals(listOf(0L), writtenDb.longs("SELECT COUNT(*) FROM Offscreen o WHERE NOT EXISTS (SELECT 1 FROM Layer l WHERE l.MainId = o.LayerId)"))
        assertEquals(listOf(0L), writtenDb.longs("SELECT COUNT(*) FROM MipmapInfo i WHERE NOT EXISTS (SELECT 1 FROM Offscreen o WHERE o.MainId = i.Offscreen)"))
        for (table in listOf("Layer", "Offscreen", "MipmapInfo", "Mipmap", "LayerThumbnail")) {
            val max = writtenDb.longs("SELECT MAX(MainId) FROM \"$table\"").single()
            assertEquals(table, max, writtenDb.longs("SELECT MaxIndex FROM ElemScheme WHERE TableName = '$table'").single())
            assertEquals(table, listOf(0L), writtenDb.longs("SELECT COUNT(*) - COUNT(DISTINCT MainId) FROM \"$table\""))
        }
        val current = writtenDb.longs("SELECT CanvasCurrentLayer FROM Canvas").single()
        assertEquals(listOf(1L), writtenDb.longs("SELECT COUNT(*) FROM Layer WHERE MainId = $current AND LayerFolder = 0 AND LayerType = 1"))
    }

    @Test fun everyLayerIsReachableOnceFromTheRoot() {
        val root = writtenDb.longs("SELECT CanvasRootFolder FROM Canvas").single()
        val links = writtenDb.strings("SELECT MainId, LayerNextIndex, LayerFirstChildIndex FROM Layer").associate { row ->
            row.split("|").map(String::toLong).let { (id, next, child) -> id to (next to child) }
        }
        val seen = mutableSetOf<Long>()
        fun walk(id: Long) {
            var node = id
            while (node != 0L) { assertTrue("cycle at $node", seen.add(node)); walk(links.getValue(node).second); node = links.getValue(node).first }
        }
        assertTrue(seen.add(root)); walk(links.getValue(root).second)
        assertEquals(links.keys, seen)
    }

    @Test fun headerAndPreviewAreFresh() {
        val again = File(temp.root, "again.clip").also { ClipSamplePage.write(ClipSamplePage.template, temp.root, it) }
        fun fileId(file: File) = ByteArray(16).also { bytes -> RandomAccessFile(file, "r").use { it.seek(56); it.readFully(bytes) } }
        assertFalse(fileId(written).contentEquals(fileId(ClipSamplePage.template)))
        assertFalse(fileId(written).contentEquals(fileId(again)))
        val png = writtenDb.rawQuery("SELECT ImageData, ImageWidth, ImageHeight FROM CanvasPreview", null).use { c ->
            c.moveToFirst(); Triple(c.getBlob(0), c.getLong(1), c.getLong(2))
        }
        val ihdr = ByteBuffer.wrap(png.first, 16, 8)
        assertEquals(png.second to png.third, ihdr.getInt().toLong() to ihdr.getInt().toLong())
        assertEquals(600L to 530L, png.second to png.third)
        assertNotEquals(templateDb.strings("SELECT hex(ImageData) FROM CanvasPreview"), writtenDb.strings("SELECT hex(ImageData) FROM CanvasPreview"))
        assertEquals(listOf("0|600.0|530.0|350.0"), writtenDb.strings("SELECT CanvasUnit, quote(CanvasWidth), quote(CanvasHeight), quote(CanvasResolution) FROM Canvas"))
    }

    @Test fun offscreenAttributesMatchTheSampleBytes() {
        fun template(id: Long): ByteArray = templateDb.rawQuery("SELECT Attribute FROM Offscreen WHERE MainId = $id", null).use { it.moveToFirst(); it.getBlob(0) }
        val empty = { n: Int -> IntArray(n) { ClipBlockReader.EMPTY_RECORD } }
        // Template Offscreens: 8 the raster layer at 100 %, 10 its 50 %, 4 a thumbnail, 13 the paper.
        assertArrayEquals(template(8), ClipAttributeWriter.attribute(1000, 1000, ClipPixelKind.COLOR, ClipAttributeWriter.Init.None, empty(16)))
        assertArrayEquals(template(10), ClipAttributeWriter.attribute(500, 500, ClipPixelKind.COLOR, ClipAttributeWriter.Init.None))
        assertArrayEquals(template(4), ClipAttributeWriter.attribute(512, 512, ClipPixelKind.COLOR, ClipAttributeWriter.Init.None))
        assertArrayEquals(template(13), ClipAttributeWriter.attribute(1000, 1000, ClipPixelKind.COLOR,
            ClipAttributeWriter.Init.Paper(ClipAttributeWriter.rgba(0xFFFFFFFFL))))
    }

    @Test fun aTemplateShapedPageKeepsTheTemplateRowValues() {
        // Paper and one empty raster layer, like the template: every Layer column but ids and links equals the template's.
        val page = app.inkloom.document.InkPage(width = 1000f, height = 1000f, dpi = 350f,
            layers = listOf(app.inkloom.document.InkLayer(name = "紙張", role = app.inkloom.document.LayerRole.BACKGROUND),
                app.inkloom.document.InkLayer(name = "圖層 1")))
        val plan = ClipExportPlanner.plan(page, 1000, 1000, 350f, true)
        val file = File(temp.root, "shape.clip")
        file.outputStream().use { ClipWriter(ClipSamplePage.template, temp.root).write(plan, ClipSamplePage.source(), it) }
        val db = database(file, "shape.sqlite").second
        val varying = setOf("_PW_ID", "MainId", "LayerUuid", "LayerNextIndex", "LayerFirstChildIndex", "LayerRenderMipmap", "LayerRenderThumbnail")
        val columns = templateDb.strings("SELECT name FROM pragma_table_info('Layer')").filter { it !in varying }
        val select = "SELECT ${columns.joinToString(", ") { "quote(\"$it\")" }} FROM Layer ORDER BY LayerType"
        assertEquals(templateDb.strings(select), db.strings(select))
        val thumbnails = templateDb.strings("SELECT name FROM pragma_table_info('LayerThumbnail')")
            .filter { it !in setOf("_PW_ID", "MainId", "LayerId", "ThumbnailOffscreen") && !it.contains("NeedRefresh") }
        val thumbnailSelect = "SELECT ${thumbnails.joinToString(", ") { "quote(\"$it\")" }} FROM LayerThumbnail ORDER BY ThumbnailUseDrawColor, ThumbnailFixMode"
        assertEquals(templateDb.strings(thumbnailSelect), db.strings(thumbnailSelect))
        assertEquals(listOf(4L, 4L, 4L), db.longs("SELECT MipmapCount FROM Mipmap"))
    }
}

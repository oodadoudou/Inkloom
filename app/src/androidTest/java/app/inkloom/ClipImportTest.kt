package app.inkloom

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground
import app.inkloom.document.clip.ClipImportException
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.Deflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Clip Studio files open through the Library's artwork import, with Android's SQLite reading the database. */
@RunWith(AndroidJUnit4::class)
class ClipImportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    private fun import(bytes: ByteArray, name: String): InkDocument {
        val file = File(context.cacheDir, "clip-test-$name").apply { writeBytes(bytes) }
        return try { assets.importArtwork(Uri.fromFile(file), name) } finally { file.delete() }
    }

    private fun sample(): ByteArray = InstrumentationRegistry.getInstrumentation().context.assets.open("clip/template_empty.clip").use { it.readBytes() }

    @Test fun theCspEmptyTemplateOpensWithItsPaperAndLayer() {
        val page = import(sample(), "template_empty.clip").pages.single()
        assertEquals(1000f, page.width); assertEquals(1000f, page.height); assertEquals(350f, page.dpi)
        assertEquals(0xFFFFFFFFL, (page.background as PageBackground.Paper).colorArgb)
        assertEquals(listOf("紙張", "圖層 1"), page.layers.map { it.name })
        assertEquals(LayerRole.BACKGROUND, page.layers[0].role)
        val layer = page.layers[1]
        assertEquals(LayerRole.CUSTOM, layer.role); assertTrue(layer.visible); assertEquals(1f, layer.opacity)
        assertNull(layer.rasterTileSurface)
    }

    @Test fun aClipFileIsRecognisedByItsContentNotItsName() {
        val document = import(sample(), "shared.bin")
        assertEquals(2, document.pages.single().layers.size)
    }

    @Test fun aDamagedClipFileFailsWithAReadableMessage() {
        val damaged = sample().copyOf(5000)
        val failure = runCatching { import(damaged, "broken.clip") }.exceptionOrNull()
        assertTrue(failure is ClipImportException)
        assertTrue((failure as ClipImportException).chinese.isNotBlank())
    }

    @Test fun pixelsMasksAndAttributesSurviveTheRoundTripThroughAndroidSqlite() {
        val page = import(builtFile(), "built.clip").pages.single()
        assertEquals(listOf("ink", "group"), page.layers.map { it.name })
        val ink = page.layers[0]; val group = page.layers[1]
        assertEquals(group.id, ink.parentId)
        assertEquals(LayerBlendMode.MULTIPLY, ink.blendMode); assertTrue(ink.clippedToBelow)
        assertTrue(group.passThrough)
        val surface = assets.loadRasterTileSurface(requireNotNull(ink.rasterTileSurface)).snapshot()
        assertEquals(0xFF00FF00.toInt(), surface.pixelAt(5, 5))
        assertEquals(0, surface.pixelAt(299, 5))
        val mask = assets.loadMaskTileSurface(requireNotNull(ink.mask?.surface)).snapshot()
        assertEquals(255, mask.alphaAt(5, 5)); assertEquals(0, mask.alphaAt(200, 5))
        assertTrue(requireNotNull(ink.mask).enabled)
    }

    @Test fun anAbsurdCanvasIsRefused() {
        assertThrows(ClipImportException::class.java) { import(builtFile(width = 50_000.0), "huge.clip") }
    }

    // A 300 × 100 canvas: pass-through folder "group" with raster "ink" (green block 0, masked to x < 128).

    private fun bytes(block: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()
    private fun DataOutputStream.name(text: String) { writeInt(text.length); writeChars(text) }

    private fun attribute(width: Int, height: Int, mode: Int, channels: Int, pixelBytes: Int, initColor: Int): ByteArray {
        val columns = (width + 255) / 256; val rows = (height + 255) / 256
        val parameter = bytes { name("Parameter"); listOf(width, height, columns, rows, mode, 1, channels, pixelBytes).forEach(::writeInt); repeat(12) { writeInt(0) } }
        val init = bytes { name("InitColor"); writeInt(20); writeInt(0); writeInt(initColor); writeInt(0); writeInt(channels) }
        val sizes = bytes { name("BlockSize"); writeInt(12); writeInt(columns * rows); writeInt(channels); repeat(columns * rows) { writeInt(104) } }
        return bytes { writeInt(16); writeInt(parameter.size); writeInt(init.size); writeInt(sizes.size); write(parameter); write(init); write(sizes) }
    }

    private fun payload(blocks: Int, expanded: Int, raw: ByteArray?): ByteArray = bytes {
        repeat(blocks) { index ->
            val z = if (index == 0 && raw != null) Deflater(1).run { setInput(raw); finish(); val out = ByteArray(raw.size + 1024); val n = deflate(out); end(); out.copyOf(n) } else null
            val body = bytes {
                name("BlockDataBeginChunk"); writeInt(index); writeInt(expanded); writeInt(256); writeInt(256); writeInt(if (z == null) 0 else 1)
                if (z != null) { writeInt(z.size + 4); writeInt(Integer.reverseBytes(z.size)); write(z) }
                name("BlockDataEndChunk")
            }
            writeInt(body.size + 4); write(body)
        }
    }

    private fun builtFile(width: Double = 300.0): ByteArray {
        val color = ByteArray(327_680).also { raw -> for (i in 0 until 65_536) { raw[i] = -1; raw[65_536 + i * 4 + 1] = -1 } }
        val alpha = ByteArray(65_536) { if (it % 256 < 128) -1 else 0 }
        val inkId = "extrnlid" + "1".repeat(32); val maskId = "extrnlid" + "2".repeat(32)
        val externals = listOf(inkId to payload(2, 327_680, color), maskId to payload(2, 65_536, alpha))
        fun chunk(type: String, body: ByteArray) = bytes { writeBytes(type); writeLong(body.size.toLong()); write(body) }
        val head = chunk("CHNKHead", bytes { writeLong(256); writeLong(0); writeLong(16); write(ByteArray(16)) })
        var position = 24L + head.size
        val offsets = mutableMapOf<String, Long>()
        val extas = externals.map { (id, data) ->
            chunk("CHNKExta", bytes { writeLong(40); writeBytes(id); writeLong(data.size.toLong()); write(data) }).also { offsets[id] = position; position += it.size }
        }
        val dbFile = File(context.cacheDir, "clip-test-build.sqlite").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.disableWriteAheadLogging()
            db.execSQL("CREATE TABLE Canvas (MainId INTEGER, CanvasUnit INTEGER, CanvasWidth REAL, CanvasHeight REAL, CanvasResolution REAL, CanvasRootFolder INTEGER)")
            db.execSQL("INSERT INTO Canvas VALUES (1, 0, $width, 100.0, 300.0, 2)")
            db.execSQL("CREATE TABLE Layer (MainId INTEGER, LayerName TEXT, LayerType INTEGER, LayerFolder INTEGER, LayerVisibility INTEGER, LayerOpacity INTEGER, " +
                "LayerComposite INTEGER, LayerClip INTEGER, LayerNextIndex INTEGER, LayerFirstChildIndex INTEGER, LayerRenderMipmap INTEGER, LayerLayerMaskMipmap INTEGER)")
            db.execSQL("INSERT INTO Layer VALUES (2, '', 256, 1, 1, 256, 0, 0, 0, 5, 0, 0)")
            db.execSQL("INSERT INTO Layer VALUES (5, 'group', 0, 1, 1, 256, 30, 0, 0, 6, 0, 0)")
            db.execSQL("INSERT INTO Layer VALUES (6, 'ink', 3, 0, 3, 256, 2, 1, 0, 0, 10, 11)")
            db.execSQL("CREATE TABLE Mipmap (MainId INTEGER, BaseMipmapInfo INTEGER)")
            db.execSQL("INSERT INTO Mipmap VALUES (10, 20), (11, 21)")
            db.execSQL("CREATE TABLE MipmapInfo (MainId INTEGER, Offscreen INTEGER)")
            db.execSQL("INSERT INTO MipmapInfo VALUES (20, 30), (21, 31)")
            db.execSQL("CREATE TABLE Offscreen (MainId INTEGER, Attribute BLOB, BlockData BLOB)")
            db.insert("Offscreen", null, ContentValues().apply { put("MainId", 30); put("Attribute", attribute(300, 100, 0x21, 4, 5, 0)); put("BlockData", inkId.toByteArray()) })
            db.insert("Offscreen", null, ContentValues().apply { put("MainId", 31); put("Attribute", attribute(300, 100, 0x01, 0, 1, -1)); put("BlockData", maskId.toByteArray()) })
            // Declared BLOB, stored as TEXT, as CSP does.
            db.execSQL("CREATE TABLE ExternalChunk (ExternalID BLOB, Offset INTEGER)")
            offsets.forEach { (id, offset) -> db.execSQL("INSERT INTO ExternalChunk VALUES ('$id', $offset)") }
        }
        val sqlite = dbFile.readBytes().also { dbFile.delete() }
        val body = bytes { write(head); extas.forEach(::write); write(chunk("CHNKSQLi", sqlite)); write(chunk("CHNKFoot", ByteArray(0))) }
        return bytes { writeBytes("CSFCHUNK"); writeLong(24L + body.size); writeLong(24); write(body) }.also { assertNotNull(it) }
    }
}

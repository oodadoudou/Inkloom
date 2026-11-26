package app.inkloom

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.DocumentKind
import app.inkloom.document.LayerRole
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Aseprite files open as pixel files: an animation as a timed animation folder, a still as its layers. */
@RunWith(AndroidJUnit4::class)
class AsepriteImportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    private fun le(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    private fun chunk(type: Int, body: ByteArray) = le(6) { putInt(6 + body.size); putShort(type.toShort()) } + body

    private fun name(text: String) = le(2) { putShort(text.length.toShort()) } + text.toByteArray()

    /** A layer chunk: [flags] 1 visible, [kind] 0 pixels or 1 group, at [level]. */
    private fun layer(text: String, kind: Int, level: Int, flags: Int = 1) =
        chunk(0x2004, le(16) { putShort(flags.toShort()); putShort(kind.toShort()); putShort(level.toShort()); putShort(0); putShort(0); putShort(0); put(255.toByte()) } + name(text))

    /** A raw RGBA cel of [w] × [h] at ([x], [y]) on layer [index]. */
    private fun cel(index: Int, x: Int, y: Int, w: Int, h: Int, argb: IntArray) = chunk(0x2005,
        le(16 + 4) {
            putShort(index.toShort()); putShort(x.toShort()); putShort(y.toShort()); put(255.toByte()); putShort(0); putShort(0); position(16)
            putShort(w.toShort()); putShort(h.toShort())
        } + ByteArray(w * h * 4).also { bytes ->
            argb.forEachIndexed { i, p -> bytes[i * 4] = (p ushr 16).toByte(); bytes[i * 4 + 1] = (p ushr 8).toByte(); bytes[i * 4 + 2] = p.toByte(); bytes[i * 4 + 3] = (p ushr 24).toByte() }
        })

    private fun linked(index: Int, to: Int) = chunk(0x2005, le(16 + 2) {
        putShort(index.toShort()); putShort(0); putShort(0); put(255.toByte()); putShort(1); putShort(0); position(16); putShort(to.toShort())
    })

    private fun file(width: Int, height: Int, frames: List<Pair<Int, List<ByteArray>>>): ByteArray {
        val out = ByteArrayOutputStream()
        val body = frames.map { (duration, chunks) ->
            val content = chunks.fold(ByteArray(0)) { a, b -> a + b }
            le(16) { putInt(16 + content.size); putShort(0xF1FA.toShort()); putShort(chunks.size.toShort()); putShort(duration.toShort()); position(12); putInt(chunks.size) } + content
        }.fold(ByteArray(0)) { a, b -> a + b }
        out.write(le(128) {
            putInt(128 + body.size); putShort(0xA5E0.toShort()); putShort(frames.size.toShort()); putShort(width.toShort()); putShort(height.toShort())
            putShort(32); putInt(1)
        })
        out.write(body)
        return out.toByteArray()
    }

    private fun import(bytes: ByteArray, name: String): app.inkloom.document.InkDocument {
        val file = File(context.cacheDir, name).apply { writeBytes(bytes) }
        return try { assets.importArtwork(Uri.fromFile(file), name) } finally { file.delete() }
    }

    @Test fun anAnimationOpensAsAPixelFileWithATimedAnimationFolder() {
        val bytes = file(8, 8, listOf(
            100 to listOf(layer("Ink", 0, 0), cel(0, 0, 0, 1, 1, intArrayOf(red))),
            200 to listOf(cel(0, 1, 1, 1, 1, intArrayOf(blue))),
        ))
        val document = import(bytes, "walk.aseprite")
        assertEquals(DocumentKind.PIXEL, document.kind)
        val page = document.pages.single()
        assertTrue(page.pixelArt); assertEquals(8f, page.width)
        val folder = page.layers.single { it.animation != null }
        assertEquals(LayerRole.FOLDER, folder.role)
        val animation = requireNotNull(folder.animation)
        assertEquals("100 ms frames at 10 fps", 10, animation.frameRate)
        assertEquals(listOf(1, 2), animation.cels.map { it.frames })
        val second = assets.loadRasterTileSurface(requireNotNull(page.layers.first { it.id == animation.cels[1].layerId }.rasterTileSurface))
        assertEquals(blue, second.pixelAt(1, 1))
        assertEquals(0, second.pixelAt(0, 0) ushr 24)
    }

    @Test fun aStillKeepsItsLayersAndGroups() {
        val bytes = file(4, 4, listOf(100 to listOf(layer("Body", 1, 0), layer("Ink", 0, 1), cel(1, 0, 0, 1, 1, intArrayOf(red)))))
        val page = import(bytes, "still.ase").pages.single()
        val group = page.layers.single { it.name == "Body" }
        val ink = page.layers.single { it.name == "Ink" }
        assertEquals(LayerRole.FOLDER, group.role)
        assertEquals(group.id, ink.parentId)
        assertTrue("the group sits just above its layer", page.layers.indexOf(group) == page.layers.indexOf(ink) + 1)
        assertEquals(red, assets.loadRasterTileSurface(requireNotNull(ink.rasterTileSurface)).pixelAt(0, 0))
    }

    @Test fun aPixelFileExportsAndReopensAsAseprite() {
        val bytes = file(8, 8, listOf(
            100 to listOf(layer("Ink", 0, 0), cel(0, 0, 0, 1, 1, intArrayOf(red))),
            200 to listOf(cel(0, 1, 1, 1, 1, intArrayOf(blue))),
        ))
        val page = import(bytes, "walk.aseprite").pages.single()
        val out = File(context.cacheDir, "walk-out.aseprite")
        try {
            app.inkloom.document.RasterFormatService(context, assets).export(page, Uri.fromFile(out),
                app.inkloom.document.PageRasterExportOptions(format = app.inkloom.document.RasterFileFormat.ASEPRITE))
            val read = app.inkloom.pixel.AsepriteReader.read(out.readBytes())
            assertEquals(8, read.width)
            assertEquals(listOf(100, 200), read.frames.map { it.durationMs })
            assertEquals(red, read.frames[0].cels.values.single()[0])
            assertEquals(blue, read.frames[1].cels.values.single()[9])
            assertEquals("transparent around the art", 0, read.frames[1].cels.values.single()[0] ushr 24)
        } finally { out.delete() }
    }

    @Test fun aLinkedFrameReusesItsDrawing() {
        val bytes = file(4, 4, listOf(
            100 to listOf(layer("Ink", 0, 0), cel(0, 0, 0, 1, 1, intArrayOf(red))),
            100 to listOf(cel(0, 1, 1, 1, 1, intArrayOf(blue))),
            100 to listOf(linked(0, 0)),
        ))
        val page = import(bytes, "linked.aseprite").pages.single()
        val cels = requireNotNull(page.layers.single { it.animation != null }.animation).cels
        assertEquals(3, cels.size)
        assertEquals("the third frame shows the first frame's drawing", cels[0].layerId, cels[2].layerId)
        assertEquals(2, page.layers.count { it.parentId != null })
    }
}

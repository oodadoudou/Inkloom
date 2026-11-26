package app.inkloom

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.DocumentKind
import app.inkloom.document.LayerRole
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 豆豆速写's pixel canvas hand-over (a zip of project.json and layer PNGs) opens as an Inkloom pixel file. */
@RunWith(AndroidJUnit4::class)
class PixelProjectImportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    private fun png(width: Int, height: Int, color: Int, x: Int, y: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixel(x, y, color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); bitmap.recycle() }.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): File {
        val file = File(context.cacheDir, "sketch-handover.zip")
        ZipOutputStream(file.outputStream()).use { out -> entries.forEach { (name, bytes) -> out.putNextEntry(ZipEntry(name)); out.write(bytes); out.closeEntry() } }
        return file
    }

    @Test fun aStillCanvasKeepsItsLayersAndGroups() {
        val json = """{"id":"a1","name":"Cat","width":6,"height":4,"updatedAt":1,"layers":[
            {"id":1,"name":"Ink","parent":2},{"id":2,"name":"Body","group":true},{"id":3,"name":"Hidden","visible":false}]}"""
        val file = zip("a1/project.json" to json.toByteArray(), "a1/layer-1.png" to png(6, 4, Color.RED, 2, 1), "a1/layer-3.png" to png(6, 4, Color.BLUE, 0, 0))
        try {
            val document = assets.importArtwork(Uri.fromFile(file), "Cat.zip")
            assertEquals(DocumentKind.PIXEL, document.kind)
            val page = document.pages.single()
            assertTrue(page.pixelArt); assertEquals(6f, page.width)
            val ink = page.layers.single { it.name == "Ink" }; val body = page.layers.single { it.name == "Body" }
            assertEquals(LayerRole.FOLDER, body.role); assertEquals(body.id, ink.parentId)
            assertEquals(Color.RED, assets.loadRasterTileSurface(requireNotNull(ink.rasterTileSurface)).pixelAt(2, 1))
            assertEquals(false, page.layers.single { it.name == "Hidden" }.visible)
        } finally { file.delete() }
    }

    @Test fun anAnimatedCanvasBecomesAnAnimationFolder() {
        val json = """{"id":"b2","name":"Run","width":4,"height":4,"updatedAt":1,"frames":2,"fps":8,"durations":[125,250],
            "layers":[{"id":7,"name":"Ink"}]}"""
        val file = zip("project.json" to json.toByteArray(), "layer-7.png" to png(4, 4, Color.RED, 0, 0), "layer-7-f1.png" to png(4, 4, Color.BLUE, 3, 3))
        try {
            val page = assets.importArtwork(Uri.fromFile(file), "Run.zip").pages.single()
            val animation = requireNotNull(page.layers.single { it.animation != null }.animation)
            assertEquals(8, animation.frameRate)
            assertEquals(listOf(1, 2), animation.cels.map { it.frames })
            val second = assets.loadRasterTileSurface(requireNotNull(page.layers.first { it.id == animation.cels[1].layerId }.rasterTileSurface))
            assertEquals(Color.BLUE, second.pixelAt(3, 3))
        } finally { file.delete() }
    }
}

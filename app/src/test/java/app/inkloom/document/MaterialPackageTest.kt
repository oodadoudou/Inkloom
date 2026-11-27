package app.inkloom.document

import app.inkloom.engine.v5.storage.PixelTileArchiveStore
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MaterialPackageTest {
    @Test fun packagesCarryPicturesPixelsAndFoldersIntoAnotherLibrary() {
        val source = Files.createTempDirectory("material-package-source").toFile()
        val target = Files.createTempDirectory("material-package-target").toFile()
        try {
            val picture = File(source, "document-assets/tree.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }
            val raster = raster(source)
            val tree = Material(name = "Tree", kind = MaterialKind.IMAGE, imageAssetPath = picture.absolutePath, imageWidth = 3, imageHeight = 1,
                folder = "Props/Nature", tags = listOf("green"))
            val template = Material(name = "Layout", kind = MaterialKind.TEMPLATE, folder = "Props",
                page = InkPage(layers = defaultInkLayers().map { if (it.id == LayerIds.INK) it.copy(rasterTileSurface = raster) else it }))
            val bytes = ByteArrayOutputStream().also { MaterialPackage(source).export(listOf(tree, template), it, base = "Props") }.toByteArray()

            val imported = MaterialPackage(target).import(ByteArrayInputStream(bytes), into = "Gifts")
            assertEquals(emptyList<String>(), imported.skipped)
            val (newTree, newTemplate) = imported.materials
            assertNotEquals(tree.id, newTree.id)
            assertEquals("Gifts/Nature", newTree.folder)
            assertEquals("Gifts", newTemplate.folder)
            assertEquals(listOf("green"), newTree.tags)
            assertTrue(newTree.imageAssetPath!!.startsWith(target.absolutePath))
            assertTrue(File(newTree.imageAssetPath!!).readBytes().contentEquals(byteArrayOf(1, 2, 3)))
            val restoredRaster = requireNotNull(newTemplate.page!!.layers.first { it.id == LayerIds.INK }.rasterTileSurface)
            assertEquals(0xff112233.toInt(), PixelTileArchiveStore(File(target, "document-assets/pixel-tiles")).load(File(restoredRaster.manifestAssetPath)).pixelAt(3, 4))
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }

    @Test fun aDamagedMaterialIsLeftOutAndTheRestImports() {
        val source = Files.createTempDirectory("material-package-damaged").toFile()
        val target = Files.createTempDirectory("material-package-damaged-target").toFile()
        try {
            val first = File(source, "document-assets/a.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
            val second = File(source, "document-assets/b.png").apply { writeBytes(byteArrayOf(2)) }
            val materials = listOf(first, second).map { Material(name = it.name, kind = MaterialKind.BRUSH_TIP, imageAssetPath = it.absolutePath, imageWidth = 1, imageHeight = 1) }
            val valid = ByteArrayOutputStream().also { MaterialPackage(source).export(materials, it) }.toByteArray()
            val firstEntry = "document-assets/" + PortableArchive.sha256(first) + ".png"
            val rewritten = ByteArrayOutputStream()
            ZipInputStream(ByteArrayInputStream(valid)).use { input -> ZipOutputStream(rewritten).use { output ->
                generateSequence { input.nextEntry }.forEach { entry ->
                    val data = input.readBytes()
                    output.putNextEntry(ZipEntry(entry.name)); output.write(if (entry.name == firstEntry) byteArrayOf(9) else data); output.closeEntry()
                }
            } }
            val imported = MaterialPackage(target).import(ByteArrayInputStream(rewritten.toByteArray()))
            assertEquals(listOf("b.png"), imported.materials.map { it.name })
            assertEquals(MaterialKind.BRUSH_TIP, imported.materials.single().kind)
            assertEquals(listOf("a.png"), imported.skipped)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }

    @Test fun somethingElseIsNotAPackage() {
        val root = Files.createTempDirectory("material-package-other").toFile()
        try {
            val bytes = ByteArrayOutputStream().also { ZipOutputStream(it).use { zip -> zip.putNextEntry(ZipEntry("readme.txt")); zip.write(byteArrayOf(1)); zip.closeEntry() } }.toByteArray()
            assertTrue(runCatching { MaterialPackage(root).import(ByteArrayInputStream(bytes)) }.isFailure)
        } finally { root.deleteRecursively() }
    }

    private fun raster(root: File): RasterTileSurfaceRef {
        val store = PixelTileArchiveStore(File(root, "document-assets/pixel-tiles"))
        val surface = PixelTileSurface(256, 256, surfaceId = "material-surface").also { s -> s.beginWrite("fixture").run { setPixel(3, 4, 0xff112233.toInt()); commit().close() } }
        val manifest = store.save(surface.snapshot())
        val metadata = store.inspect(manifest)
        return RasterTileSurfaceRef(manifest.absolutePath, metadata.surfaceId, metadata.logicalWidth, metadata.logicalHeight, metadata.tileSize, metadata.revision)
    }
}

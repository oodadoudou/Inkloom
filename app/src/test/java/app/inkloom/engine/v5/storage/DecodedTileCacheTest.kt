package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Opening one layer for the canvas, its thumbnail and the navigator must not decode it three times. */
class DecodedTileCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun PixelTileSurface.tile(column: Int, row: Int): IntArray =
        requireNotNull(snapshot().readRgba8Tile(PixelTileKey(column, row)) { it })

    private fun painted(vararg pixels: Pair<Pair<Int, Int>, Int>) = PixelTileSurface(256, 256, tileSize = 128, surfaceId = "layer").apply {
        beginWrite("fixture").run {
            pixels.forEach { (at, colour) -> setPixel(at.first, at.second, colour) }
            commit().close()
        }
    }

    @Test fun twoReadsOfOneLayerShowTheSameTiles() {
        val root = temporary.newFolder("store")
        val manifest = PixelTileArchiveStore(root, DecodedTileCache()).save(painted((3 to 4) to 0xff102030.toInt(), (200 to 130) to 0xff405060.toInt()).snapshot())
        // Stores that have not written the layer themselves, as after the app is opened again:
        // the canvas and a panel each read it through their own.
        val decoded = DecodedTileCache()

        val canvas = PixelTileArchiveStore(root, decoded).load(manifest)
        val thumbnail = PixelTileArchiveStore(root, decoded).load(manifest)

        assertSame(canvas.tile(0, 0), thumbnail.tile(0, 0))
        assertSame(canvas.tile(1, 1), thumbnail.tile(1, 1))
        assertEquals(0xff405060.toInt(), thumbnail.pixelAt(200, 130))
    }

    @Test fun aSavedLayerIsReadBackAsTheLiveTiles() {
        val store = PixelTileArchiveStore(temporary.newFolder("store"), DecodedTileCache())
        val live = painted((3 to 4) to 0xff102030.toInt())

        val reopened = store.load(store.save(live.snapshot()))

        assertSame(live.tile(0, 0), reopened.tile(0, 0))
    }

    @Test fun paintingOnOneReadLeavesTheOtherAsItWas() {
        val root = temporary.newFolder("store")
        val manifest = PixelTileArchiveStore(root, DecodedTileCache()).save(painted((3 to 4) to 0xff102030.toInt()).snapshot())
        val store = PixelTileArchiveStore(root, DecodedTileCache())
        val canvas = store.load(manifest)
        val thumbnail = store.load(manifest)

        canvas.beginWrite("stroke").run {
            setPixel(3, 4, 0xffff0000.toInt())
            commit().close()
        }

        assertEquals(0xffff0000.toInt(), canvas.pixelAt(3, 4))
        assertEquals(0xff102030.toInt(), thumbnail.pixelAt(3, 4))
        assertNotSame(canvas.tile(0, 0), thumbnail.tile(0, 0))
        assertEquals(0xff102030.toInt(), store.load(manifest).pixelAt(3, 4))
    }

    @Test fun tilesWithTheSamePixelsAreOneTile() {
        val root = temporary.newFolder("store")
        val flat = PixelTileSurface(256, 256, tileSize = 128, surfaceId = "flat").apply {
            beginWrite("fill").run {
                for (row in 0 until 2) for (column in 0 until 2) editTile(PixelTileKey(column, row)) { pixels, _ -> pixels.fill(0xff808080.toInt()) }
                commit().close()
            }
        }
        val manifest = PixelTileArchiveStore(root, DecodedTileCache()).save(flat.snapshot())

        val reopened = PixelTileArchiveStore(root, DecodedTileCache()).load(manifest)

        assertEquals(4, reopened.tileCount)
        assertSame(reopened.tile(0, 0), reopened.tile(1, 1))
        assertSame(reopened.tile(0, 0), reopened.tile(1, 0))
    }

    @Test fun aSharedTileDoesNotHideADamagedManifest() {
        val root = temporary.newFolder("store")
        val manifest = PixelTileArchiveStore(root, DecodedTileCache()).save(painted((3 to 4) to 0xff102030.toInt()).snapshot())
        val store = PixelTileArchiveStore(root, DecodedTileCache())
        val held = store.load(manifest)
        val blob = File(root, "blobs").listFiles().orEmpty().single()

        blob.writeBytes(blob.readBytes().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() })

        // The tile is still held, so this read is the shared copy and stays correct.
        assertEquals(0xff102030.toInt(), store.load(manifest).pixelAt(3, 4))
        assertEquals(0xff102030.toInt(), held.pixelAt(3, 4))
        // A store with nothing decoded reads the file and refuses it.
        assertThrows(IllegalArgumentException::class.java) { PixelTileArchiveStore(root, DecodedTileCache()).load(manifest) }
    }

    @Test fun aManifestChangedOnDiskIsReadAgain() {
        val root = temporary.newFolder("store")
        val store = PixelTileArchiveStore(root, DecodedTileCache())
        val manifest = store.save(painted((3 to 4) to 0xff102030.toInt()).snapshot())
        // Read once, so the checked manifest is remembered.
        assertEquals(0xff102030.toInt(), store.load(manifest).pixelAt(3, 4))
        assertEquals(1, store.inspect(manifest).tileCount)

        manifest.writeText(manifest.readText().replace("inkloom-pixel-tiles-v5", "some-other-format"))

        assertThrows(IllegalArgumentException::class.java) { store.load(manifest) }
        assertThrows(IllegalArgumentException::class.java) { store.inspect(manifest) }
    }
}

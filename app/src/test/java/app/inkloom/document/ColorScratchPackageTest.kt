package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A file sent as a package keeps its colour scratch pad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ColorScratchPackageTest {
    private val width = 384
    private val height = 192

    @Test fun aPackageBringsThePadBackPixelForPixel() {
        val assets = DocumentAssetService(RuntimeEnvironment.getApplication())
        val pixels = IntArray(width * height).also { pad ->
            for (y in 20 until 90) for (x in 30 until 200) pad[y * width + x] = 0xff2050c0.toInt()
            for (y in 60 until 180) for (x in 150 until 380) pad[y * width + x] = 0x80601010.toInt()
        }
        val saved = assets.saveColorScratch(ColorScratchCodec.encode(width, height, pixels))
        val document = InkDocument(title = "Pad", pages = listOf(InkPage(title = "Page")), colorScratchPath = saved)

        val packed = ByteArrayOutputStream().also { assets.exportBundle(document, it) }.toByteArray()
        // The pad can only come back out of the package.
        assertTrue(File(saved).delete())
        val opened = assets.importBundle(ByteArrayInputStream(packed))

        val path = requireNotNull(opened.colorScratchPath)
        assertArrayEquals(pixels, ColorScratchCodec.decode(File(path).readBytes(), width, height))
    }

    @Test fun aPackageOfAFileWithoutAPadHasNone() {
        val assets = DocumentAssetService(RuntimeEnvironment.getApplication())
        val packed = ByteArrayOutputStream().also { assets.exportBundle(InkDocument(title = "Plain", pages = listOf(InkPage(title = "Page"))), it) }.toByteArray()
        assertNull(assets.importBundle(ByteArrayInputStream(packed)).colorScratchPath)
    }
}

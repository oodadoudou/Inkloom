package app.inkloom.document

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ManyLayersTest {
    @Test fun aPsdWithMoreThan512LayersExportsAndOpens() {
        // 300 layers in 150 folders: each folder is two PSD entries, 600 in all.
        val layers = (0 until 150).flatMap { folder ->
            listOf(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3),
                PsdRasterCodec.Layer("a$folder", width = 1, height = 1, pixels = intArrayOf(-1)),
                PsdRasterCodec.Layer("b$folder", width = 1, height = 1, pixels = intArrayOf(-1)),
                PsdRasterCodec.Layer("Folder $folder", section = 1))
        }
        val file = File.createTempFile("many-layers", ".psd")
        try {
            file.outputStream().use { PsdRasterCodec.write(it, 2, 2, layers) { _, row -> row.fill(-1) } }
            assertEquals(600, PsdRasterCodec.read(file).layers.size)
        } finally { file.delete() }
    }
}

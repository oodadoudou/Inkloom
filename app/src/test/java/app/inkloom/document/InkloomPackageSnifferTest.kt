package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InkloomPackageSnifferTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip -> entries.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.encodeToByteArray()); zip.closeEntry() } }
    }.toByteArray()

    private fun isPackage(bytes: ByteArray) = InkloomPackageSniffer.isPackage(bytes.inputStream())

    @Test fun aPackageIsRecognisedWhateverItIsCalled() {
        val manifest = DocumentCheckpointCodec.encode(InkDocument(title = "Shared"))
        assertTrue(isPackage(zip("manifest.json" to manifest, "assets/a.png" to "x")))
    }

    @Test fun otherZipsAndFilesAreNotPackages() {
        assertFalse("library backup", isPackage(zip("manifest.json" to """{"formatVersion":5,"documents":[]}""", "preferences.json" to "{}")))
        assertFalse("pixel canvas", isPackage(zip("project.json" to "{}")))
        assertFalse("layered stack", isPackage(zip("mimetype" to "image/openraster", "stack.xml" to "<image/>")))
        assertFalse("not a zip", isPackage("%PDF-1.7".encodeToByteArray()))
    }
}

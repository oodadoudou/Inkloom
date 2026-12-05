package app.inkloom.document

import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TruncatedLayeredZipTest {
    @Test fun aCutOffOpenRasterFileSaysItIsDamaged() {
        val context = RuntimeEnvironment.getApplication()
        val whole = File.createTempFile("layered", ".ora").apply {
            ZipOutputStream(outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("mimetype")); zip.write("image/openraster".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("stack.xml")); zip.write(ByteArray(50_000) { 'a'.code.toByte() }); zip.closeEntry()
            }
        }
        val cut = File.createTempFile("cut", ".ora").apply { writeBytes(whole.readBytes().let { it.copyOf(it.size / 2) }) }
        try {
            val message = runCatching { RasterFormatService(context, DocumentAssetService(context)).import(Uri.fromFile(cut), "cut.ora") }
                .exceptionOrNull()?.message.orEmpty()
            assertTrue(message, message.contains("truncated or damaged"))
        } finally { whole.delete(); cut.delete() }
    }
}

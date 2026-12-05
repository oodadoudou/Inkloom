package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class TruncatedPackageTest {
    @Test fun aCutOffInkloomPackageSaysItIsDamaged() {
        val assets = DocumentAssetService(RuntimeEnvironment.getApplication())
        val document = InkDocument(title = "Package", pages = List(40) { InkPage(title = "Page $it") })
        val whole = ByteArrayOutputStream().also { assets.exportBundle(document, it) }.toByteArray()
        val messages = listOf(whole.size / 3, whole.size / 2, whole.size * 9 / 10).map { cut ->
            runCatching { assets.importBundle(ByteArrayInputStream(whole.copyOf(cut))) }.exceptionOrNull()?.message.orEmpty()
        }
        assertTrue(messages.toString(), messages.all { it.contains("truncated or damaged") })
    }
}

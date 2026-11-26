package app.inkloom

import androidx.test.core.app.ApplicationProvider
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import java.io.File

/**
 * Exports [document] as a bundle file and imports it back. A file, not memory: bundles carry every
 * brush source, and the brush-import tests leave tens of megabytes of those behind.
 */
fun DocumentAssetService.roundTripBundle(document: InkDocument): InkDocument {
    val cache = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir
    val file = File.createTempFile("bundle", ".inkloom", cache)
    return try {
        file.outputStream().use { exportBundle(document, it) }
        file.inputStream().use(::importBundle)
    } finally {
        file.delete()
    }
}

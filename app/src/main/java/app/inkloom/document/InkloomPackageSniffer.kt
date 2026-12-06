package app.inkloom.document

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Tells an Inkloom package from other zips (library backups, pixel canvases, layered stacks) by
 * what it holds, whatever the file is called: its manifest.json is a document checkpoint.
 */
internal object InkloomPackageSniffer {
    private const val MANIFEST = "manifest.json"
    private const val MARKER = "\"format\":\"inkloom-document-"
    private const val HEAD_BYTES = 256
    private const val MAX_ENTRIES = 64

    fun isPackage(input: InputStream): Boolean = runCatching {
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.take(MAX_ENTRIES).firstOrNull { it.name == MANIFEST }
                ?: return@use false
            val head = ByteArray(HEAD_BYTES)
            var read = 0
            while (read < head.size) {
                val count = zip.read(head, read, head.size - read)
                if (count < 0) break
                read += count
            }
            head.decodeToString(0, read).trimStart().startsWith("{$MARKER")
        }
    }.getOrDefault(false)
}

package app.inkloom.document

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Small index files (a store's list) written whole, then put in place over the old one. */
internal object IndexFiles {
    /**
     * Writes [text] to [index] through a temporary file. `File.renameTo` does not replace an
     * existing file on every system, so the move replaces it explicitly.
     */
    fun write(index: File, text: String, failure: String) {
        index.parentFile?.mkdirs()
        val temporary = File(index.parentFile, "${index.name}.tmp")
        try {
            temporary.writeText(text)
            try {
                Files.move(temporary.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), index.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: java.io.IOException) {
            throw IllegalStateException(failure, error)
        } finally {
            temporary.delete()
        }
    }
}

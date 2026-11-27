package app.inkloom.document.clip

import java.io.File
import java.io.RandomAccessFile

/**
 * A user-facing import failure with both wordings, so the import dialog can show the reader's
 * language. The English text is also the exception message for logs.
 */
class ClipImportException(val english: String, val chinese: String, cause: Throwable? = null) :
    IllegalArgumentException(english, cause)

internal fun clipFailure(english: String, chinese: String, cause: Throwable? = null): Nothing =
    throw ClipImportException(english, chinese, cause)

/** One `CHNKExta` chunk: [offset] is its 16-byte chunk header, the payload is [dataOffset] + [dataSize]. */
data class ClipExternalChunk(val id: String, val offset: Long, val dataOffset: Long, val dataSize: Long)

/**
 * The CSFCHUNK container of a Clip Studio Paint `.clip` file (layout in docs/clip-psd-format.md §2).
 * All integers are big-endian. Only the chunk index is held in memory; pixel payloads and the
 * SQLite body are read from the file on demand.
 */
class ClipContainer private constructor(
    val file: File,
    val sqliteOffset: Long,
    val sqliteLength: Long,
    val externalChunks: Map<String, ClipExternalChunk>,
) {
    /** Copies the embedded SQLite database to [target] without loading it into memory. */
    fun extractDatabase(target: File) {
        RandomAccessFile(file, "r").use { input ->
            input.seek(sqliteOffset)
            target.outputStream().use { output ->
                val buffer = ByteArray(COPY_BUFFER)
                var left = sqliteLength
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (n < 0) clipFailure("The Clip Studio file is truncated.", "Clip Studio 文件不完整。")
                    output.write(buffer, 0, n); left -= n
                }
            }
        }
    }

    /**
     * The chunk the database names by [id]. When the database also gives an [expectedOffset]
     * (`ExternalChunk.Offset`), it must point at the same chunk, or the file is inconsistent.
     */
    fun chunk(id: String, expectedOffset: Long? = null): ClipExternalChunk? {
        val chunk = externalChunks[id] ?: return null
        if (expectedOffset != null && expectedOffset != chunk.offset) {
            clipFailure("The Clip Studio file's layer data is inconsistent.", "Clip Studio 文件的图层数据不一致。")
        }
        return chunk
    }

    companion object {
        private val MAGIC = "CSFCHUNK".toByteArray(Charsets.US_ASCII)
        private const val FILE_HEADER = 24L
        private const val CHUNK_HEADER = 16L
        private const val EXTERNAL_ID_LENGTH = 40L
        private const val COPY_BUFFER = 64 * 1024
        /** Generous upper bounds: real files are tens of megabytes with a few thousand chunks. */
        const val MAX_FILE_BYTES = 1_073_741_824L
        const val MAX_CHUNKS = 65_536
        const val MAX_DATABASE_BYTES = 536_870_912L

        /** True when [file] starts with the `CSFCHUNK` magic, whatever its name or MIME type. */
        fun isClip(file: File): Boolean = runCatching {
            RandomAccessFile(file, "r").use { input ->
                if (input.length() < MAGIC.size) return false
                val head = ByteArray(MAGIC.size); input.readFully(head); head.contentEquals(MAGIC)
            }
        }.getOrDefault(false)

        fun isClipHeader(head: ByteArray): Boolean = head.size >= MAGIC.size && head.copyOf(MAGIC.size).contentEquals(MAGIC)

        fun open(file: File): ClipContainer = RandomAccessFile(file, "r").use { input ->
            val length = input.length()
            if (length < FILE_HEADER + CHUNK_HEADER || !isClip(file)) {
                clipFailure("This is not a Clip Studio file.", "这不是 Clip Studio 文件。")
            }
            if (length > MAX_FILE_BYTES) clipFailure("The Clip Studio file is larger than 1 GB.", "Clip Studio 文件超过 1 GB。")
            input.seek(MAGIC.size.toLong())
            val declaredSize = input.readLong()
            val firstChunk = input.readLong()
            if (declaredSize != length) clipFailure("The Clip Studio file is truncated or damaged.", "Clip Studio 文件不完整或已损坏。")
            if (firstChunk < FILE_HEADER || firstChunk > length - CHUNK_HEADER) corrupt()
            var offset = firstChunk
            var sqlite: Pair<Long, Long>? = null
            var sawHead = false
            var sawFoot = false
            val chunks = linkedMapOf<String, ClipExternalChunk>()
            var count = 0
            while (offset <= length - CHUNK_HEADER) {
                if (++count > MAX_CHUNKS) corrupt()
                input.seek(offset)
                val type = ByteArray(8).also(input::readFully).toString(Charsets.US_ASCII)
                val bodyLength = input.readLong()
                val body = offset + CHUNK_HEADER
                if (bodyLength < 0 || bodyLength > length - body) corrupt()
                when (type) {
                    "CHNKHead" -> { if (bodyLength < 24) corrupt(); sawHead = true }
                    "CHNKExta" -> {
                        if (bodyLength < 8 + EXTERNAL_ID_LENGTH + 8) corrupt()
                        if (input.readLong() != EXTERNAL_ID_LENGTH) corrupt()
                        val id = ByteArray(EXTERNAL_ID_LENGTH.toInt()).also(input::readFully).toString(Charsets.US_ASCII)
                        val dataSize = input.readLong()
                        val dataOffset = body + 8 + EXTERNAL_ID_LENGTH + 8
                        if (dataSize < 0 || dataSize > bodyLength - (8 + EXTERNAL_ID_LENGTH + 8)) corrupt()
                        if (chunks.put(id, ClipExternalChunk(id, offset, dataOffset, dataSize)) != null) corrupt()
                    }
                    "CHNKSQLi" -> {
                        if (sqlite != null) corrupt()
                        if (bodyLength > MAX_DATABASE_BYTES) clipFailure("The Clip Studio file's layer database is too large.", "Clip Studio 文件的图层数据库过大。")
                        sqlite = body to bodyLength
                    }
                    "CHNKFoot" -> { sawFoot = true }
                    // Chunk types this reader does not know are skipped; their length is still validated.
                }
                if (sawFoot) break
                offset = body + bodyLength
            }
            val database = sqlite
            if (!sawHead || database == null) corrupt()
            if (!sawFoot) clipFailure("The Clip Studio file is truncated.", "Clip Studio 文件不完整。")
            ClipContainer(file, database.first, database.second, chunks)
        }

        private fun corrupt(): Nothing = clipFailure("The Clip Studio file is damaged.", "Clip Studio 文件已损坏。")
    }
}

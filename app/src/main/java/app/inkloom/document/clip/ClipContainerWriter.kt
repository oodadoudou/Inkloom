package app.inkloom.document.clip

import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.UUID

/**
 * Writes the CSFCHUNK container (§2), the writing side of [ClipContainer]. External chunks are
 * spooled to one file as they are made, so their offsets are known before the database is
 * written; [finish] then streams header, chunks, database and footer to the destination.
 */
class ClipContainerWriter(directory: File) : AutoCloseable {
    private val spool = File.createTempFile("clip-chunks-", ".bin", directory)
    private val output = DataOutputStream(BufferedOutputStream(FileOutputStream(spool), 1 shl 16))
    private var written = 0L
    private var closed = false
    private val chunks = mutableListOf<ClipExternalChunk>()

    /** Every chunk written so far, with its absolute offset in the finished file. */
    val externalChunks: List<ClipExternalChunk> get() = chunks.toList()

    /** Appends [payload] as one `CHNKExta` chunk named [id]; returns its absolute chunk offset. */
    fun addChunk(id: String, payload: File): Long {
        check(!closed)
        require(id.length == EXTERNAL_ID_LENGTH && id.startsWith(EXTERNAL_PREFIX)) { "Malformed external id" }
        val size = payload.length()
        val offset = FIRST_CHUNK_OFFSET + written
        output.writeBytes("CHNKExta")
        output.writeLong(8L + EXTERNAL_ID_LENGTH + 8L + size)
        output.writeLong(EXTERNAL_ID_LENGTH.toLong())
        output.writeBytes(id)
        output.writeLong(size)
        payload.inputStream().use { it.copyTo(output, 1 shl 16) }
        written += CHUNK_HEADER + 8 + EXTERNAL_ID_LENGTH + 8 + size
        chunks += ClipExternalChunk(id, offset, offset + CHUNK_HEADER + 8 + EXTERNAL_ID_LENGTH + 8, size)
        return offset
    }

    /** Writes the whole file to [destination] with [database] as its `CHNKSQLi` body. */
    fun finish(database: File, destination: OutputStream) {
        output.close(); closed = true
        val sqliteOffset = FIRST_CHUNK_OFFSET + written
        val total = sqliteOffset + CHUNK_HEADER + database.length() + CHUNK_HEADER
        val out = DataOutputStream(BufferedOutputStream(destination, 1 shl 16))
        out.writeBytes(MAGIC); out.writeLong(total); out.writeLong(FILE_HEADER)
        out.writeBytes("CHNKHead"); out.writeLong(HEAD_BODY)
        out.writeLong(256); out.writeLong(sqliteOffset); out.writeLong(16)
        // The file id is renewed on every save; a reused id shows a cached old picture on open.
        out.write(ByteArray(16).also(SecureRandom()::nextBytes))
        spool.inputStream().use { it.copyTo(out, 1 shl 16) }
        out.writeBytes("CHNKSQLi"); out.writeLong(database.length())
        database.inputStream().use { it.copyTo(out, 1 shl 16) }
        out.writeBytes("CHNKFoot"); out.writeLong(0)
        out.flush()
    }

    override fun close() {
        if (!closed) { closed = true; runCatching { output.close() } }
        spool.delete()
    }

    companion object {
        const val MAGIC = "CSFCHUNK"
        const val FILE_HEADER = 24L
        const val CHUNK_HEADER = 16L
        const val HEAD_BODY = 40L
        const val EXTERNAL_ID_LENGTH = 40
        const val EXTERNAL_PREFIX = "extrnlid"
        const val FIRST_CHUNK_OFFSET = FILE_HEADER + CHUNK_HEADER + HEAD_BODY

        /** A fresh external id: `extrnlid` and 32 uppercase hex digits, as .clip names them. */
        fun newExternalId(): String = EXTERNAL_PREFIX + UUID.randomUUID().toString().replace("-", "").uppercase()
    }
}

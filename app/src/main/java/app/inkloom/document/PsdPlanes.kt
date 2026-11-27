package app.inkloom.document

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * [count] channel planes of [rowBytes] × [rows], each row PackBits-compressed into its own
 * temporary file as it arrives, so memory holds one row per plane.
 */
internal class PsdPlanes(private val count: Int, private val rowBytes: Int, private val rows: Int,
                         private val format: PsdFormat, directory: File?) : Closeable {
    val counts = Array(count) { IntArray(rows) }
    private val files = List(count) { File.createTempFile("psd-plane-", ".bin", directory) }
    private val streams = files.map { BufferedOutputStream(FileOutputStream(it), BUFFER) }

    /** Asks [row] for every row of every plane, top first. */
    fun fill(row: (Int, Array<ByteArray>) -> Unit) {
        val buffers = Array(count) { ByteArray(rowBytes) }
        val packed = ByteArray(PackBits.maxEncodedSize(rowBytes))
        for (y in 0 until rows) {
            row(y, buffers)
            for (p in 0 until count) {
                val n = PackBits.encode(buffers[p], rowBytes, packed)
                streams[p].write(packed, 0, n); counts[p][y] = n
            }
        }
        streams.forEach(OutputStream::close)
    }

    /** Each plane as a channel: compression flag, row counts, rows. Returns each channel's length. */
    fun writeChannels(out: DataOutputStream): List<Long> = (0 until count).map { p ->
        out.writeShort(RLE); counts[p].forEach { format.writeRowCount(out, it) }; copyData(p, out)
        2L + format.rowCountBytes.toLong() * rows + files[p].length()
    }

    /** The merged image: one compression flag, every row count of every plane, then their rows. */
    fun writeImage(out: DataOutputStream) {
        out.writeShort(RLE)
        for (p in 0 until count) counts[p].forEach { format.writeRowCount(out, it) }
        for (p in 0 until count) copyData(p, out)
    }

    private fun copyData(plane: Int, out: OutputStream) { files[plane].inputStream().use { it.copyTo(out, BUFFER) } }

    override fun close() {
        streams.forEach { runCatching { it.close() } }
        files.forEach(File::delete)
    }

    companion object {
        const val BUFFER = 1 shl 16
        private const val RLE = 1
    }
}

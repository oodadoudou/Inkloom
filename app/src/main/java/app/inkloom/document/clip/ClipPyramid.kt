package app.inkloom.document.clip

import java.io.File

/** Premultiplied ARGB of a canvas-sized surface: fills [out] with [rows] rows from [top], [width] wide. */
fun interface ClipArgbSource {
    fun readRows(top: Int, rows: Int, width: Int, out: IntArray)
}

/** 8-bit alpha of a canvas-sized mask: fills [out] with [rows] rows from [top], [width] wide. */
fun interface ClipAlphaSource {
    fun readRows(top: Int, rows: Int, width: Int, out: ByteArray)
}

/**
 * The mip chain of one surface (§3.8), written level by level into chunk payloads while holding
 * only one 256-row strip per level: each finished strip is encoded, then halved (2 × 2 box
 * average, premultiplied, sizes rounded down) into the next level's strip.
 */
class ClipPyramid(
    width: Int,
    height: Int,
    private val kind: ClipPixelKind,
    private val directory: File,
) {
    val levels: List<Pair<Int, Int>> = levelSizes(width, height)
    private val strips = levels.map { (w, _) -> IntArray(BLOCK * w) }

    fun encodeArgb(source: ClipArgbSource): List<ClipEncodedLevel> = encode { top, rows, out -> source.readRows(top, rows, levels[0].first, out) }

    fun encodeAlpha(source: ClipAlphaSource): List<ClipEncodedLevel> {
        val alpha = ByteArray(BLOCK * levels[0].first)
        return encode { top, rows, out ->
            source.readRows(top, rows, levels[0].first, alpha)
            for (i in 0 until rows * levels[0].first) out[i] = (alpha[i].toInt() and 255) shl 24
        }
    }

    private fun encode(read: (top: Int, rows: Int, out: IntArray) -> Unit): List<ClipEncodedLevel> {
        val files = levels.indices.map { File.createTempFile("clip-level-$it-", ".bin", directory) }
        val writers = levels.indices.map { ClipLevelWriter(levels[it].first, levels[it].second, kind, files[it]) }
        try {
            val height = levels[0].second
            for (strip in 0 until stripCount(height)) {
                val rows = minOf(BLOCK, height - strip * BLOCK)
                read(strip * BLOCK, rows, strips[0])
                flush(writers, 0, strip, rows)
            }
            return writers.map(ClipLevelWriter::finish)
        } catch (failure: Throwable) {
            writers.forEach(ClipLevelWriter::close)
            files.forEach(File::delete)
            throw failure
        }
    }

    private fun flush(writers: List<ClipLevelWriter>, level: Int, index: Int, rows: Int) {
        writers[level].writeBlockRow(index, strips[level], rows)
        val next = level + 1
        if (next >= levels.size) return
        val (width, height) = levels[level]
        val (nextWidth, nextHeight) = levels[next]
        val nextIndex = index / 2
        if (nextIndex >= stripCount(nextHeight)) return
        val offset = (index % 2) * HALF
        // A side of 1 px stays 1 px, so an odd last row is paired with itself.
        val count = minOf((rows + 1) / 2, nextHeight - nextIndex * BLOCK - offset).coerceAtLeast(0)
        halve(strips[level], width, rows, strips[next], nextWidth, offset, count)
        if (index % 2 == 1 || index == stripCount(height) - 1) flush(writers, next, nextIndex, offset + count)
    }

    private fun halve(source: IntArray, sourceWidth: Int, sourceRows: Int, target: IntArray, targetWidth: Int, offset: Int, count: Int) {
        for (y in 0 until count) {
            val a = 2 * y * sourceWidth
            val b = if (2 * y + 1 < sourceRows) a + sourceWidth else a
            val out = (offset + y) * targetWidth
            for (x in 0 until targetWidth) {
                val i = 2 * x; val j = minOf(i + 1, sourceWidth - 1)
                target[out + x] = average(source[a + i], source[a + j], source[b + i], source[b + j])
            }
        }
    }

    companion object {
        const val BLOCK = ClipOffscreenAttribute.BLOCK
        private const val HALF = BLOCK / 2
        private const val SMALLEST = 128
        private const val MIN_LEVELS = 4
        private const val MAX_LEVELS = 16

        /**
         * the format notes' rule for new layers: halve (rounding down) until both sides are at most
         * 128 px, with at least four levels. The template's 1000 px canvas has 1000, 500, 250, 125.
         */
        fun levelSizes(width: Int, height: Int): List<Pair<Int, Int>> {
            require(width > 0 && height > 0)
            val sizes = mutableListOf(width to height)
            while (sizes.size < MAX_LEVELS) {
                val (w, h) = sizes.last()
                if (sizes.size >= MIN_LEVELS && maxOf(w, h) <= SMALLEST) break
                if (w == 1 && h == 1) break
                sizes += maxOf(1, w / 2) to maxOf(1, h / 2)
            }
            return sizes
        }

        fun stripCount(height: Int) = (height + BLOCK - 1) / BLOCK

        fun average(p: Int, q: Int, r: Int, s: Int): Int {
            if ((p or q or r or s) == 0) return 0
            fun channel(shift: Int) = ((p ushr shift and 255) + (q ushr shift and 255) + (r ushr shift and 255) + (s ushr shift and 255) + 2) shr 2
            return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
    }
}

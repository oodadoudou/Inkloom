package app.inkloom.document

/** Apple PackBits run-length encoding, as PSD and TIFF use for each image row. */
object PackBits {
    /** The largest encoded size of a [length]-byte row. */
    fun maxEncodedSize(length: Int): Int = length + (length + 127) / 128 + 1

    /** Encodes [source][0, length) into [target] and returns the encoded byte count. */
    fun encode(source: ByteArray, length: Int, target: ByteArray): Int {
        require(length in 0..source.size && target.size >= maxEncodedSize(length))
        var i = 0; var out = 0
        while (i < length) {
            var run = 1
            while (i + run < length && run < 128 && source[i + run] == source[i]) run++
            if (run >= 2) {
                target[out++] = (1 - run).toByte(); target[out++] = source[i]; i += run
            } else {
                // A literal stretch only stops for a run of three or more, which saves a byte.
                var end = i + 1
                while (end < length && end - i < 128 &&
                    !(end + 2 < length && source[end] == source[end + 1] && source[end] == source[end + 2])) end++
                target[out++] = (end - i - 1).toByte()
                source.copyInto(target, out, i, end); out += end - i; i = end
            }
        }
        return out
    }
}

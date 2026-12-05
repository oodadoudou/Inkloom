package app.inkloom.document

/** The message for a file that ends early or holds sizes past its end. */
internal fun damagedFileMessage(kind: String) = "The $kind file is truncated or damaged"

/**
 * Runs a file reader; a read past the end or outside the data (which carries no message) becomes
 * an [IllegalArgumentException] saying the [kind] file is truncated or damaged.
 */
internal inline fun <T> readingFile(kind: String, read: () -> T): T = try {
    read()
} catch (e: java.io.EOFException) {
    throw IllegalArgumentException(damagedFileMessage(kind), e)
} catch (e: java.util.zip.ZipException) {
    throw IllegalArgumentException(damagedFileMessage(kind), e)
} catch (e: java.nio.BufferUnderflowException) {
    throw IllegalArgumentException(damagedFileMessage(kind), e)
} catch (e: IndexOutOfBoundsException) {
    throw IllegalArgumentException(damagedFileMessage(kind), e)
} catch (e: NegativeArraySizeException) {
    throw IllegalArgumentException(damagedFileMessage(kind), e)
}

/** A file that opened but not wholly as saved, in the user's two languages. */
data class ImportWarning(val english: String, val chinese: String)

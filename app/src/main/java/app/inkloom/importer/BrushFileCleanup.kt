package app.inkloom.importer

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Finds the brush files nothing uses any more: the source files and images imports left behind for
 * brushes that were deleted since. A file stays while anything the app keeps names it: a brush, its
 * earlier versions or its lock, or a line in a file that was painted with it, in the trash and in
 * automatic backups too.
 *
 * [filesDir] is searched for those names as text, so whatever keeps a brush by its path counts
 * without being listed here. [preferences] are the texts in the app's saved preferences.
 */
class BrushFileCleanup(
    private val filesDir: File,
    private val preferences: () -> Sequence<String>,
) {
    /** The files to delete. Throws when something that may name a brush file cannot be read: then nothing is known to be unused. */
    fun unused(): List<File> {
        val owned = OWNED.map { File(filesDir, it) }
        // Listed first, so a file an import adds meanwhile is never among them.
        val files = owned.flatMap { folder -> folder.walkTopDown().filter(File::isFile).map { file -> file to "${folder.name}/${file.relativeTo(folder).invariantSeparatorsPath}" } }
            .filter { (_, key) -> key.all(::plain) }
        if (files.isEmpty()) return emptyList()
        val named = BrushFileMentions(OWNED.toSet())
        preferences().forEach { named.read(it.byteInputStream()) }
        filesDir.walkTopDown().onEnter { it !in owned }.filter(File::isFile).forEach { read(it, named) }
        return files.filterNot { (_, key) -> key in named.keys }.map { it.first }
    }

    private fun read(file: File, named: BrushFileMentions) {
        val head = try { file.inputStream().use { input -> ByteArray(SNIFFED).let { it.copyOf(input.read(it).coerceAtLeast(0)) } } }
            // A temporary file renamed since: what it became is read under its own name or was read already.
            catch (failure: java.io.FileNotFoundException) { if (file.exists()) throw failure else return }
        if (head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) {
            // Automatic backups: their manifests name the brushes of their lines. A damaged one restores nothing.
            runCatching { ZipFile(file) }.getOrNull()?.use { zip ->
                zip.entries().asSequence().filter { it.name.endsWith(".json") }.forEach { entry -> zip.getInputStream(entry).use(named::read) }
            }
            return
        }
        // Pictures, tiles and fonts hold zero bytes early on; text never does.
        if (head.none { it == 0.toByte() }) try { file.inputStream().use(named::read) }
            catch (failure: java.io.FileNotFoundException) { if (file.exists()) throw failure }
    }

    companion object {
        /** The folders brush imports and the brush editor write, inside the app's files. */
        val OWNED = listOf("brush-sources", "brush-assets", "abr-assets", "procreate-assets", "inkloom-brush-assets")
        private const val SNIFFED = 512

        /** Whether imports use [char] in file names; a name with any other is not one of theirs and stays. */
        internal fun plain(char: Char) = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char in "._-/"

        fun of(context: Context): BrushFileCleanup {
            val folder = File(context.applicationInfo.dataDir, "shared_prefs")
            return BrushFileCleanup(context.filesDir) {
                folder.listFiles().orEmpty().asSequence().filter { it.extension == "xml" }.flatMap { file ->
                    val values = context.getSharedPreferences(file.nameWithoutExtension, Context.MODE_PRIVATE).all.values
                    // A damaged file reads as empty; what it says still counts.
                    if (values.isEmpty()) sequenceOf(file.readText())
                    else values.asSequence().flatMap { value -> (value as? Set<*>)?.asSequence()?.filterIsInstance<String>() ?: sequenceOf(value.toString()) }
                }
            }
        }
    }
}

/** Collects the files of [folders] that a text names, as "folder/rest of the path", however deep the path is quoted. */
internal class BrushFileMentions(private val folders: Set<String>) {
    val keys = hashSetOf<String>()

    fun read(input: InputStream) {
        val word = StringBuilder()
        val path = StringBuilder()
        var inPath = false
        val buffer = ByteArray(1 shl 16)
        fun end() { keys += path.toString(); path.setLength(0); inPath = false; word.setLength(0) }
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            for (index in 0 until count) {
                val char = (buffer[index].toInt() and 0xFF).toChar()
                // JSON inside JSON writes a slash as \/ and a quote as \".
                if (char == '\\') continue
                if (inPath) {
                    if (BrushFileCleanup.plain(char)) path.append(char) else end()
                } else if (char == '/') {
                    if (word.length <= LONGEST && word.toString() in folders) { path.append(word).append('/'); inPath = true }
                    word.setLength(0)
                } else if (char in 'a'..'z' || char == '-') word.append(char) else word.setLength(0)
            }
        }
        if (inPath) end()
    }

    private companion object { const val LONGEST = 32 }
}

/** Whether brushes were deleted since the last cleanup. True at first, for what earlier versions left behind. */
class BrushCleanupFlag(context: Context) {
    private val preferences = context.getSharedPreferences("inkloom_brush_cleanup", Context.MODE_PRIVATE)
    var pending: Boolean
        get() = preferences.getBoolean(PENDING, true)
        set(value) = preferences.edit().putBoolean(PENDING, value).apply()

    private companion object { const val PENDING = "pending" }
}

/** Drops what is kept for going back to earlier states of the brushes [ids], after they were deleted. */
fun forgetBrushHistories(context: Context, ids: Set<String>) {
    BrushVersionHistoryStore(context).clear(ids)
    BrushInitialStateStore(context).forget(ids)
    BrushLockStore(context).let { locks -> ids.forEach(locks::forget) }
}

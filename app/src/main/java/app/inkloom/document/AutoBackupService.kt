package app.inkloom.document

import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/** One automatic backup of a file, restorable from Settings. */
data class AutoBackupEntry(val documentId: String, val title: String, val createdAt: Long, val file: File)

/**
 * Unattended local backups, as Clip Studio's automatic backup: files changed since their last
 * backup are written as Inkloom packages under `<root>/<documentId>/<time>.zip`, keeping the newest
 * generations of each. A failed backup leaves the file marked so the next run tries again.
 */
class AutoBackupService(private val root: File, private val export: (InkDocument, OutputStream) -> Unit) {
    private val changed: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply {
        // Files changed before a kill are still owed a backup.
        runCatching { File(root, PENDING).takeIf(File::isFile)?.readLines()?.filter(SAFE_ID::matches)?.let(::addAll) }
    }

    fun markChanged(documentId: String) { if (changed.add(documentId)) savePending() }

    /** The changed list on disk, so a kill before the next run does not forget it. */
    @Synchronized private fun savePending() {
        runCatching {
            root.mkdirs()
            val temporary = File(root, "$PENDING.tmp")
            temporary.writeText(changed.joinToString("\n"))
            check(temporary.renameTo(File(root, PENDING)))
        }
    }

    val pending: Set<String> get() = changed.toSet()

    /**
     * Backs up every changed file [document] still finds (files in the trash wait), keeping [keep]
     * generations each. Returns the backups written; failures are reported to [onError].
     */
    fun backUpChanged(document: (String) -> InkDocument?, keep: Int, now: () -> Long = System::currentTimeMillis,
                      onError: (String, Throwable) -> Unit = { _, _ -> }): List<AutoBackupEntry> = pending.mapNotNull { id ->
        changed -= id
        val current = document(id) ?: return@mapNotNull null
        if (current.trashedAt != null) { changed += id; return@mapNotNull null }
        runCatching { backUp(current, keep, now()) }.onFailure { changed += id; onError(id, it) }.getOrNull()
    }.also { savePending() }

    fun backUp(document: InkDocument, keep: Int, now: Long): AutoBackupEntry {
        require(keep >= 1) { "Keep at least one backup" }
        val folder = folder(document.id).apply { mkdirs() }
        // A backup cut short by a kill left its part-written file; nothing else writes here.
        folder.listFiles { file -> file.isFile && file.name.endsWith("$EXTENSION.part") }.orEmpty().forEach(File::delete)
        var stamp = now
        while (File(folder, "$stamp$EXTENSION").exists()) stamp++
        val target = File(folder, "$stamp$EXTENSION")
        val temporary = File(folder, "$stamp$EXTENSION.part")
        try {
            temporary.outputStream().use { export(document, it) }
            check(temporary.renameTo(target)) { "Could not finish the backup of ${document.title}" }
        } finally { temporary.delete() }
        File(folder, TITLE).writeText(document.title)
        prune(document.id, keep)
        return AutoBackupEntry(document.id, document.title, stamp, target)
    }

    /** Every backup, newest first. */
    fun list(): List<AutoBackupEntry> = root.listFiles(File::isDirectory).orEmpty().flatMap { folder -> entries(folder) }
        .sortedByDescending(AutoBackupEntry::createdAt)

    /** Keeps the newest [keep] backups of [documentId]. */
    fun prune(documentId: String, keep: Int) {
        entries(folder(documentId)).sortedByDescending(AutoBackupEntry::createdAt).drop(keep).forEach { it.file.delete() }
    }

    fun delete(entry: AutoBackupEntry): Boolean {
        val folder = folder(entry.documentId)
        require(entry.file.parentFile?.canonicalPath == folder.canonicalPath) { "Not an automatic backup" }
        val deleted = !entry.file.exists() || entry.file.delete()
        if (entries(folder).isEmpty()) folder.deleteRecursively()
        return deleted
    }

    private fun folder(documentId: String): File {
        require(SAFE_ID.matches(documentId)) { "Invalid document id" }
        return File(root, documentId)
    }

    private fun entries(folder: File): List<AutoBackupEntry> {
        if (!SAFE_ID.matches(folder.name)) return emptyList()
        val title = File(folder, TITLE).takeIf(File::isFile)?.readText()?.take(MAX_TITLE)?.ifBlank { null } ?: folder.name
        return folder.listFiles { file -> file.isFile && FILE.matches(file.name) }.orEmpty().mapNotNull { file ->
            file.name.removeSuffix(EXTENSION).toLongOrNull()?.let { AutoBackupEntry(folder.name, title, it, file) }
        }
    }

    companion object {
        /** Minutes between runs and generations kept, as offered in Settings. */
        val INTERVALS = listOf(5, 10, 30, 60)
        val GENERATIONS = listOf(1, 3, 5, 10)
        private const val EXTENSION = ".zip"
        private const val TITLE = "title.txt"
        private const val PENDING = "changed.txt"
        private const val MAX_TITLE = 200
        private val SAFE_ID = Regex("[A-Za-z0-9._-]{1,128}")
        private val FILE = Regex("\\d{1,19}\\.zip")
    }
}

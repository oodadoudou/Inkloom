package app.inkloom.ui

import android.content.Context
import android.net.Uri
import app.inkloom.document.AutoBackupEntry
import app.inkloom.document.AutoBackupService
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FileDocumentStore
import app.inkloom.document.InkDocument
import app.inkloom.document.TimelapseFrames
import app.inkloom.document.TimelapseRecorder
import app.inkloom.document.TimelapseVideoExport
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The work that follows edits without the user asking: timelapse frames for files that record,
 * and periodic local backups of changed files. Both run in the background and keep their files in
 * app storage beside the library.
 */
internal class DocumentAutomation(
    private val context: Context,
    private val store: FileDocumentStore,
    private val assets: DocumentAssetService,
    private val scope: CoroutineScope,
) {
    private val timelapse = TimelapseRecorder(TimelapseFrames(File(context.filesDir, "timelapse")), scope,
        page = { documentId, pageId -> store.get(documentId)?.takeIf { it.timelapse && it.trashedAt == null }?.pages?.firstOrNull { it.id == pageId } },
        render = { page, width -> assets.renderPageBitmap(page, width) })
    private val backups = AutoBackupService(File(context.filesDir, "auto-backup")) { document, output ->
        assets.exportBundle(document, output, includeBrushSources = false)
    }
    private var backupJob: Job? = null

    /** An edit to [documentId] was committed; [pageId] is the page it changed, if one. */
    fun committed(documentId: String, pageId: String?) {
        backups.markChanged(documentId)
        if (pageId != null && store.get(documentId)?.timelapse == true) timelapse.onCommit(documentId, pageId)
    }

    fun timelapseFrameCount(documentId: String): Int = timelapse.frames.count(documentId)

    fun deleteTimelapse(documentId: String) { scope.launch(Dispatchers.IO) { timelapse.delete(documentId) } }

    /** Writes the recording of [documentId] to [uri]; [seconds] is the length, or null for every frame. */
    fun exportTimelapse(documentId: String, uri: Uri, options: app.inkloom.document.TimelapseExportOptions, onComplete: (Result<Unit>) -> Unit) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openFileDescriptor(uri, "rwt")) { "Could not open the file" }.use { file ->
                        TimelapseVideoExport.write(timelapse.frames.frames(documentId), options, file.fileDescriptor)
                    }
                }
            }
            onComplete(result)
        }
    }

    /** Backs up changed files every [minutes], keeping [keep] each; off stops it. */
    fun scheduleBackups(enabled: Boolean, minutes: Int, keep: Int) {
        backupJob?.cancel()
        if (!enabled) return
        backupJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(minutes.coerceAtLeast(1) * 60_000L)
                backUpNow(keep)
            }
        }
    }

    private fun backUpNow(keep: Int) {
        runCatching { store.awaitRealtimeWrites() }
        backups.backUpChanged(store::get, keep, onError = { id, error -> android.util.Log.w("Inkloom", "Automatic backup of $id failed", error) })
    }

    fun backups(): List<AutoBackupEntry> = backups.list()

    fun deleteBackup(entry: AutoBackupEntry): Boolean = backups.delete(entry)

    /** Reads [entry] back as a new file; the caller saves it into the library. */
    suspend fun readBackup(entry: AutoBackupEntry): InkDocument = withContext(Dispatchers.IO) {
        entry.file.inputStream().use { assets.importBundle(it) }
    }

    /** Forgets everything kept for a file deleted for good. */
    fun forget(documentId: String) = deleteTimelapse(documentId)
}

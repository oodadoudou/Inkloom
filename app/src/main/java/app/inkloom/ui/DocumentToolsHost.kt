package app.inkloom.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.AutoBackupEntry
import app.inkloom.document.InkDocument
import app.inkloom.document.ShareFileName
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text

/** Which file-wide tool is open, set from the editor's menus through [EditorBridge]. */
@Stable
internal class DocumentTools {
    var storyDocumentId by mutableStateOf<String?>(null)
    var timelapseDocumentId by mutableStateOf<String?>(null)
    var webtoonDocumentId by mutableStateOf<String?>(null)
    var epubDocumentId by mutableStateOf<String?>(null)
    var backupsOpen by mutableStateOf(false)
    /** Canvas properties' work settings: expression colour, default frequency and timelapse for a file. */
    var applyWork: (String, app.inkloom.document.LayerExpressionMode?, Float, Boolean) -> Unit = { _, _, _, _ -> }
}

/**
 * The story editor, timelapse, webtoon and EPUB export and automatic backup list, with their file pickers.
 * Lives in the app shell beside the editor, so the editor's own parameter list stays unchanged.
 */
@Composable
internal fun DocumentToolsHost(tools: DocumentTools, viewModel: InkloomViewModel, documents: List<InkDocument>, settings: AppSettings,
                               exportFinished: (Result<Unit>) -> Unit) {
    val context = LocalContext.current
    val language = settings.language
    val automation = viewModel.automation
    LaunchedEffect(settings.autoBackup, settings.autoBackupMinutes, settings.autoBackupKeep) {
        automation.scheduleBackups(settings.autoBackup, settings.autoBackupMinutes, settings.autoBackupKeep)
    }
    fun started() = Toast.makeText(context, language.text("Exporting…", "正在导出…"), Toast.LENGTH_SHORT).show()
    var pendingWebtoon by remember { viewModel.retained.state<Pair<String, app.inkloom.document.WebtoonExportOptions>?>("webtoon") { null } }
    val webtoonPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val (documentId, options) = pendingWebtoon ?: return@rememberLauncherForActivityResult
        pendingWebtoon = null
        if (uri != null) { started(); viewModel.exportWebtoon(documentId, uri, options, exportFinished) }
    }
    var pendingEpub by remember { viewModel.retained.state<Pair<String, app.inkloom.document.EpubExportOptions>?>("epub") { null } }
    val epubPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) { uri: Uri? ->
        val (documentId, options) = pendingEpub ?: return@rememberLauncherForActivityResult
        pendingEpub = null
        if (uri != null) { started(); viewModel.exportDocumentEpub(documentId, uri, options, language.text("Cover", "封面"), exportFinished) }
    }
    var pendingTimelapse by remember { viewModel.retained.state<Pair<String, app.inkloom.document.TimelapseExportOptions>?>("timelapse") { null } }
    val timelapsePicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri: Uri? ->
        val (documentId, options) = pendingTimelapse ?: return@rememberLauncherForActivityResult
        pendingTimelapse = null
        if (uri != null) { started(); automation.exportTimelapse(documentId, uri, options, exportFinished) }
    }
    fun document(id: String?) = id?.let { documents.firstOrNull { document -> document.id == it } }

    document(tools.storyDocumentId)?.let { document ->
        StoryEditorDialog(document, language, onDismiss = { tools.storyDocumentId = null }) { edits ->
            tools.storyDocumentId = null
            // Apply Tool Settings to text: the Text tool's settings, each text keeping its colour.
            val kept = viewModel.applyStoryEdits(document.id, edits) { text -> settings.textTool.applied(text, text.colorArgb, expression = document.expression).copy(text = text.text, x = text.x, y = text.y) }
            if (kept > 0) Toast.makeText(context, language.text("$kept texts on locked or hidden layers were not changed",
                "$kept 个文字在锁定或隐藏的图层上，未更改"), Toast.LENGTH_LONG).show()
        }
    }
    document(tools.webtoonDocumentId)?.let { document ->
        WebtoonExportDialog(document, language, onDismiss = { tools.webtoonDocumentId = null }) { options ->
            tools.webtoonDocumentId = null
            pendingWebtoon = document.id to options
            webtoonPicker.launch(ShareFileName.of(document.title, "zip"))
        }
    }
    document(tools.epubDocumentId)?.let { document ->
        EpubExportDialog(document, language, onDismiss = { tools.epubDocumentId = null }) { options ->
            tools.epubDocumentId = null
            pendingEpub = document.id to options
            epubPicker.launch(ShareFileName.of(options.title, "epub"))
        }
    }
    document(tools.timelapseDocumentId)?.let { document ->
        var frames by remember(document.id) { mutableIntStateOf(automation.timelapseFrameCount(document.id)) }
        TimelapseDialog(document, frames, language,
            onRecording = { viewModel.setTimelapse(document.id, it) },
            onExport = { options ->
                tools.timelapseDocumentId = null
                pendingTimelapse = document.id to options
                timelapsePicker.launch(ShareFileName.of(document.title, "mp4"))
            },
            onDelete = { automation.deleteTimelapse(document.id); frames = 0 },
            onDismiss = { tools.timelapseDocumentId = null })
    }
    if (tools.backupsOpen) AutoBackupsHost(viewModel, settings) { tools.backupsOpen = false }
}

@Composable
private fun AutoBackupsHost(viewModel: InkloomViewModel, settings: AppSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<AutoBackupEntry>>(viewModel.automation.backups()) }
    AutoBackupsDialog(entries, settings.language, onRestore = { entry ->
        viewModel.restoreAutoBackup(entry) { result ->
            result.onSuccess { onDismiss() }.onFailure { error ->
                Toast.makeText(context, settings.language.text("Could not restore: ${error.message ?: "unknown error"}",
                    "无法恢复：${error.message ?: "未知错误"}"), Toast.LENGTH_LONG).show()
            }
        }
    }, onDelete = { entry ->
        viewModel.automation.deleteBackup(entry)
        entries = viewModel.automation.backups()
    }, onDismiss = onDismiss)
}

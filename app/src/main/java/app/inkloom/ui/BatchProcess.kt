package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkDocument
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** What Batch process runs: an auto action or one command, on these pages in order. */
internal data class BatchProcessRequest(val pageIds: List<String>, val autoActionId: String? = null, val commandId: String? = null,
    /** The page shown again once the run is over. */
    val returnTo: String? = null)

/** The Batch process dialog while open, and the run in progress. */
internal object BatchProcessState {
    var open by mutableStateOf(false)
    var running by mutableStateOf<BatchProcessRequest?>(null)
}

/**
 * Batch process (CSP EX's batch processing of pages): an auto action or a command, run on every page
 * or on a range of pages, one page after another.
 */
@Composable
internal fun BatchProcessDialog(document: InkDocument, settings: AppSettings, language: UiLanguage, onDismiss: () -> Unit, onRun: (BatchProcessRequest) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val actions = settings.autoActions
    var useAction by remember { mutableStateOf(actions.isNotEmpty()) }
    var actionIndex by remember { mutableStateOf(0) }
    var commandId by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var allPages by remember { mutableStateOf(true) }
    var first by remember { mutableFloatStateOf(1f) }
    var last by remember { mutableFloatStateOf(document.pages.size.toFloat()) }
    if (picking) CommandPickerDialog(settings, onPick = { commandId = it; picking = false }, onDismiss = { picking = false })
    val ready = if (useAction) actions.isNotEmpty() else commandId != null
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Batch process", "批处理")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Run", "运行"), listOf(tr("Auto action", "自动动作"), tr("Command", "命令")), if (useAction) 0 else 1, { useAction = it == 0 })
            if (useAction) {
                if (actions.isEmpty()) StudioNote(tr("No auto actions yet", "还没有自动动作"))
                else PropertyChoice(tr("Auto action", "自动动作"), actions.map { it.name }, actionIndex.coerceIn(actions.indices), { actionIndex = it })
            } else StudioButton(commandId?.let { id -> CommandCatalog.find(id, actions)?.let { language.text(it.english.ifBlank { id }, it.chinese.ifBlank { id }) } ?: id }
                ?: tr("Choose a command", "选择命令"), { picking = true })
            PropertyChoice(tr("Pages", "页面"), listOf(tr("All pages", "全部页面"), tr("Specify pages", "指定页面")), if (allPages) 0 else 1, { allPages = it == 0 })
            if (!allPages) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { GridNumberField(tr("Start page", "起始页"), first, "", 1f..document.pages.size.toFloat(), whole = true) { first = it } }
                Column(Modifier.weight(1f)) { GridNumberField(tr("End page", "结束页"), last, "", 1f..document.pages.size.toFloat(), whole = true) { last = it } }
            }
        }
    }, confirmButton = { TextButton(onClick = {
        val range = if (allPages) document.pages else document.pages.subList(first.toInt() - 1, maxOf(first.toInt(), last.toInt()))
        onRun(BatchProcessRequest(range.map { it.id }, actions.getOrNull(actionIndex)?.id?.takeIf { useAction }, commandId.takeIf { !useAction }))
    }, enabled = ready) { Text(tr("Run", "运行")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/**
 * Runs [request] page by page: each page is opened, and once the canvas shows it and the editor is
 * settled the auto action plays (or the command runs) and finishes; then the first page shows again.
 */
@Composable
internal fun BatchProcessRunner(request: BatchProcessRequest?, host: EditorCommandHost, openPage: (String) -> Unit,
    shows: (String) -> Boolean, onFinished: () -> Unit) {
    val open by rememberUpdatedState(openPage)
    val showing by rememberUpdatedState(shows)
    LaunchedEffect(request) {
        val job = request ?: return@LaunchedEffect
        val start = job.returnTo ?: job.pageIds.firstOrNull()
        job.pageIds.forEach { pageId ->
            open(pageId)
            withTimeoutOrNull(PAGE_TIMEOUT_MS) { while (!(showing(pageId) && host.settled())) delay(POLL_MS) }
            delay(POLL_MS)
            if (job.autoActionId != null) {
                host.play(job.autoActionId)
                withTimeoutOrNull(STEP_TIMEOUT_MS) { while (host.autoActionPlaying) delay(POLL_MS) }
            } else job.commandId?.let { host.registry.run(it) }
            withTimeoutOrNull(PAGE_TIMEOUT_MS) { while (!host.settled()) delay(POLL_MS) }
        }
        start?.let(open)
        onFinished()
    }
}

private const val POLL_MS = 50L
private const val PAGE_TIMEOUT_MS = 10_000L
private const val STEP_TIMEOUT_MS = 120_000L

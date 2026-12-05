package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.PrintLayout
import app.inkloom.document.PrintSettings
import app.inkloom.document.PrintSize
import app.inkloom.document.PrintResolution
import app.inkloom.settings.AppSettings
import app.inkloom.settings.FilesPrintCommands
import app.inkloom.settings.PanelWorkspaceBackup
import app.inkloom.settings.ToolRailLayout
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.WorkspaceLayoutCodec
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** The layer being edited, for commands run outside the editor screen (Pattern from image goes above it). */
internal object EditorFocus {
    @Volatile var layerId: String? = null
}

/** A workspace layout file's bytes put back on screen, its named layouts merged with the ones already kept. */
internal fun restoreWorkspaceLayout(panelState: EditorPanelState, bytes: ByteArray, onToolRail: (ToolRailLayout) -> Unit) {
    val imported = WorkspaceLayoutCodec.decode(bytes.inputStream()).getOrThrow()
    val merged = WorkspaceLayoutCodec.mergeNamedLayouts(panelState.namedLayouts, imported.workspace.namedLayouts)
    val layout = imported.workspace.copy(namedLayouts = merged).also(PanelWorkspaceBackup::validate)
    panelState.restoreBackup(layout)
    imported.toolRail?.let(onToolRail)
}

/** Print settings kept for the session, as CSP keeps them until it closes. */
private object PrintSettingsState {
    var settings by mutableStateOf(PrintSettings())
}

/** Runs the files-and-print commands ([FilesPrintCommands]) the menus and shortcuts request. */
@Composable
internal fun FilesPrintHost(viewModel: InkloomViewModel, panelState: EditorPanelState, settings: AppSettings, payloads: MaterialPayloadHooks) {
    val context = LocalContext.current
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    var dialog by remember { mutableStateOf<String?>(null) }
    val patternName = tr("Pattern", "图案")
    val patternPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importPattern(uri, EditorFocus.layerId, patternName) { error -> error?.let(::toast) }
    }
    fun print(chosen: PrintSettings) {
        val document = viewModel.currentDocument() ?: return toast(tr("Open a canvas first", "请先打开画布"))
        runCatching { InkloomPrintAdapter.print(context, viewModel.assets, document, chosen) }.onFailure { toast(it.message ?: tr("Could not print", "无法打印")) }
    }
    val pending = FilesPrintState.pending
    LaunchedEffect(pending) {
        val id = pending ?: return@LaunchedEffect
        FilesPrintState.pending = null
        when (id) {
            FilesPrintCommands.PASTE_FILE_OBJECT -> {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                val uri = clip?.let { (0 until it.itemCount).firstNotNullOfOrNull { index -> it.getItemAt(index).uri } }
                if (uri == null) toast(tr("No file on the clipboard", "剪贴板中没有文件"))
                else viewModel.insertFileObject(uri) { toast(it) }
            }
            FilesPrintCommands.PATTERN_FROM_IMAGE -> patternPicker.launch(arrayOf("image/*"))
            FilesPrintCommands.PRINT -> print(PrintSettingsState.settings)
            FilesPrintCommands.NEXT_CANVAS, FilesPrintCommands.PREVIOUS_CANVAS -> viewModel.state.value.let { state ->
                app.inkloom.document.CanvasCycle.adjacent(state.documents, state.selectedDocumentId, if (id == FilesPrintCommands.NEXT_CANVAS) 1 else -1)
            }?.let(viewModel::select)
            else -> dialog = id
        }
    }
    when (dialog) {
        FilesPrintCommands.PRINT_SETTINGS -> PrintSettingsDialog(PrintSettingsState.settings, viewModel.currentDocument()?.comic != null,
            viewModel.currentDocument()?.pages?.any { it.cover != null } == true, language, { dialog = null }) { chosen, now ->
            PrintSettingsState.settings = chosen; dialog = null
            if (now) print(chosen)
        }
        FilesPrintCommands.REGISTER_WORKSPACE_MATERIAL -> NameDialog(tr("Register workspace as material", "将工作区登录为素材"), tr("Workspace", "工作区"),
            language, { dialog = null }) { name ->
            dialog = null
            runCatching { MaterialPayloads.registerWorkspace(viewModel.materialLibrary, WorkspaceLayoutCodec.encode(panelState.backup(), ToolRailLayout.capture(settings)), name) }
                .onSuccess { toast(tr("Registered \"${it.name}\" as a material", "已将“${it.name}”登记为素材")) }
                .onFailure { toast(it.message ?: tr("Could not register the material", "无法登记素材")) }
        }
        FilesPrintCommands.ITEM_BANK -> ItemBankDialog(viewModel.materialLibrary, payloads, language) { dialog = null }
        FilesPrintCommands.HELP_MANUAL, FilesPrintCommands.HELP_GETTING_STARTED, FilesPrintCommands.HELP_SUPPORT, FilesPrintCommands.HELP_WHATS_NEW,
        FilesPrintCommands.HELP_TUTORIALS -> HelpDialog(dialog!!, language) { dialog = null }
        FilesPrintCommands.HELP_ABOUT, FilesPrintCommands.HELP_VERSION -> AboutDialog(language) { dialog = null }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, language: UiLanguage, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        StudioOutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(language.text("Name", "名称")) })
    }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) { Text(language.text("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(language.text("Cancel", "取消")) } })
}

/** CSP's File > Print settings: print size, resolution, output colour, range and marks; Print prints with them. */
@Composable
private fun PrintSettingsDialog(initial: PrintSettings, comic: Boolean, hasCovers: Boolean, language: UiLanguage, onDismiss: () -> Unit,
                                onDone: (PrintSettings, Boolean) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var chosen by remember { mutableStateOf(initial) }
    val pdf = chosen.pdf
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Print settings", "打印设置")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            val sizes = PrintSize.entries
            PropertyChoice(tr("Print size", "打印尺寸"), listOf(tr("Actual size", "实际尺寸"), tr("Scale", "缩放"), tr("Fit to paper", "适合纸张")),
                sizes.indexOf(chosen.size), { chosen = chosen.copy(size = sizes[it]) })
            if (chosen.size == PrintSize.SCALED) PropertyBar(tr("Scale", "缩放"), chosen.scalePercent.toFloat(),
                PrintLayout.MIN_SCALE_PERCENT.toFloat()..PrintLayout.MAX_SCALE_PERCENT.toFloat(),
                onValue = { chosen = chosen.copy(scalePercent = it.roundToInt()) }, onFinished = {}, format = { "${it.roundToInt()}%" }, step = 1f)
            StudioSegmented(PrintResolution.CHOICES.map { "$it" }, PrintResolution.CHOICES.indexOf(pdf.dpi).coerceAtLeast(0),
                { chosen = chosen.copy(pdf = pdf.copy(dpi = PrintResolution.CHOICES[it])) }, label = "DPI")
            ExportColorSection(null, pdf.colorMode, pdf.monochrome, false, language, { chosen = chosen.copy(pdf = chosen.pdf.copy(colorMode = it)) },
                { chosen = chosen.copy(pdf = chosen.pdf.copy(monochrome = it)) }, {})
            PageOutputRows(pdf.output, comic, hasCovers, withPrefix = false, language) { chosen = chosen.copy(pdf = chosen.pdf.copy(output = it)) }
            if (comic) ExportRangeRow(pdf.output.crop) { chosen = chosen.copy(pdf = chosen.pdf.copy(output = chosen.pdf.output.copy(crop = it))) }
            if (comic) ComicExportMarkRows(pdf.marks) { chosen = chosen.copy(pdf = chosen.pdf.copy(marks = it)) }
        }
    }, confirmButton = { TextButton({ onDone(chosen, true) }) { Text(tr("Print", "打印")) } },
        dismissButton = { TextButton({ onDone(chosen, false) }) { Text(tr("OK", "确定")) } })
}

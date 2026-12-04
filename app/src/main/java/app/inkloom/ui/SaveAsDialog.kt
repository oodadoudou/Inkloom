package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.RasterFileFormat
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** The open Save as (false) or Save duplicate (true) dialog; null when closed. */
internal object SaveAsState {
    var duplicate by mutableStateOf<Boolean?>(null)
}

/**
 * CSP's File > Save as and Save duplicate formats. Save as also writes Clip Studio and Inkloom's own
 * editable file; Save duplicate writes the picture formats, WebP among them. Either way the
 * document being drawn stays open.
 */
internal object SaveFormats {
    /** Null stands for Inkloom's own editable file. */
    val saveAs: List<RasterFileFormat?> = listOf(null, RasterFileFormat.CLIP, RasterFileFormat.BMP, RasterFileFormat.JPEG, RasterFileFormat.PNG,
        RasterFileFormat.TIFF, RasterFileFormat.TARGA, RasterFileFormat.PSD, RasterFileFormat.PSB)
    val saveDuplicate: List<RasterFileFormat?> = listOf(RasterFileFormat.BMP, RasterFileFormat.JPEG, RasterFileFormat.PNG, RasterFileFormat.WEBP,
        RasterFileFormat.TIFF, RasterFileFormat.TARGA, RasterFileFormat.PSD, RasterFileFormat.PSB)
}

/** Save as or Save duplicate: the file format, then where to write it. */
@Composable
internal fun SaveAsDialog(duplicate: Boolean, language: UiLanguage, onDismiss: () -> Unit, onBundle: () -> Unit,
    onFormat: (PageRasterExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val formats = if (duplicate) SaveFormats.saveDuplicate else SaveFormats.saveAs
    var chosen by remember(duplicate) { mutableStateOf(formats.first()) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(if (duplicate) tr("Save duplicate", "保存副本") else tr("Save as", "另存为")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Format", "格式"), formats.map { it?.label ?: "Inkloom" }, formats.indexOf(chosen), { chosen = formats[it] })
        }
    }, confirmButton = { TextButton(onClick = {
        onDismiss()
        chosen?.let { onFormat(PageRasterExportOptions(format = it)) } ?: onBundle()
    }) { Text(tr("Save", "保存")) } }, dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** CSP's File > Save as and Save duplicate as commands; [open] opens the dialog (true for the duplicate). */
internal fun fileCommands(open: ((Boolean) -> Unit)?): List<EditorCommand> = CommandCatalog.fileCommands.map { spec ->
    EditorCommand(spec.id, enabled = { open != null }) {
        when (spec.id) {
            CommandCatalog.IMPORT_SVG -> VectorSvgState.importRequests++
            CommandCatalog.EXPORT_SVG -> VectorSvgState.exportRequests++
            CommandCatalog.MODIFIER_KEY_SETTINGS -> ModifierKeySettingsState.open = true
            CommandCatalog.REVERT -> RevertState.open = true
            else -> open?.invoke(spec.id == CommandCatalog.SAVE_DUPLICATE)
        }
    }
}

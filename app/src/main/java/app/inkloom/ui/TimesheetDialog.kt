package app.inkloom.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AnimationClock
import app.inkloom.document.InkPage
import app.inkloom.document.Timesheet
import app.inkloom.document.TimesheetCsv
import app.inkloom.document.readBoundedBytes
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

private val ControlShape = RoundedCornerShape(8.dp)
private const val MAX_CSV_BYTES = 4 * 1024 * 1024

/**
 * CSP's timesheet: every animation folder on the page as a column of an exposure sheet. Writing a
 * cel number, picking a drawing, holding, inserting or deleting a frame rewrites that folder's cel
 * durations as one undoable edit, so the timeline always agrees. Tapping a frame number shows that
 * frame on the canvas. The sheet can be saved and read back as CSV.
 */
@Composable
internal fun TimesheetDialog(page: InkPage, language: UiLanguage, onEdit: ((InkPage) -> InkPage?) -> Unit, onDismiss: () -> Unit,
    initialFolderId: String? = null) {
    @Suppress("NAME_SHADOWING") val onEdit = animationEdit(onEdit)
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    val folders = Timesheet.tracks(page)
    val tracks = folders.map { folder ->
        SheetTrack(folder, Timesheet.column(requireNotNull(folder.animation)), Timesheet.drawings(page, folder.id).associate { it.id to it.name })
    }
    var selection by remember { mutableStateOf(SheetSelection(0, folders.indexOfFirst { it.id == initialFolderId }.coerceAtLeast(0))) }
    var shownFrame by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val rows = Timesheet.rows(page)
    fun edit(change: (InkPage) -> InkPage) {
        error = null
        runCatching { onEdit { current -> change(current) } }.onFailure { error = it.message }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(TimesheetCsv.MIME_TYPE)) { uri ->
        if (uri != null) runCatching {
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")) { "The file could not be written" }.use { it.write(TimesheetCsv.encode(page).encodeToByteArray()) }
        }.onFailure { error = it.message }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val text = requireNotNull(context.contentResolver.openInputStream(uri)) { "The file could not be read" }
                .use { it.readBoundedBytes(MAX_CSV_BYTES, "The timesheet is too large") }.decodeToString()
            TimesheetCsv.decode(page, text) // A bad sheet is reported before anything changes.
            onEdit { current -> TimesheetCsv.decode(current, text) }
        }.onFailure { error = it.message }
    }
    StudioDialog(onDismissRequest = onDismiss, wide = true, title = { Text(tr("Timesheet", "摄影表")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (folders.isEmpty()) StudioNote(tr("No animation folders on this page", "本页没有动画文件夹"))
            else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.weight(1f))
                    SheetIcon(InkloomIcons.OpenFile, tr("Import CSV", "导入 CSV")) { importPicker.launch(arrayOf("text/*", "application/csv", "application/octet-stream")) }
                    SheetIcon(InkloomIcons.Share, tr("Export CSV", "导出 CSV")) { exportPicker.launch(app.inkloom.document.ShareFileName.of(page.title.ifBlank { "Timesheet" }, "csv")) }
                }
                TimesheetGrid(tracks, rows, AnimationClock.frameRate(page, AnimationClock.WHOLE_PAGE), shownFrame, selection,
                    onSelect = { selection = it }, onShowFrame = { frame -> shownFrame = frame; edit { Timesheet.showFrame(it, frame) } },
                    modifier = Modifier.fillMaxWidth().height(360.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)))
                tracks.getOrNull(selection.track)?.let { track ->
                    SheetEditor(page, track, selection, ::tr, ::edit) { next -> selection = next }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}

/** Writing into the selected cell: a cel number, a drawing, or a change of holds. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetEditor(page: InkPage, track: SheetTrack, selection: SheetSelection, tr: (String, String) -> String,
    edit: ((InkPage) -> InkPage) -> Unit, onSelect: (SheetSelection) -> Unit) {
    val folderId = track.folder.id
    val frame = selection.frame
    val drawings = Timesheet.drawings(page, folderId)
    val cell = track.cells.getOrNull(frame)
    var number by remember(folderId, frame) { mutableStateOf(cell?.takeIf { it.key }?.let { Timesheet.number(page, folderId, it.layerId)?.toString() }.orEmpty()) }
    LaunchedEffect(folderId, frame, cell) { number = cell?.takeIf { it.key }?.let { Timesheet.number(page, folderId, it.layerId)?.toString() }.orEmpty() }
    fun assign(layerId: String) { edit { Timesheet.assign(it, folderId, frame, layerId) }; onSelect(selection.copy(frame = frame + 1)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${track.folder.name} · ${frame + 1}", Modifier.weight(1f), fontSize = 13.sp)
            CelNumberField(number, tr("Cel number", "赛璐编号"), { number = it }) {
                number.toIntOrNull()?.let { drawings.getOrNull(it - 1) }?.let { assign(it.id) }
            }
            SheetIcon(InkloomIcons.Link, tr("Hold", "保持"), enabled = cell?.key == true && frame > 0) { edit { Timesheet.hold(it, folderId, frame) } }
            SheetIcon(InkloomIcons.Plus, tr("Insert frame", "插入帧"), enabled = track.cells.isNotEmpty()) { edit { Timesheet.insertFrame(it, folderId, frame, ActiveCanvasPreferences.value.animation.linkTrackLabels) } }
            SheetIcon(InkloomIcons.Minus, tr("Delete frame", "删除帧"), enabled = cell != null) { edit { Timesheet.deleteFrame(it, folderId, frame, ActiveCanvasPreferences.value.animation.linkTrackLabels) } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            drawings.forEachIndexed { index, drawing ->
                val on = cell?.layerId == drawing.id
                Text("${index + 1}  ${drawing.name}", Modifier.clip(ControlShape)
                    .border(1.dp, if (on) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline, ControlShape)
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                    .clickable { assign(drawing.id) }.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun CelNumberField(value: String, label: String, onValue: (String) -> Unit, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(value, { typed -> onValue(typed.filter(Char::isDigit).take(4)) },
        Modifier.width(56.dp).height(30.dp).background(colors.surfaceContainerLowest, ControlShape).border(1.dp, colors.outline, ControlShape)
            .semantics { contentDescription = label },
        singleLine = true, textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.onSurface),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }), cursorBrush = SolidColor(colors.onSurface),
        decorationBox = { inner -> Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) { inner() } })
}

@Composable
private fun SheetIcon(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick, Modifier.size(32.dp), enabled = enabled) { Icon(icon, label, Modifier.size(18.dp)) }
    }
}

package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.QuickAccess
import app.inkloom.settings.QuickAccessItem
import app.inkloom.settings.QuickAccessSets
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer
import java.util.UUID

/** Below this height the palette is one row of buttons: docked along the top edge it is the command bar. */
private val COMMAND_BAR_BELOW = 76.dp
private val TILE = 38.dp
/** The small, medium and large tiles. */
private val QUICK_ACCESS_TILES = listOf(30.dp, TILE, 48.dp)

/**
 * The panels that need nothing from the editor but the bridge: History as before, Quick
 * Access and Information palettes. One entry point, so the editor's panel switch stays as it was.
 */
@Composable
internal fun UtilityPanel(panel: app.inkloom.settings.EditorPanel, history: app.inkloom.engine.v5.history.HistoryList, language: UiLanguage, onJump: (Int) -> Unit) {
    when (panel) {
        app.inkloom.settings.EditorPanel.QUICK_ACCESS -> QuickAccessPanel()
        app.inkloom.settings.EditorPanel.INFORMATION -> InformationPanel()
        app.inkloom.settings.EditorPanel.BRUSH_SIZE -> BrushSizePalette()
        app.inkloom.settings.EditorPanel.COMMAND_BAR -> CommandBarPanel()
        else -> HistoryPanel(history, language, onJump = onJump)
    }
}

/** Named tabs for sets: a tap shows the set. */
@Composable
internal fun SetTabs(names: List<String>, current: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { index, name ->
            Text(name, Modifier.clip(RoundedCornerShape(6.dp)).background(if (index == current) SageContainer else Color.Transparent)
                .clickable { onSelect(index) }.padding(horizontal = 8.dp, vertical = 4.dp),
                color = if (index == current) Ink else MutedInk, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/**
 * Quick Access palette: sets of buttons for commands, tools, auto actions, brushes and
 * drawing colours. A tap runs a button; a long press opens its menu or, dragged, moves it.
 */
@Composable
internal fun QuickAccessPanel(modifier: Modifier = Modifier) {
    val bridge = LocalEditorBridge.current ?: return
    val host = bridge.commandHost ?: return
    val settings = bridge.appSettings
    val language = LocalUiLanguage.current
    val access = settings.quickAccess
    fun change(next: QuickAccess) = bridge.changeSettings { it.copy(quickAccess = QuickAccessSets.normalize(next)) }
    var addMenu by remember { mutableStateOf(false) }
    var setMenu by remember { mutableStateOf(false) }
    var pickCommand by remember { mutableStateOf(false) }
    var pickBrush by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    val brushes = host.brushes()

    BoxWithConstraints(modifier.fillMaxSize()) {
        val bar = maxHeight < COMMAND_BAR_BELOW
        val buttons: @Composable () -> Unit = {
            QuickAccessButtons(access, settings, host, brushes, language, list = access.list && !bar, wrap = !bar, query = if (bar) "" else search,
                onMove = { from, to -> change(QuickAccessSets.moved(access, from, to)) },
                onRemove = { change(QuickAccessSets.withoutItem(access, it)) })
        }
        val controls: @Composable () -> Unit = {
            Box {
                IconButton({ addMenu = true }, Modifier.size(30.dp)) { Icon(InkloomIcons.Plus, tr("Add", "添加"), Modifier.size(16.dp)) }
                DropdownMenu(addMenu, { addMenu = false }, shape = RoundedCornerShape(10.dp)) {
                    StudioMenuItem(text = { Text(tr("Command", "命令")) }, onClick = { addMenu = false; pickCommand = true })
                    StudioMenuItem(text = { Text(tr("Brush", "笔刷")) }, onClick = { addMenu = false; pickBrush = true })
                    StudioMenuItem(text = { Text(tr("Drawing color", "绘图色")) }, onClick = { addMenu = false; change(QuickAccessSets.withItem(access, QuickAccessItem.color(host.currentColor()))) })
                    StudioMenuItem(text = { Text(tr("Separator", "分隔线")) }, onClick = { addMenu = false; change(QuickAccessSets.withItem(access, QuickAccessItem.SEPARATOR)) })
                    StudioMenuItem(text = { Text(tr("Group", "组")) }, onClick = { addMenu = false; naming = "" })
                }
            }
            Box {
                IconButton({ setMenu = true }, Modifier.size(30.dp)) { Icon(InkloomIcons.MoreVertical, tr("Sets", "集"), Modifier.size(16.dp)) }
                DropdownMenu(setMenu, { setMenu = false }, shape = RoundedCornerShape(10.dp)) {
                    if (bar) access.sets.forEach { set ->
                        StudioMenuItem(text = { Text(set.name) }, trailingIcon = { if (set.id == access.shown.id) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                            onClick = { setMenu = false; change(QuickAccessSets.shown(access, set.id)) })
                    }
                    StudioMenuItem(text = { Text(tr("New set", "新建集")) }, enabled = access.sets.size < QuickAccessSets.MAX_SETS,
                        onClick = { setMenu = false; change(QuickAccessSets.withSet(access, UUID.randomUUID().toString(), QuickAccessSets.nextName(access))) })
                    StudioMenuItem(text = { Text(tr("Rename set", "重命名集")) }, onClick = { setMenu = false; renaming = access.shown.name })
                    StudioMenuItem(text = { Text(tr("Delete set", "删除集")) }, enabled = access.sets.size > 1, onClick = { setMenu = false; change(QuickAccessSets.withoutShown(access)) })
                    if (!bar) StudioMenuItem(text = { Text(if (access.list) tr("Tiles", "图块") else tr("List", "列表")) },
                        onClick = { setMenu = false; change(access.copy(list = !access.list)) })
                    // The tile sizes.
                    if (!bar && !access.list) listOf(tr("Small tiles", "小图块"), tr("Medium tiles", "中图块"), tr("Large tiles", "大图块")).forEachIndexed { size, label ->
                        StudioMenuItem(text = { Text(label) }, trailingIcon = { if (access.tileSize == size) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                            onClick = { setMenu = false; change(access.copy(tileSize = size)) })
                    }
                }
            }
        }
        if (bar) Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { buttons() }
            controls()
        } else Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(32.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SetTabs(access.sets.map { it.name }, access.sets.indexOfFirst { it.id == access.shown.id }, { change(QuickAccessSets.shown(access, access.sets[it].id)) }, Modifier.weight(1f))
                controls()
            }
            // The search bar: only the buttons whose names hold the text show.
            StudioOutlinedTextField(search, { search = it.take(40) }, Modifier.fillMaxWidth().padding(horizontal = 4.dp), singleLine = true,
                leadingIcon = { Icon(InkloomIcons.Search, tr("Search", "搜索"), Modifier.size(16.dp)) })
            Box(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(4.dp)) { buttons() }
        }
    }
    if (pickCommand) CommandPickerDialog(settings, exclude = setOf(CommandCatalog.AUTO_ACTIONS),
        onPick = { id -> if (id != null) change(QuickAccessSets.withItem(access, QuickAccessItem.command(id))); pickCommand = false },
        onDismiss = { pickCommand = false })
    if (pickBrush) BrushPickerDialog(brushes, onPick = { brush -> change(QuickAccessSets.withItem(access, QuickAccessItem.brush(brush.id))); pickBrush = false }, onDismiss = { pickBrush = false })
    naming?.let { name ->
        val groupName = tr("Group", "组")
        StudioDialog(onDismissRequest = { naming = null },
            confirmButton = { TextButton(onClick = { change(QuickAccessSets.withItem(access, QuickAccessItem.group(name.trim().ifEmpty { groupName }))); naming = null }) { Text(tr("OK", "确定")) } },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(tr("Cancel", "取消")) } },
            text = { StudioOutlinedTextField(name, { naming = it.take(QuickAccessSets.MAX_NAME_LENGTH) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Group", "组")) }) })
    }
    renaming?.let { name ->
        StudioDialog(onDismissRequest = { renaming = null },
            confirmButton = { TextButton(onClick = { change(QuickAccessSets.renamed(access, name.trim().ifEmpty { access.shown.name })); renaming = null }) { Text(tr("OK", "确定")) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(tr("Cancel", "取消")) } },
            text = { StudioOutlinedTextField(name, { renaming = it.take(QuickAccessSets.MAX_NAME_LENGTH) }, Modifier.fillMaxWidth(), singleLine = true) })
    }
}

/** The buttons of the set shown, as tiles or as a list with names. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun QuickAccessButtons(access: QuickAccess, settings: AppSettings, host: EditorCommandHost, brushes: List<ImportedBrush>, language: UiLanguage,
    list: Boolean, wrap: Boolean, query: String = "", onMove: (Int, Int) -> Unit, onRemove: (Int) -> Unit) {
    val items = access.shown.items
    val tileSize = QUICK_ACCESS_TILES[access.tileSize.coerceIn(0, 2)]
    fun matches(item: QuickAccessItem) = query.isBlank() || (item.kind != QuickAccessItem.Kind.SEPARATOR && item.kind != QuickAccessItem.Kind.GROUP &&
        face(item, settings, host, brushes, language)?.name?.contains(query.trim(), ignoreCase = true) == true)
    // Only buttons on screen have bounds: searching or removing a button must not leave a hidden one to press or drag onto.
    val bounds = remember(access.shown.id, query, items.size) { mutableStateMapOf<Int, Rect>() }
    var dragging by remember { mutableStateOf<Int?>(null) }
    var moved by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    val move by rememberUpdatedState(onMove)
    val drag = Modifier.pointerInput(access.shown.id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { at -> dragging = bounds.entries.firstOrNull { it.value.contains(at) }?.key; moved = false },
            onDrag = { change, _ ->
                change.consume()
                val from = dragging
                val to = bounds.entries.firstOrNull { it.value.contains(change.position) }?.key
                if (from != null && to != null && to != from) { move(from, to); dragging = to; moved = true }
            },
            onDragEnd = { if (!moved) menuFor = dragging; dragging = null },
            onDragCancel = { dragging = null },
        )
    }
    val content: @Composable () -> Unit = {
        items.forEachIndexed { index, item ->
            if (!matches(item)) return@forEachIndexed
            Box(Modifier.onGloballyPositioned { bounds[index] = it.boundsInParent() }.then(if (item.kind == QuickAccessItem.Kind.GROUP) Modifier.fillMaxWidth() else Modifier)) {
                if (item.kind == QuickAccessItem.Kind.GROUP) Text(item.value, Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp), color = MutedInk, fontSize = 11.sp)
                else QuickAccessButton(item, settings, host, brushes, language, list, lifted = dragging == index, tileSize = tileSize)
                DropdownMenu(menuFor == index, { menuFor = null }, shape = RoundedCornerShape(10.dp)) {
                    StudioMenuItem(text = { Text(tr("Remove", "移除")) }, onClick = { menuFor = null; onRemove(index) })
                }
            }
        }
    }
    when {
        list -> Column(drag.fillMaxWidth()) { content() }
        wrap -> FlowRow(drag.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) { content() }
        else -> Row(drag, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** What a button shows and does: resolved from the commands, brushes and colours the editor has now. */
private class QuickAccessFace(val name: String, val icon: androidx.compose.ui.graphics.vector.ImageVector?, val color: Int?, val selected: Boolean, val enabled: Boolean, val run: () -> Unit)

private fun face(item: QuickAccessItem, settings: AppSettings, host: EditorCommandHost, brushes: List<ImportedBrush>, language: UiLanguage): QuickAccessFace? = when (item.kind) {
    QuickAccessItem.Kind.SEPARATOR, QuickAccessItem.Kind.GROUP -> null
    QuickAccessItem.Kind.COMMAND -> {
        val spec = CommandCatalog.find(item.value, settings.autoActions)
        val command = host.registry[item.value]
        if (spec == null) QuickAccessFace(item.value, InkloomIcons.Alert, null, false, false) {}
        else QuickAccessFace(commandLabel(spec, settings, language), commandIcon(spec, command?.swapped?.invoke() == true), null,
            command?.selected?.invoke() == true, command?.enabled?.invoke() == true) { host.registry.run(item.value) }
    }
    QuickAccessItem.Kind.COLOR -> item.argb.let { argb ->
        QuickAccessFace("#" + item.value.takeLast(6), null, argb, argb != null && argb == host.currentColor(), argb != null) { argb?.let(host.setColor) }
    }
    QuickAccessItem.Kind.BRUSH -> brushes.firstOrNull { it.id == item.value }.let { brush ->
        QuickAccessFace(brush?.name ?: language.text("Missing brush", "笔刷已删除"), if (brush != null) InkloomIcons.Brush else InkloomIcons.Alert, null, false, brush != null) { brush?.let(host.selectBrush) }
    }
}

@Composable
private fun QuickAccessButton(item: QuickAccessItem, settings: AppSettings, host: EditorCommandHost, brushes: List<ImportedBrush>, language: UiLanguage, list: Boolean, lifted: Boolean,
                              tileSize: androidx.compose.ui.unit.Dp = TILE) {
    val face = face(item, settings, host, brushes, language)
    if (face == null) {
        if (list) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(OutlineSoft))
        else Box(Modifier.padding(horizontal = 3.dp).width(1.dp).height(24.dp).background(OutlineSoft))
        return
    }
    val shape = RoundedCornerShape(8.dp)
    val tile = Modifier.clip(shape).background(if (face.selected || lifted) SageContainer else Color.Transparent)
        .clickable(enabled = face.enabled, onClick = face.run).semantics { contentDescription = face.name }
    val mark: @Composable () -> Unit = {
        if (face.color != null) Box(Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(Color(face.color)).border(1.dp, OutlineSoft, RoundedCornerShape(6.dp)))
        else face.icon?.let { Icon(it, null, Modifier.size(19.dp), tint = if (face.enabled) Ink else MutedInk) }
    }
    if (list) Row(tile.fillMaxWidth().height(34.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        mark()
        Text(face.name, color = if (face.enabled) Ink else MutedInk, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Box(tile.size(tileSize), contentAlignment = Alignment.Center) { mark() }
}

/** Notebook buttons mirror the current Quick Access set without a second brush library. */
@Composable
internal fun NotebookBrushBar(
    access: QuickAccess, brushes: List<ImportedBrush>, selectedId: String?, enabled: Boolean,
    onSelect: (ImportedBrush) -> Unit, onChange: (QuickAccess) -> Unit, onImport: () -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val favorites = remember(access, brushes) {
        val byId = brushes.filter { !it.hidden && it.toolBinding.isSupported }.associateBy { it.id }
        access.shown.items.filter { it.kind == QuickAccessItem.Kind.BRUSH }
            .mapNotNull { byId[it.value] }.distinctBy { it.id }
    }
    Row(Modifier.fillMaxWidth().background(Paper).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (favorites.isNotEmpty()) Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState())) {
            favorites.forEach { brush ->
                StudioFilterChip(selected = selectedId == brush.id, enabled = enabled, onClick = { onSelect(brush) },
                    label = { Text(brush.name, Modifier.widthIn(max = 160.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        val manage = tr("Favorite brushes", "收藏笔刷")
        val importLabel = tr("Import brushes", "导入笔刷")
        if (favorites.isEmpty()) {
            TextButton(onClick = { picking = true }, enabled = enabled) { Text(manage) }
            TextButton(onClick = onImport, enabled = enabled) { Text(importLabel) }
        } else {
            IconButton(onClick = { picking = true }, enabled = enabled) { Icon(InkloomIcons.Star, manage) }
            IconButton(onClick = onImport, enabled = enabled) { Icon(InkloomIcons.Download, importLabel) }
        }
    }
    if (picking) BrushPickerDialog(brushes.filter { !it.hidden && it.toolBinding.isSupported }, onPick = { brush ->
        val item = QuickAccessItem.brush(brush.id)
        val index = access.shown.items.indexOf(item)
        onChange(if (index < 0) QuickAccessSets.withItem(access, item) else QuickAccessSets.withoutItem(access, index))
        picking = false
    }, onDismiss = { picking = false }, favorites = favorites.map { it.id }.toSet(),
        full = access.shown.items.size >= QuickAccessSets.MAX_ITEMS)
}

@Composable
private fun BrushPickerDialog(brushes: List<ImportedBrush>, onPick: (ImportedBrush) -> Unit, onDismiss: () -> Unit,
    favorites: Set<String>? = null, full: Boolean = false) {
    var search by remember { mutableStateOf("") }
    val shown = brushes.filter { search.isBlank() || it.name.contains(search.trim(), ignoreCase = true) }
        .let { matches -> if (favorites == null) matches else matches.sortedWith(
            compareByDescending<ImportedBrush> { it.id in favorites }.thenByDescending { it.format == app.inkloom.model.BrushFormat.SUT }
        ) }
    StudioDialog(onDismissRequest = onDismiss, title = {
        Text(if (favorites == null) tr("Brush", "笔刷") else tr("Favorite brushes", "收藏笔刷"))
    },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
        text = {
            Column(Modifier.fillMaxWidth()) {
                StudioOutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, leadingIcon = { Icon(InkloomIcons.Search, tr("Search", "搜索")) })
                if (full) Text(tr("Quick Access is full", "快捷访问已满"))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(top = 6.dp)) {
                    items(shown, key = { it.id }) { brush ->
                        StudioMenuItem(text = { Text(brush.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(if (favorites?.contains(brush.id) == true) InkloomIcons.Check else InkloomIcons.Brush,
                                null, Modifier.size(18.dp)) }, enabled = !full || favorites?.contains(brush.id) == true,
                            onClick = { onPick(brush) })
                    }
                }
            }
        })
}

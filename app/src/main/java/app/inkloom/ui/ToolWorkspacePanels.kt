package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.FillSubTool
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.GradientEdgeMode
import app.inkloom.document.GradientKind
import app.inkloom.document.ShapeKind
import app.inkloom.importer.BrushRoleClassifier
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ToolPropertyPins
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.text
import app.inkloom.settings.BrushToolKinds
import app.inkloom.settings.ToolPaletteEntry
import app.inkloom.settings.ToolPaletteLayout
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper

/** The current tool's sub tools (Tool Group): brushes with their strokes, or the tool's own sub tools with icons. */
@Composable
internal fun WorkspaceSubtoolsPanel(
    tool: EditorTool,
    brushes: List<ImportedBrush>,
    selectedBrushId: String?,
    settings: AppSettings,
    onBrush: (ImportedBrush) -> Unit,
    subtools: List<ToolSubtool>,
    modifier: Modifier = Modifier,
    /** Off where something above already draws the line, as the tool pop-up's frame does. */
    topDivider: Boolean = true,
    headerAction: (@Composable () -> Unit)? = null,
) {
    val language = settings.language
    val brushTool = tool in setOf(EditorTool.PEN, EditorTool.ERASER, EditorTool.SMUDGE, EditorTool.LIQUIFY)
    // A drawing tool's sub tools are its own kind's brushes: the Pencil palette lists no pens.
    val kind = BrushToolKinds.current(tool, brushes.firstOrNull { it.id == selectedBrushId }, settings.brushGroupKinds)
    val variants = remember(brushes, tool, kind, settings.brushGroupKinds) {
        if (brushTool) brushes.filter { !it.hidden && BrushRoleClassifier.editorTool(it) == tool &&
            (kind == null || BrushToolKinds.of(it, settings.brushGroupKinds) == kind) }
        else emptyList()
    }
    val listState = key(tool) { rememberLazyListState() }
    val selectedSubtool = subtools.indexOfFirst(ToolSubtool::selected)
    val selectedVariant = if (brushTool) selectedBrushId to variants.indexOfFirst { it.id == selectedBrushId }
        else subtools.getOrNull(selectedSubtool)?.key to selectedSubtool
    RevealSelectedItem(listState, tool, selectedVariant.first, selectedVariant.second)
    Column(modifier.fillMaxSize().background(Paper)) {
        if (topDivider) HorizontalDivider(color = app.inkloom.ui.theme.OutlineSoft)
        if (headerAction != null) Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(toolLabel(tool, language), Modifier.weight(1f), color = Ink, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            headerAction()
        }
        LazyColumn(state = listState, modifier = Modifier.semantics { contentDescription = language.text("Subtool list", "子工具列表") }, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (brushTool) {
                items(variants, key = ImportedBrush::id) { brush ->
                    val isSelected = brush.id == selectedBrushId
                    Row(Modifier.fillMaxWidth().semantics { selected = isSelected }.background(if (isSelected) app.inkloom.ui.theme.SageContainer else Color.Transparent,
                        RoundedCornerShape(8.dp)).clickable { onBrush(brush) }.padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        BrushStrokePreview(brush, language, Modifier.size(width = 74.dp, height = 27.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(brush.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f), fontSize = 12.sp, lineHeight = 15.sp, color = if (isSelected) Ink else MutedInk)
                        if (isSelected) Icon(InkloomIcons.Check, null, Modifier.size(16.dp), tint = Ink)
                    }
                }
            } else items(subtools, key = ToolSubtool::key) { subtool -> ToolSubtoolRow(subtool) }
        }
    }
}

/** A plain choice row, for lists that have no picture of their own. */
@Composable
internal fun WorkspaceSubtoolRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(label, Modifier.fillMaxWidth().semantics { this.selected = selected }.background(if (selected) app.inkloom.ui.theme.SageContainer else Color.Transparent,
        RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        color = if (selected) Ink else MutedInk, fontSize = 12.sp)
}

/** The current tool's Tool Settings: the brush's own for brushes, otherwise the tool's pinned settings and "More". */
@Composable
internal fun WorkspaceToolPropertiesPanel(
    tool: EditorTool,
    brushSize: Float,
    brushOpacity: Float,
    settings: AppSettings,
    onBrushSize: (Float) -> Unit,
    onBrushOpacity: (Float) -> Unit,
    onSettings: (AppSettings) -> Unit,
    modifier: Modifier = Modifier,
    /** Every setting the tool offers now (see [toolSettings]). */
    toolSettings: List<ToolSetting> = emptyList(),
    vectorLayer: Boolean = false,
    /** The brush's own Tool Settings, which take the place of the plain size and opacity for a brush. */
    brushSettings: (@Composable (dynamics: BrushDynamicsPopupState) -> Unit)? = null,
    /** Whole-pixel sizes for a pixel-art page, as the context bar uses. */
    pixelSizes: Boolean = false,
    onSizeFinished: () -> Unit = {},
    brushDynamics: BrushDynamicsBinding? = null,
    /** Off where something above already draws the line, as the brush pop-up's divider does. */
    topDivider: Boolean = true,
    /** The sub tool's name for the header; the tool's name when null. */
    title: String? = null,
    /** The tool's sub tools, switched with a tap above its settings; empty where another palette lists them. */
    subtools: List<ToolSubtool> = emptyList(),
    /** The view tool picked over [tool], whose few settings stand here in full instead of the drawing tool's. */
    viewTool: app.inkloom.settings.ViewToolKind? = null,
) {
    val language = settings.language
    if (viewTool != null) return ViewToolPropertiesPanel(viewTool, toolSettings, subtools, language, modifier, topDivider)
    val dynamicsPopup = rememberBrushDynamicsPopupState()
    val brushLike = tool in setOf(EditorTool.PEN, EditorTool.ERASER, EditorTool.HIGHLIGHTER, EditorTool.SMUDGE, EditorTool.LIQUIFY)
    Column(modifier.fillMaxSize().background(Paper)) {
        if (topDivider) HorizontalDivider(color = app.inkloom.ui.theme.OutlineSoft)
        // The brush's own header names it, so the tool's name shows only for other tools.
        if (brushSettings == null) ToolPropertiesHeader(title ?: toolLabel(tool, language))
        // Short docked panels and large fonts: every property stays reachable by scrolling.
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = panelMetrics.panelPadding, vertical = panelMetrics.panelPaddingVertical),
            verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            if (subtools.isNotEmpty()) ToolSubtoolGrid(subtools)
            if (tool == EditorTool.PEN || tool == EditorTool.ERASER || brushSettings != null) {
                if (brushSettings != null) brushSettings(dynamicsPopup) else {
                    ToolSizeBar(brushSize, onBrushSize, onSizeFinished, pixelSizes, modifier = brushDynamics.hook("size", dynamicsPopup))
                    WorkspacePropertySlider(language.text("Opacity", "不透明度"), "${(brushOpacity * 100).toInt()}%",
                        brushOpacity.coerceIn(0f, 1f), 0f..1f, onBrushOpacity, dynamics = brushDynamics.hook("opacity", dynamicsPopup))
                    brushDynamics?.let { BrushFlowProperty(it, dynamicsPopup) }
                }
                BrushDynamicsPopupHost(dynamicsPopup, brushDynamics)
                if (tool == EditorTool.PEN && vectorLayer) VectorMagnetProperties(settings, onSettings, subTool = brushSettings != null)
            } else if (brushLike) {
                val dynamics = brushDynamics.takeIf { tool != EditorTool.LIQUIFY }
                ToolSizeBar(brushSize, onBrushSize, onSizeFinished, pixelSizes, modifier = dynamics.hook("size", dynamicsPopup))
                if (tool != EditorTool.LIQUIFY) WorkspacePropertySlider(language.text("Opacity", "不透明度"), "${(brushOpacity * 100).toInt()}%",
                    brushOpacity.coerceIn(0f, 1f), 0f..1f, onBrushOpacity, dynamics = dynamics.hook("opacity", dynamicsPopup))
                dynamics?.let { BrushFlowProperty(it, dynamicsPopup) }
                BrushDynamicsPopupHost(dynamicsPopup, dynamics)
            }
            val rows = if (brushLike) toolSettings.filterNot { it.id == ToolPropertyPins.SIZE || it.id == ToolPropertyPins.OPACITY } else toolSettings
            if (rows.isNotEmpty()) ToolSettingsColumn(rows, settings.toolPropertyPins.pinned(tool, rows.map(ToolSetting::id)),
                onPinned = { id, on -> onSettings(settings.copy(toolPropertyPins = settings.toolPropertyPins.toggled(tool, id, on))) })
        }
    }
}

@Composable
private fun ToolPropertiesHeader(title: String) {
    Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Ink, fontSize = 13.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    HorizontalDivider(color = app.inkloom.ui.theme.OutlineSoft)
}

@Composable
private fun ViewToolPropertiesPanel(kind: app.inkloom.settings.ViewToolKind, rows: List<ToolSetting>, subtools: List<ToolSubtool>,
    language: app.inkloom.settings.UiLanguage, modifier: Modifier, topDivider: Boolean) {
    Column(modifier.fillMaxSize().background(Paper)) {
        if (topDivider) HorizontalDivider(color = app.inkloom.ui.theme.OutlineSoft)
        ToolPropertiesHeader(viewToolLabel(kind, language))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = panelMetrics.panelPadding, vertical = panelMetrics.panelPaddingVertical),
            verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            if (subtools.isNotEmpty()) ToolSubtoolGrid(subtools)
            rows.forEach { it.row(Modifier.fillMaxWidth()) }
        }
    }
}

/** A tool's short name, as the tool rail and its organizer show it. */
internal fun toolLabel(tool: EditorTool, language: app.inkloom.settings.UiLanguage): String = when (tool) {
    EditorTool.PEN -> language.text("Brush", "笔刷")
    EditorTool.HIGHLIGHTER -> language.text("Marker", "标记笔")
    EditorTool.ERASER -> language.text("Eraser", "橡皮")
    EditorTool.EYEDROPPER -> language.text("Eyedropper", "吸管")
    EditorTool.SELECT -> language.text("Selection", "选区")
    EditorTool.SHAPE -> language.text("Shape", "形状")
    EditorTool.TEXT -> language.text("Text", "文字")
    EditorTool.NOTE -> language.text("Note", "便笺")
    EditorTool.LINK -> language.text("Link", "链接")
    EditorTool.IMAGE -> language.text("Image", "图片")
    EditorTool.LASER -> language.text("Laser", "激光笔")
    EditorTool.FILL -> language.text("Fill", "填充")
    EditorTool.GRADIENT -> language.text("Gradient", "渐变")
    EditorTool.SMUDGE -> language.text("Blend", "混色")
    EditorTool.LIQUIFY -> language.text("Liquify", "液化")
    EditorTool.CORRECT_LINE -> language.text("Correct line", "线条修正")
    EditorTool.RULER -> language.text("Ruler", "尺规")
    EditorTool.FRAME -> language.text("Frame border", "分格")
}

/** A rail entry's name: the drawing tools by their kind (the Pen, Eraser and Blend buttons included). */
private fun railEntryLabel(entry: ToolPaletteEntry, language: app.inkloom.settings.UiLanguage): String = when (entry) {
    is ToolPaletteEntry.Kind -> brushKindLabel(entry.kind, language)
    is ToolPaletteEntry.View -> viewToolLabel(entry.kind, language)
    is ToolPaletteEntry.Tool -> when (entry.tool) {
        EditorTool.PEN -> brushKindLabel(app.inkloom.settings.BrushToolKind.PEN, language)
        EditorTool.ERASER -> brushKindLabel(app.inkloom.settings.BrushToolKind.ERASER, language)
        EditorTool.SMUDGE -> brushKindLabel(app.inkloom.settings.BrushToolKind.BLEND, language)
        else -> toolLabel(entry.tool, language)
    }
    ToolPaletteEntry.Separator -> ""
}

/** Reorders the tool rail by long-press drags; opened from the rail's own menu. */
@Composable
internal fun ToolPaletteOrganizerDialog(settings: AppSettings, onSettings: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    val language=settings.language
    var entries by remember(settings.toolPaletteLayout) { mutableStateOf(ToolPaletteLayout.decode(settings.toolPaletteLayout)) }
    val latestEntries by rememberUpdatedState(entries)
    StudioDialog(
        onDismissRequest=onDismiss,
        title={Text(language.text("Customize tool rail", "自定义工具栏"))},
        text={Column(Modifier.dialogContentWidth(300.dp, 420.dp).heightIn(max=560.dp)) {
            LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                itemsIndexed(entries,key={ index,entry -> when(entry) { is ToolPaletteEntry.Tool -> entry.tool.name; is ToolPaletteEntry.Kind -> "kind-${entry.kind.name}"; is ToolPaletteEntry.View -> "view-${entry.kind.name}"; ToolPaletteEntry.Separator -> "separator-$index" } }) { index,entry ->
                    when(entry) {
                        is ToolPaletteEntry.Tool, is ToolPaletteEntry.Kind, is ToolPaletteEntry.View -> {
                            val name = railEntryLabel(entry, language)
                            val latestIndex by rememberUpdatedState(index)
                            Row(Modifier.fillMaxWidth().height(42.dp).background(app.inkloom.ui.theme.SageContainer,RoundedCornerShape(5.dp))
                                .pointerInput(entry) {
                                    var current=latestIndex
                                    var travel=0f
                                    var pending=latestEntries
                                    // The coroutine outlives one gesture: start each drag from the current order.
                                    detectDragGesturesAfterLongPress(onDragStart={ current=latestIndex; pending=latestEntries; travel=0f }, onDragEnd={
                                        onSettings(settings.copy(toolPaletteLayout=ToolPaletteLayout.encode(pending)))
                                    },onDragCancel={ entries=ToolPaletteLayout.decode(settings.toolPaletteLayout) }) { change,amount ->
                                        change.consume();travel+=amount.y
                                        while(kotlin.math.abs(travel)>=30f) {
                                            val direction=if(travel>0) 1 else -1
                                            val next=(current+direction).coerceIn(0,pending.lastIndex)
                                            if(next==current) { travel=0f;break }
                                            pending=ToolPaletteLayout.move(pending,current,if(direction>0) current+2 else current-1)
                                            entries=pending;current=next;travel-=direction*30f
                                        }
                                    }
                                }.semantics { contentDescription = language.text("Reorder tool $name", "拖动排序工具 $name") }
                                .padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                                Icon(InkloomIcons.Grip,null,Modifier.size(18.dp),tint=MutedInk)
                                Spacer(Modifier.width(8.dp));Text(name,Modifier.weight(1f),color=Ink,fontSize=12.sp)
                            }
                        }
                        ToolPaletteEntry.Separator -> Row(Modifier.fillMaxWidth().height(30.dp),verticalAlignment=Alignment.CenterVertically) {
                            HorizontalDivider(Modifier.weight(1f),color=app.inkloom.ui.theme.OutlineSoft)
                            IconButton({
                                val next=ToolPaletteLayout.removeSeparator(entries,index);entries=next
                                onSettings(settings.copy(toolPaletteLayout=ToolPaletteLayout.encode(next)))
                            },Modifier.size(30.dp)) { Icon(InkloomIcons.Trash,language.text("Remove separator", "删除分隔线"),Modifier.size(16.dp),tint=MutedInk) }
                        }
                    }
                }
            }
            TextButton({
                val next=ToolPaletteLayout.addSeparator(entries);entries=next
                onSettings(settings.copy(toolPaletteLayout=ToolPaletteLayout.encode(next)))
            }) { Icon(InkloomIcons.Minus,null);Spacer(Modifier.width(6.dp));Text(language.text("Add separator", "添加分隔线")) }
        }},
        confirmButton={TextButton(onClick=onDismiss){Text(language.text("Done", "完成"))}},
        dismissButton={TextButton(onClick={
            val next=ToolPaletteLayout.defaultEntries;entries=next
            onSettings(settings.copy(toolPaletteLayout=ToolPaletteLayout.encode(next)))
        }){Text(language.text("Reset", "恢复默认"))}},
    )
}

@Composable
internal fun WorkspacePropertySwitch(label: String, checked: Boolean, modifier: Modifier = Modifier,
                                    onCheckedChange: (Boolean) -> Unit) {
    // The whole row, including its label, is one switch target for touch and accessibility.
    PropertySwitch(label, checked, onCheckedChange, modifier)
}

/** A tool setting as a [PropertyBar]; [valueLabel] is the current value as shown, and typing reads it back. */
@Composable
internal fun WorkspacePropertySlider(label: String, valueLabel: String, value: Float,
                                    range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit,
                                    onFinished: () -> Unit = {}, dynamics: DynamicsRowHook? = null) {
    PropertyBar(label, value, range, onValue, onFinished = onFinished, format = { valueLabel },
        dynamics = dynamics?.state, onDynamics = dynamics?.open,
        modifier = Modifier.padding(vertical = PropertyRowGap / 2).then(dynamics?.anchor ?: Modifier))
}

/** The brush's own flow, edited live like its dynamics. */
@Composable
private fun BrushFlowProperty(binding: BrushDynamicsBinding, popup: BrushDynamicsPopupState) {
    if ("flow" !in binding.offered) return
    val option = app.inkloom.brushpresetv5.BrushOptionDescriptors.option("flow")
    val flow = option.get(binding.preset)
    WorkspacePropertySlider(tr("Flow", "流量"), "${(flow * 100).roundToInt()}%", flow, option.valueRange,
        { binding.onPreset(option.apply(binding.preset, it)) }, onFinished = binding.onFinished,
        dynamics = binding.hook("flow", popup))
}

package app.inkloom.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import android.view.PointerIcon as AndroidPointerIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.inkloom.settings.*
import app.inkloom.ui.theme.*

internal class EditorPanelState(context: Context) {
    private val store = EditorWorkspaceStore(context)
    private val hadOwnLayout = store.hasSaved()
    private val initial = store.load()
    var layout by mutableStateOf(initial.layout)
    var namedLayouts by mutableStateOf(initial.namedLayouts)
        private set

    private fun updateNamedLayouts(next: NamedPanelLayouts) {
        if (next == namedLayouts) return
        namedLayouts = store.updateNamedLayouts(next).namedLayouts
    }
    fun backup() = store.load()
    fun restoreBackup(backup: PanelWorkspaceBackup) {
        val restored = store.restore(backup)
        layout = restored.layout
        namedLayouts = restored.namedLayouts
    }
    /**
     * Restores the workspace of a settings backup. One made before the move to [DefaultWorkspace]
     * moves now, as an install does, its layout kept as [previousName]: the moved workspace's tool
     * rail comes back for the caller to apply, or null when the backup's own layout stays.
     */
    fun restoreSettingsBackup(backup: PanelWorkspaceBackup, previousName: String, settings: AppSettings): NamedPanelLayout? {
        val restored = store.restore(backup, keepVersion = true)
        layout = restored.layout
        namedLayouts = restored.namedLayouts
        return moveToDefault(previousName, settings, hadOwnLayout = true, inDefault = false)
    }

    private val workspacePreferences = context.getSharedPreferences("inkloom_workspace", Context.MODE_PRIVATE)
    /** The workspace in use: the one last saved or switched to. Reload goes back to it as saved. */
    var currentWorkspace by mutableStateOf(workspacePreferences.getString("current", null))
        private set
    private fun use(workspace: String) {
        currentWorkspace = workspace
        workspacePreferences.edit().putString("current", workspace).apply()
    }
    /** Workspace import settings: what a switch applies of the shortcuts and command bar a workspace carries. */
    var importSettings by mutableStateOf(WorkspaceImportSettings(workspacePreferences.getBoolean("importShortcuts", true),
        workspacePreferences.getBoolean("importCommandBar", true), workspacePreferences.getBoolean("importAsk", true)))
        private set
    fun updateImportSettings(next: WorkspaceImportSettings) {
        importSettings = next
        workspacePreferences.edit().putBoolean("importShortcuts", next.shortcuts).putBoolean("importCommandBar", next.commandBar)
            .putBoolean("importAsk", next.ask).apply()
    }
    /** A workspace just switched to that carries shortcuts or a command bar, until they are applied or declined. */
    var pendingImport by mutableStateOf<NamedPanelLayout?>(null)
    /** The import settings opened by themselves, from their command. */
    var importSettingsOpen by mutableStateOf(false)

    /** Saves the layout with the tool rail, shortcuts and command bar of [settings]; it becomes the workspace in use. */
    fun saveNamedLayout(name: String, settings: AppSettings) {
        updateNamedLayouts(namedLayouts.save(name, layout, ToolRailLayout.capture(settings), settings))
        namedLayouts.entries.firstOrNull { it.name.equals(name.trim().take(40), ignoreCase = true) }?.let { use(it.name) }
    }
    fun renameNamedLayout(oldName: String, newName: String) {
        updateNamedLayouts(namedLayouts.rename(oldName, newName))
        if (currentWorkspace == oldName) namedLayouts.entries.firstOrNull { it.name == newName.trim().take(40) }?.let { use(it.name) }
    }
    fun deleteNamedLayout(name: String) = updateNamedLayouts(namedLayouts.delete(name))
    fun restoreNamedLayout(name: String): NamedPanelLayout? {
        val saved = namedLayouts.entries.firstOrNull { it.name == name } ?: return null
        commit(saved.layout)
        use(saved.name)
        if (saved.carriesSettings) pendingImport = saved
        return saved
    }
    /** Switches to a built-in workspace; the caller applies its tool rail. */
    fun applyBuiltIn(workspace: BuiltInWorkspace): NamedPanelLayout {
        val saved = BuiltInWorkspaces.snapshot(workspace)
        commit(saved.layout)
        use(WorkspaceCarry.builtInKey(workspace))
        return saved
    }
    /**
     * Opens [DefaultWorkspace] once on this install, whatever document the editor shows; a layout
     * the user had is kept as the workspace [previousName]. The caller applies the returned tool rail.
     */
    fun adoptDefault(previousName: String, settings: AppSettings): NamedPanelLayout? = moveToDefault(previousName, settings,
        hadOwnLayout, inDefault = WorkspaceCarry.isBuiltIn(currentWorkspace, DefaultWorkspace.workspace))

    private fun moveToDefault(previousName: String, settings: AppSettings, hadOwnLayout: Boolean, inDefault: Boolean): NamedPanelLayout? {
        val moved = store.adoptDefault(previousName, settings, hadOwnLayout, inDefault) ?: return null
        layout = moved.layout
        namedLayouts = moved.namedLayouts
        use(WorkspaceCarry.builtInKey(DefaultWorkspace.workspace))
        return BuiltInWorkspaces.snapshot(DefaultWorkspace.workspace)
    }
    /** Reload workspace: the workspace in use as it was saved. The caller applies its tool rail. */
    fun reload(): NamedPanelLayout? {
        val saved = WorkspaceCarry.reloadTarget(currentWorkspace, namedLayouts) ?: return null
        popup = null; penPopup = null; expandedDock = null
        commit(saved.layout)
        if (saved.carriesSettings) pendingImport = saved
        return saved
    }

    /** A palette shown at the pen by its pop-up shortcut (the pop-up palettes): the palette and the pen's place in the window, px. */
    var penPopup by mutableStateOf<Pair<EditorPanel, Offset?>?>(null)
    /** Shows [panel] at [penInWindow], or closes it when it is the one showing. */
    fun popUpAtPen(panel: EditorPanel, penInWindow: Offset?) {
        if (penPopup?.first == panel) { penPopup = null; return }
        popup = null
        penPopup = panel to penInWindow
    }
    fun commit(next: EditorPanelLayout) {
        layout = store.updateLayout(next).layout
    }
    var activeTabId: String? = null
    /** The palette open as a pop-up from an icon or hidden dock (the simple view); tapping outside closes it. */
    var popup by mutableStateOf<EditorPanel?>(null)
    /** An icon dock shown in full for now because a palette set to "display as tab" was opened from it. */
    var expandedDock by mutableStateOf<String?>(null)
    fun raise(rootId: String, tabId: String) {
        activeTabId = tabId
        val root = layout.floating.firstOrNull { it.node.id == rootId } ?: return
        if (layout.floating.lastOrNull() != root) commit(layout.copy(floating = layout.floating - root + root))
    }
    /** The workspace size in dp, kept by the panel host so opening a window can find a free spot. */
    var viewport: PanelRect? = null
    /** Where the workspace's top-left sits in its window, in px. */
    var windowOrigin: Offset = Offset.Zero
    fun show(panel: EditorPanel, open: Boolean) {
        if (!open && popup == panel) popup = null
        val shown = BrushPanelPairing.withOpen(layout, panel, open)
        if(shown.open == layout.open) return
        commit(viewport?.takeIf { open }?.let { PanelPlacement.openWhereFree(shown, layout.open, panel, it.width, it.height) } ?: shown)
    }
    private fun collapsed(panel: EditorPanel) = EditorPanelLayouts.inCollapsedDock(layout, panel, expandedDock)
    /** Visible on screen: in a full dock or window, or as the current pop-up of a collapsed dock. */
    fun shown(panel: EditorPanel) = panel in layout.open && (!collapsed(panel) || popup == panel)
    /**
     * A toolbar button closing its palette: a palette in an icon or hidden dock only closes its
     * pop-up and keeps its icon; elsewhere the palette closes.
     */
    fun hide(panel: EditorPanel) {
        val column = EditorPanelLayouts.dockColumnOf(layout, panel)
        when {
            panel in layout.open && collapsed(panel) -> if (popup == panel) popup = null
            // A palette shown as a tab of a temporarily expanded icon dock folds the dock back to icons.
            panel in layout.open && column != null && column.id == expandedDock -> expandedDock = null
            else -> show(panel, false)
        }
    }
    fun setDockDisplay(id: String, display: DockDisplay) {
        popup = null
        expandedDock = null
        commit(EditorPanelLayouts.setDockDisplay(layout, id, display))
    }
    /** An icon in an icon or hidden dock: a tab palette expands the dock with it in front, the others pop up. */
    fun openFromDock(panel: EditorPanel) {
        if (popup == panel) { popup = null; return }
        focus(panel)
    }
    fun setTabPalette(panel: EditorPanel, tab: Boolean) = commit(EditorPanelLayouts.setTabPalette(layout, panel, tab))
    private fun owner(panel: EditorPanel): PanelNode.Tabs? {
        fun find(node: PanelNode): PanelNode.Tabs? = when (node) {
            is PanelNode.Tabs -> node.takeIf { panel in it.panels }
            is PanelNode.Split -> find(node.first) ?: find(node.second)
            is PanelNode.Canvas, is PanelNode.Space -> null
        }
        return find(layout.dock) ?: layout.floating.firstNotNullOfOrNull { find(it.node) }
    }
    fun isActive(panel: EditorPanel): Boolean = panel in layout.open && (if (collapsed(panel)) popup == panel else owner(panel)?.let {
        it.active == panel && it.id == activeTabId
    } == true)
    fun focus(panel: EditorPanel) {
        if (panel !in layout.open) return
        val tabId = owner(panel)?.id ?: return
        activeTabId = tabId
        if (collapsed(panel)) {
            if (panel !in layout.tabPalettes) { popup = panel; return }
            popup = null
            expandedDock = EditorPanelLayouts.dockColumnOf(layout, panel)?.id
        }
        val selected = EditorPanelLayouts.select(layout, panel)
        val root = selected.floating.firstOrNull { EditorPanelLayouts.find(it.node, tabId) != null }
        commit(if (root == null || selected.floating.lastOrNull() == root) selected
            else selected.copy(floating = selected.floating - root + root))
    }
    /** The colour chips: opening shows the Color Wheel alone; the other colour palettes open from Views. */
    fun colors(open: Boolean) {
        val colors=EditorPanel.entries.filter { it.ordinal >= EditorPanel.WHEEL.ordinal }.toSet()
        if(!open) commit(layout.copy(open=layout.open-colors))
        else {
            show(EditorPanel.WHEEL, true)
            focus(EditorPanel.WHEEL)
        }
    }
    fun closeTopPanel(onClose: (EditorPanel) -> Unit): Boolean {
        if (penPopup != null) { penPopup = null; return true }
        if (popup != null) { popup = null; return true }
        if (expandedDock != null) { expandedDock = null; return true }
        val slots = EditorPanelLayouts.slots(layout, 1000f, 800f).filterNot(PanelSlot::collapsed)
        val tabs = (slots.firstOrNull { it.node.id == activeTabId && it.node is PanelNode.Tabs }
            ?: slots.lastOrNull { it.node is PanelNode.Tabs })?.node as? PanelNode.Tabs ?: return false
        show(tabs.active, false)
        onClose(tabs.active)
        return true
    }
}

@Composable
internal fun rememberEditorPanelState(): EditorPanelState {
    val context=LocalContext.current.applicationContext
    return remember(context) { EditorPanelState(context) }
}

private data class PanelDrag(
    val original: EditorPanelLayout, val sourceId: String, val panel: EditorPanel?,
    val start: PanelRect, val x: Float, val y: Float,
    val dx: Float=0f, val dy: Float=0f, val target: PanelDropTarget?=null,
)

private data class PanelResize(
    val original: EditorPanelLayout, val id: String, val grip: PanelGrip?,
    val floating: Boolean, val start: Offset,
)

/** One render host per panel group. During a drag its existing contents move, never a second copy. */
@Composable
internal fun EditorPanels(
    state: EditorPanelState,
    onClose: (EditorPanel) -> Unit,
    onReleaseInput: () -> Unit = {},
    backDismissEnabled: Boolean = true,
    onBackBeforePanels: () -> Boolean = { false },
    canvas: @Composable () -> Unit,
    /** A strip under the canvas, inside the canvas area: the open canvases and the status line. */
    canvasFooter: (@Composable () -> Unit)? = null,
    content: @Composable (EditorPanel) -> Unit,
) {
    val density=LocalDensity.current.density
    val context=LocalContext.current
    val language=LocalUiLanguage.current
    fun title(panel: EditorPanel) = editorPanelTitle(panel, language)
    fun icon(panel: EditorPanel) = editorPanelIcon(panel)
    var drag by remember { mutableStateOf<PanelDrag?>(null) }
    var resize by remember { mutableStateOf<PanelResize?>(null) }
    val gestureDown = remember { arrayOf(Offset.Zero) }
    val dragFocus = remember { FocusRequester() }
    val gestureOrigin = remember { arrayOfNulls<EditorPanelLayout>(1) }
    val currentClose by rememberUpdatedState(onClose)
    val holder=rememberSaveableStateHolder()
    val currentContent by rememberUpdatedState(content)
    val compactPanels by rememberUpdatedState(state.layout.compact)
    // Opening the editor: the canvas and the panels' frames come first, then the open panels' insides
    // one per frame, with a short pause between them so touches and other work get a turn; opening
    // a file is never one long run of frames. The pause is counted in frames, not with a timer, so
    // a test clock that drives the frames also reveals the panels.
    var panelsShown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (panelsShown < state.layout.open.size) {
            val from = withFrameNanos { it }
            while (withFrameNanos { it } - from < PANEL_REVEAL_PAUSE_MS * 1_000_000L) Unit
            panelsShown++
        }
        panelsShown = Int.MAX_VALUE
    }
    val bodies = remember {
        EditorPanel.entries.associateWith { panel -> movableContentOf {
            holder.SaveableStateProvider(panel.name) {
                val slot = state.layout.open.sortedBy(EditorPanel::ordinal).indexOf(panel)
                if (slot < panelsShown) CompositionLocalProvider(LocalCompactPanels provides compactPanels) { currentContent(panel) }
            }
        } }
    }
    val releaseInput by rememberUpdatedState(onReleaseInput)
    fun cancel() { val original=drag?.original ?: return; state.commit(original); drag=null; releaseInput() }
    fun cancelResize() {
        resize?.let { state.commit(it.original) }
        resize = null
        releaseInput()
    }
    fun closeCurrent(tabs: PanelNode.Tabs) {
        state.show(tabs.active,false)
        currentClose(tabs.active); releaseInput()
    }
    BackHandler(backDismissEnabled && drag == null && resize == null && state.layout.open.isNotEmpty()) {
        if (!onBackBeforePanels()) {
            if (state.closeTopPanel(currentClose)) releaseInput()
        }
    }
    BackHandler(drag != null || resize != null) { if (resize != null) cancelResize() else cancel() }
    DisposableEffect(Unit) { onDispose {
        resize?.let { state.commit(it.original) }; resize=null; drag=null
    } }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { state.windowOrigin = it.positionInWindow() }
        .background(Workspace).focusRequester(dragFocus).focusable().onPreviewKeyEvent {
        if(it.key==Key.Escape && (drag!=null || resize!=null)) {
            if (resize != null) cancelResize() else cancel(); true
        } else false
    }) {
        val w=maxWidth.value; val h=maxHeight.value
        LaunchedEffect(w,h) { cancel(); if (resize != null) cancelResize() }
        SideEffect { state.viewport = PanelRect(0f, 0f, w, h) }
        val layout=state.layout
        val expandedDock=state.expandedDock?.takeIf { id -> EditorPanelLayouts.columns(layout.dock).any { it.first.id == id } }
        val slots=EditorPanelLayouts.slots(layout,w,h,expandedDock)
        // A dock expanded for a tab palette goes back to icons; its sizes are not edited meanwhile.
        val expandedColumn=expandedDock?.let { id -> EditorPanelLayouts.columns(layout.dock).first { it.first.id == id }.first }
        fun inExpandedDock(id: String) = expandedColumn?.let { EditorPanelLayouts.find(it, id) != null } == true
        val currentSlots by rememberUpdatedState(slots)
        
        fun begin(slot: PanelSlot, panel: EditorPanel?) {
            if (state.layout.locked) return
            dragFocus.requestFocus()
            // Every title grip belongs to its complete group; only an explicit
            // per-tab grip may detach one leaf from that group.
            val sourceId=if (panel == null) EditorPanelLayouts.groupSourceId(state.layout,slot.node.id) ?: return else slot.node.id
            val shown=currentSlots.firstOrNull { it.node.id==sourceId }?.rect ?: slot.rect
            // A short window trims only the displayed size; dragging must not persist that trim.
            val stored=state.layout.floating.firstOrNull { it.node.id==sourceId }?.rect
            val rect=stored?.let { shown.copy(width=it.width,height=it.height) } ?: shown
            drag=PanelDrag(gestureOrigin[0] ?: state.layout,sourceId,panel,rect,gestureDown[0].x/density,gestureDown[0].y/density)
            if (panel != null) state.layout = EditorPanelLayouts.select(state.layout, panel)
        }
        fun move(point: Offset, delta: Offset) {
            val old=drag ?: return
            val dx=point.x/density-old.x; val dy=point.y/density-old.y
            val moved=old.start.moved(dx,dy)
            val source=EditorPanelLayouts.node(old.original,old.sourceId) ?: return
            val excluded=currentSlots.filter { EditorPanelLayouts.find(source,it.node.id)!=null }.mapTo(mutableSetOf()) { it.node.id }
            // Keep a multi-tab source as a valid tab-reordering target.
            if(old.panel != null && source is PanelNode.Tabs && source.panels.size>1) excluded.remove(source.id)
            var target=EditorPanelLayouts.target(currentSlots,excluded,old.x+dx,old.y+dy,moved,
                delta.x/density,delta.y/density,w,h)
            // A tab's own group takes it back only in its title row (reordering); anywhere else
            // over that group it comes loose and floats, so a short drag never splits the group with itself.
            if (target != null && target.nodeId == old.sourceId) {
                val own = currentSlots.firstOrNull { it.node.id == old.sourceId }?.rect
                if (target.edge != PanelEdge.TAB || own == null || old.y + dy > own.y + EditorPanelLayouts.titleHeight) target = null
            }
            drag=old.copy(dx=dx,dy=dy,target=target)
        }
        fun finish() {
            val d=drag ?: return
            if (!EditorPanelLayouts.intentionalDrag(d.panel,d.dx,d.dy)) { cancel(); return }
            val rect=d.start.moved(d.dx,d.dy).placedWithin(w,h)
            state.commit(EditorPanelLayouts.move(d.original,d.sourceId,d.panel,d.target,rect))
            drag=null; releaseInput()
        }
        fun geometry(rect: PanelRect)=Modifier.offset { androidx.compose.ui.unit.IntOffset((rect.x*density).toInt(),(rect.y*density).toInt()) }
            .size(rect.width.coerceAtLeast(1f).dp,rect.height.coerceAtLeast(1f).dp)
        Box(Modifier.fillMaxSize().pointerInput(w,h) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                gestureOrigin[0] = state.layout
                gestureDown[0] = down.position
                val pendingPerimeterResize = if(!state.layout.locked) state.layout.floating.asReversed().filter { it.node.id !in state.layout.minimized }.firstNotNullOfOrNull { root ->
                    val visible=EditorPanelLayouts.visible(root.node,state.layout.open) ?: return@firstNotNullOfOrNull null
                    val rect=root.rect.bounded(w,h)
                    // The title row owns move/detach/close; a held grip must never turn into a
                    // perimeter resize. Its edges still resize through the explicit handles.
                    if(!rect.contains(down.position.x/density,down.position.y/density) ||
                        down.position.y/density-rect.y < EditorPanelLayouts.titleHeight) null else
                        PanelResizing.gripAt(down.position.x/density-rect.x,down.position.y/density-rect.y,rect.width,rect.height)
                            ?.let { Triple(root.node.id,it,state.layout) }
                } else null
                var perimeterCandidate=pendingPerimeterResize
                var last=down.position
                try {
                    while(true) {
                        val event=awaitPointerEvent(PointerEventPass.Final)
                        if (event.changes.count { it.pressed } > 1 && (resize != null || drag != null)) {
                            if (resize != null) cancelResize() else cancel()
                            break
                        }
                        val change=event.changes.firstOrNull { it.id==down.id } ?: break
                        if(resize==null && drag==null && perimeterCandidate!=null && change.pressed) {
                            val elapsed=change.uptimeMillis-down.uptimeMillis
                            val travel=(change.position-down.position).getDistance()
                            if(elapsed>=viewConfiguration.longPressTimeoutMillis) {
                                val (rootId,grip,original)=perimeterCandidate!!
                                resize=PanelResize(original,rootId,grip,true,down.position)
                                perimeterCandidate=null
                            } else if(travel>viewConfiguration.touchSlop || change.isConsumed) perimeterCandidate=null
                        }
                        val resizing = resize
                        if (resizing != null) {
                            // Compose synthesizes an already-consumed up for ACTION_CANCEL.
                            // A normal release is unconsumed because resize handles only claim down.
                            if (!change.pressed && change.isConsumed) { cancelResize(); break }
                            val delta = (change.position - resizing.start) / density
                            state.layout = when {
                                resizing.grip == null -> PanelResizing.divider(resizing.original, resizing.id, delta.x, delta.y, w, h)
                                resizing.floating -> PanelResizing.floating(resizing.original, resizing.id, resizing.grip, delta.x, delta.y, w, h)
                                else -> PanelResizing.dock(resizing.original, resizing.id, resizing.grip, delta.x, delta.y, w, h)
                            }
                            change.consume()
                            if (!change.pressed) {
                                state.commit(state.layout); resize = null; releaseInput(); break
                            }
                        }
                        if(!change.pressed) break
                        if(drag!=null) move(change.position,change.position-last)
                        last=change.position
                    }
                } finally {
                    if (resize != null) cancelResize()
                }
            }
        }) {
        val canvasRect=slots.firstOrNull { it.node is PanelNode.Canvas }?.rect ?: PanelRect(0f,0f,w,h)
        Box(geometry(canvasRect)) {
            if (canvasFooter == null) canvas()
            else Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { canvas() }
                canvasFooter()
            }
        }
        slots.filter { it.node is PanelNode.Tabs && !it.collapsed }.forEach { slot ->
            val tabs=slot.node as PanelNode.Tabs
            key(tabs.id) {
                val currentSlot by rememberUpdatedState(slot)
                val d=drag
                val individual = d?.sourceId == tabs.id && d.panel != null && tabs.panels.size > 1
                val moving=!individual && d!=null && (d.sourceId==tabs.id || (d.panel==null && EditorPanelLayouts.find(EditorPanelLayouts.node(d.original,d.sourceId) ?: tabs,tabs.id)!=null))
                val rect=if(moving) slot.rect.moved(d!!.dx,d.dy) else slot.rect
                val active=if(individual && tabs.active==d?.panel) tabs.panels.first { it != d.panel } else tabs.active
                // A compact dock keeps short palettes whole; elsewhere one shorter than its title shows as an icon.
                val compact = rect.width < EditorPanelLayouts.compactThreshold(active) || rect.height < if (layout.compact) 40f else 80f
                val minimizable = EditorPanelLayouts.minimizable(slot)
                val minimized = minimizable && tabs.id in layout.minimized
                // Windows float as rounded cards with a shadow; docked palettes sit flush, outlined, and
                // in the compact style meet their neighbours at the dividers' hairline with no outline of their own.
                val frame = if (slot.floating || moving) Modifier.shadow(if (moving) 14.dp else 8.dp, WindowShape).clip(WindowShape)
                    .background(Paper).border(1.dp, OutlineSoft, WindowShape)
                    else if (layout.compact) Modifier.background(Paper) else Modifier.background(Paper).border(1.dp, OutlineSoft)
                Column(geometry(rect).testTag("editor-panel-${tabs.id}").zIndex(if(moving) 100f else if(slot.floating) 5f+layout.floating.indexOfFirst { it.node.id==slot.rootId } else 1f)
                    .then(frame).pointerInput(slot.rootId) {
                        awaitEachGesture { awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial);state.raise(slot.rootId,tabs.id) }
                    }) {
                    if (tabs.panels.singleOrNull()?.let(EditorPanelLayouts::isBar) == true) Row(Modifier.fillMaxSize(),
                        verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Box(Modifier.width(EditorPanelLayouts.groupGripWidth.dp).fillMaxHeight()
                            .semantics { contentDescription=language.text("Move ${title(active).lowercase()}","移动${title(active)}") }
                            .then(if (layout.locked) Modifier else Modifier.pointerInput(tabs.id,slot.rootId) {
                                detectDragGestures(onDragStart={ begin(currentSlot,null) },onDragEnd={ finish() },onDragCancel={ cancel() }) { change,_ -> change.consume() }
                            }),contentAlignment=androidx.compose.ui.Alignment.Center) {
                            Icon(InkloomIcons.Grip,null,Modifier.size(17.dp),tint=MutedInk)
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().clipToBounds(),contentAlignment=androidx.compose.ui.Alignment.CenterStart) {
                            bodies.getValue(active).invoke()
                        }
                    } else {
                    // The compact style: a docked palette has a thin grip, or a short tab row without close.
                    val thin = layout.compact && !slot.floating && !moving
                    val headerHeight = EditorPanelLayouts.headerHeight(layout, tabs, slot.floating || moving)
                    if (thin && tabs.panels.size == 1 && headerHeight <= 0f) Unit
                    else if (thin && tabs.panels.size == 1) Box(Modifier.fillMaxWidth().height(headerHeight.dp).background(Paper)
                        .semantics { contentDescription=language.text("Move ${title(active).lowercase()}","移动${title(active)}") }
                        .then(if (layout.locked) Modifier else Modifier.pointerInput(tabs.id,slot.rootId) {
                            detectDragGestures(onDragStart={ begin(currentSlot,null) },onDragEnd={ finish() },onDragCancel={ cancel() }) { change,_ -> change.consume() }
                        }),contentAlignment=androidx.compose.ui.Alignment.Center) {
                        Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(OutlineSoft))
                    } else
                    Row(Modifier.fillMaxWidth().height(headerHeight.dp).background(Paper),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                        Box(Modifier.width(EditorPanelLayouts.groupGripWidth.dp).fillMaxHeight()
                            .semantics { contentDescription=language.text("Move panel group","移动面板组合") }
                            .pointerInput(tabs.id,slot.rootId) {
                                detectDragGestures(onDragStart={ begin(currentSlot,null) },onDragEnd={ finish() },onDragCancel={ cancel() }) { change,_ -> change.consume() }
                            },contentAlignment=androidx.compose.ui.Alignment.Center) {
                            Icon(InkloomIcons.Grip,null,Modifier.size(17.dp),tint=MutedInk)
                        }
                        Row(Modifier.weight(1f)) {
                            tabs.panels.forEachIndexed { index,panel ->
                                // Tap a tab to bring it forward, drag it to move or detach that palette.
                                Box(Modifier
                                    .width(EditorPanelLayouts.tabWidth(tabs, rect.width, minimizable).dp)
                                    .fillMaxHeight().graphicsLayer { alpha=if(individual && panel==d?.panel) 0f else 1f }.background(if(panel==active) SageContainer else Color.Transparent)
                                    .semantics { contentDescription=language.text("Drag ${title(panel).lowercase()} panel","拖动${title(panel)}面板") }
                                    .then(if (layout.locked) Modifier else Modifier.pointerInput(tabs.id,panel) {
                                        detectDragGestures(onDragStart={ begin(currentSlot,panel) },onDragEnd={ finish() },onDragCancel={ cancel() }) { change,_ -> change.consume() }
                                    })
                                    .clickable { state.commit(EditorPanelLayouts.select(state.layout,panel)) }
                                    .padding(horizontal=6.dp), contentAlignment=androidx.compose.ui.Alignment.CenterStart) {
                                    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                                        Icon(icon(panel), language.text("Move ${title(panel).lowercase()} tab","移动${title(panel)}标签"),
                                            Modifier.size(if (thin) 13.dp else 15.dp), tint=MutedInk)
                                        Spacer(Modifier.width(4.dp))
                                        Text(title(panel),fontSize=if (thin) 10.sp else 11.sp,lineHeight=14.sp,color=Ink,maxLines=1,
                                            overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        // A palette shown by itself folds to its title bar.
                        if (minimizable && !thin) IconButton(onClick={ state.commit(EditorPanelLayouts.toggleMinimized(state.layout,tabs.id)) },
                            modifier=Modifier.size(EditorPanelLayouts.minimizeWidth.dp,30.dp)) {
                            Icon(if (minimized) InkloomIcons.ChevronDown else InkloomIcons.ChevronUp,
                                if (minimized) language.text("Restore ${title(active).lowercase()} panel","展开${title(active)}面板")
                                else language.text("Minimize ${title(active).lowercase()} panel","最小化${title(active)}面板"),Modifier.size(18.dp),tint=Ink)
                        }
                        if (!thin) IconButton(onClick={ closeCurrent(tabs) },modifier=Modifier.size(30.dp)) {
                            Icon(InkloomIcons.Close,language.text("Close ${title(active).lowercase()} panel","关闭${title(active)}面板"),Modifier.size(16.dp),tint=Ink)
                        }
                    }
                    if (minimized) Unit
                    else if(compact) {
                        Column(Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                            horizontalAlignment=androidx.compose.ui.Alignment.CenterHorizontally) {
                            tabs.panels.forEach { panel ->
                                IconButton(onClick={state.commit(EditorPanelLayouts.select(state.layout,panel))},
                                    modifier=Modifier.size(46.dp).background(if(panel==active) SageContainer else Color.Transparent)
                                        .semantics { contentDescription=title(panel) }) {
                                    Icon(icon(panel),title(panel),Modifier.size(21.dp),tint=Ink)
                                }
                            }
                        }
                    } else Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().ignoringFingers(LocalCanvasPreferences.current.paletteIgnoresFingers)) {
                        // While its pop-up shows at the pen the palette is there, not here: one body, never two.
                        if (state.penPopup?.first != active) bodies.getValue(active).invoke()
                    }
                    }
                }
            }
        }
        val popup = state.popup?.takeIf { it in layout.open && EditorPanelLayouts.inCollapsedDock(layout, it) && state.penPopup?.first != it }
        slots.forEach { slot -> val column = slot.column ?: return@forEach
            key("dock-${column.id}") {
                if (column.display == DockDisplay.NORMAL) column.header?.let { header ->
                    // Above the docked palettes' resize handles (≤ 1.7) so its buttons always get the tap.
                    PaletteDockHeader(column.side, language, geometry(header).zIndex(1.9f)) { state.setDockDisplay(column.id, it) }
                } else PaletteDockStrip(column.side, column.display, EditorPanelLayouts.members(slot.node), popup, language,
                    geometry(slot.rect).zIndex(if (popup != null) 297f else 1.7f), ::title, ::icon,
                    { state.setDockDisplay(column.id, it) }, state::openFromDock, layout.tabPalettes, state::setTabPalette)
            }
        }
        popup?.let { panel ->
            slots.firstOrNull { it.collapsed && panel in EditorPanelLayouts.members(it.node) }?.let { strip ->
                val column = strip.column!!
                // The pop-up has the size the palette has in the expanded dock.
                val expanded = EditorPanelLayouts.slots(EditorPanelLayouts.setDockDisplay(layout, column.id, DockDisplay.NORMAL), w, h)
                    .firstOrNull { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }?.rect
                val index = if (column.display == DockDisplay.ICONS) EditorPanelLayouts.members(strip.node).indexOf(panel) else -1
                val rect = PalettePopups.place(strip.rect, column.side, index, maxOf(expanded?.width ?: 300f, 260f),
                    maxOf(expanded?.height ?: 420f, 360f).coerceAtMost(h - 16f), w, h)
                key("popup") {
                    PalettePopup(panel, title(panel), icon(panel), language, geometry(rect), { state.popup = null }) { bodies.getValue(panel).invoke() }
                }
            }
        }
        state.penPopup?.takeIf { drag?.panel != it.first }?.let { (panel, pen) ->
            // The size the palette has where it lives, else a usual palette's.
            val home = slots.firstOrNull { !it.collapsed && (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }?.rect
            val rect = PenPopupPlacement.rect(pen?.let { (it.x - state.windowOrigin.x) / density }, pen?.let { (it.y - state.windowOrigin.y) / density },
                home?.width ?: 300f, home?.height ?: 420f, w, h)
            key("pen-popup") {
                PalettePopup(panel, title(panel), icon(panel), language, geometry(rect), { state.penPopup = null }) { bodies.getValue(panel).invoke() }
            }
        }
        WorkspaceImportHost(state)
        drag?.let { d ->
            val source=EditorPanelLayouts.node(d.original,d.sourceId) as? PanelNode.Tabs
            val visibleSource = currentSlots.firstOrNull { it.node.id == d.sourceId }?.node as? PanelNode.Tabs
            // A hidden sibling cannot replace the dragged tab in the render tree.
            // Move the one visible instance instead of mounting a second saveable body.
            if(d.panel != null && source != null && source.panels.size > 1 && visibleSource != null && visibleSource.panels.size > 1) {
                Column(geometry(d.start.moved(d.dx,d.dy)).zIndex(100f).shadow(14.dp, WindowShape).clip(WindowShape).background(Paper).border(1.dp,OutlineSoft,WindowShape)) {
                    Box(Modifier.fillMaxWidth().height(32.dp).padding(horizontal=8.dp), contentAlignment=androidx.compose.ui.Alignment.CenterStart) {
                        Text(title(d.panel), fontSize=11.sp,lineHeight=14.sp,color=Ink,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) { bodies.getValue(d.panel).invoke() }
                }
            }
        }
        fun resizeInput(id: String, grip: PanelGrip?, floating: Boolean) = Modifier.pointerInput(id, grip, floating) {
            awaitEachGesture {
                val down = awaitFirstDown(pass = PointerEventPass.Initial)
                if (!state.layout.locked) {
                    down.consume()
                    dragFocus.requestFocus()
                    resize = PanelResize(state.layout, id, grip, floating, gestureDown[0])
                    // The stable parent owns every subsequent move and the release/cancel.
                    // Handles themselves can move, change size or become a new split mid-gesture.
                }
            }
        }
        fun cursor(grip: PanelGrip?) = PointerIcon(AndroidPointerIcon.getSystemIcon(
            context, when {
                grip == null -> AndroidPointerIcon.TYPE_ALL_SCROLL
                grip.corner && grip.x == grip.y -> AndroidPointerIcon.TYPE_TOP_LEFT_DIAGONAL_DOUBLE_ARROW
                grip.corner -> AndroidPointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW
                grip.x != 0 -> AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
                else -> AndroidPointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
            }))
        if (drag == null && !layout.locked) {
            val roots = layout.floating.filter { it.node.id !in layout.minimized }.mapNotNull { root ->
                EditorPanelLayouts.visible(root.node, layout.open)?.let {
                    PanelSlot(it, root.rect.bounded(w,h), root.node.id, true)
                }
            } + slots.filter { !it.floating && it.node is PanelNode.Tabs && !it.collapsed && !inExpandedDock(it.node.id) }
            roots.forEach { slot -> key("resize-${slot.rootId}-${slot.node.id}") {
                val rect = slot.rect
                val resizePanel = (slot.node as? PanelNode.Tabs)?.active ?: EditorPanelLayouts.members(slot.node).first()
                PanelGrip.entries.forEach { grip -> key(grip) {
                    val r = PanelResizing.handle(rect, grip, w, h)
                    val edgeLabel = language.text(grip.name.lowercase().replace('_', '-') + if (grip.corner) " corner" else " edge",
                        when (grip) {
                            PanelGrip.LEFT -> "左边缘"; PanelGrip.RIGHT -> "右边缘"; PanelGrip.TOP -> "上边缘"; PanelGrip.BOTTOM -> "下边缘"
                            PanelGrip.TOP_LEFT -> "左上角"; PanelGrip.TOP_RIGHT -> "右上角"; PanelGrip.BOTTOM_LEFT -> "左下角"; PanelGrip.BOTTOM_RIGHT -> "右下角"
                        })
                    Box(geometry(r).zIndex((if (slot.floating) 5.5f + layout.floating.indexOfFirst { it.node.id == slot.rootId } else 1.5f) + if (grip.corner) .2f else 0f)
                        .semantics { contentDescription = language.text("Resize ${title(resizePanel).lowercase()} panel · $edgeLabel", "调整${title(resizePanel)}面板大小 · $edgeLabel") }
                        .pointerHoverIcon(cursor(grip)).then(resizeInput(if (slot.floating) slot.rootId else slot.node.id, grip, slot.floating))
                        .drawBehind {
                            if (grip.corner && slot.floating) {
                                val center = Offset(size.width / 2, size.height / 2)
                                drawLine(OutlineSoft, center + Offset(-3.dp.toPx(), 3.dp.toPx()), center + Offset(3.dp.toPx(), -3.dp.toPx()), 1.dp.toPx())
                            }
                        })
                } }
            } }
            // An icon or hidden dock keeps its strip's fixed width.
            slots.filter { slot -> slot.node is PanelNode.Split && !slot.collapsed && (slot.node as PanelNode.Split).let { split ->
                slots.none { it.collapsed && (it.node.id == split.first.id || it.node.id == split.second.id) } &&
                    listOf(split.id, split.first.id, split.second.id).none(::inExpandedDock) } }.forEach { slot -> key("divider-${slot.node.id}") {
                val split = slot.node as PanelNode.Split
                val r = slot.rect
                val firstRect = slots.first { it.node.id == split.first.id }.rect
                // A strip centred on the space between the two palettes. The compact style spans the
                // whole edge with a narrower strip, so the palettes' edge rows keep their taps.
                val middle = EditorPanelLayouts.splitGap(layout) / 2f
                val inset = if (layout.compact) 0f else 24f
                val reach = if (layout.compact) 12f else 18f
                val divider = if (split.horizontal) PanelRect(firstRect.right + middle - reach / 2f, r.y + inset, reach, (r.height - inset * 2f).coerceAtLeast(1f))
                    else PanelRect(r.x + inset, firstRect.bottom + middle - reach / 2f, (r.width - inset * 2f).coerceAtLeast(1f), reach)
                Box(geometry(divider).zIndex(if (slot.floating) 5.6f + layout.floating.indexOfFirst { it.node.id == slot.rootId } else 1.6f)
                    .semantics { contentDescription=language.text("Resize panel divider", "调整面板分隔线") }
                    .pointerHoverIcon(cursor(if (split.horizontal) PanelGrip.RIGHT else PanelGrip.BOTTOM))
                    .then(resizeInput(split.id, null, slot.floating))
                    .drawBehind {
                        if (split.horizontal) drawLine(OutlineSoft, Offset(size.width/2, 0f), Offset(size.width/2, size.height), 1.dp.toPx())
                        else drawLine(OutlineSoft, Offset(0f, size.height/2), Offset(size.width, size.height/2), 1.dp.toPx())
                    })
            } }
        }
        drag?.target?.let { target ->
            slots.firstOrNull { it.node.id==target.nodeId }?.let { slot ->
                // Where the panel lands: a tint over the area it will take, a solid band at the docking edge.
                val r=slot.rect
                val canvasSide = slot.node is PanelNode.Canvas
                val reach = if (canvasSide) minOf(drag?.start?.width ?: 280f, r.width * .4f) else r.width / 2f
                val tall = if (canvasSide) minOf(drag?.start?.height ?: 300f, r.height * .4f) else r.height / 2f
                val area=when(target.edge) {
                    PanelEdge.LEFT->PanelRect(r.x,r.y,reach,r.height)
                    PanelEdge.RIGHT->PanelRect(r.right-reach,r.y,reach,r.height)
                    PanelEdge.TOP->PanelRect(r.x,r.y,r.width,tall)
                    PanelEdge.BOTTOM->PanelRect(r.x,r.bottom-tall,r.width,tall)
                    PanelEdge.TAB->r
                }
                val line=when(target.edge) {
                    PanelEdge.LEFT->PanelRect(r.x,r.y,4f,r.height)
                    PanelEdge.RIGHT->PanelRect(r.right-4,r.y,4f,r.height)
                    PanelEdge.TOP->PanelRect(r.x,r.y,r.width,4f)
                    PanelEdge.BOTTOM->PanelRect(r.x,r.bottom-4,r.width,4f)
                    PanelEdge.TAB->PanelRect(EditorPanelLayouts.tabInsertionX(slot.node as PanelNode.Tabs,
                        target.tabIndex,r.x,r.width,EditorPanelLayouts.minimizable(slot)).coerceIn(r.x, (r.right-3).coerceAtLeast(r.x)),r.y,3f,EditorPanelLayouts.titleHeight)
                }
                val accent = Accent
                Box(geometry(area).zIndex(199f).clip(DropShape).background(accent.copy(alpha=.18f)).border(1.5.dp, accent.copy(alpha=.7f), DropShape))
                Box(geometry(line).zIndex(200f).clip(DropShape).background(accent).semantics { contentDescription=language.text("Release to place panel","松开以放置面板") })
            }
        }
    }
    }
}

private val WindowShape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
private val DropShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)

/** Panel bodies omit their former window chrome when rendered in the shared workspace host. */
internal val LocalEditorPanelHosted=staticCompositionLocalOf { false }


/** Where a pop-up palette opens: beside the pen, on the side with room, inside the workspace. All in dp. */
internal object PenPopupPlacement {
    private const val GAP = 12f
    private const val MARGIN = 8f

    /** A pen never seen (null) opens the palette in the middle. */
    fun rect(penX: Float?, penY: Float?, width: Float, height: Float, windowWidth: Float, windowHeight: Float): PanelRect {
        val w = width.coerceIn(minOf(260f, windowWidth - 2 * MARGIN), (windowWidth - 2 * MARGIN).coerceAtLeast(1f))
        val h = height.coerceIn(minOf(320f, windowHeight - 2 * MARGIN), (windowHeight - 2 * MARGIN).coerceAtLeast(1f))
        if (penX == null || penY == null) return PanelRect((windowWidth - w) / 2f, (windowHeight - h) / 2f, w, h)
        // Right of and below the pen when it fits, so the hand does not cover it; else the other side.
        val x = if (penX + GAP + w <= windowWidth - MARGIN) penX + GAP else penX - GAP - w
        val y = if (penY + GAP + h <= windowHeight - MARGIN) penY + GAP else penY - GAP - h
        return PanelRect(x.coerceIn(MARGIN, (windowWidth - w - MARGIN).coerceAtLeast(MARGIN)), y.coerceIn(MARGIN, (windowHeight - h - MARGIN).coerceAtLeast(MARGIN)), w, h)
    }
}

/**
 * Workspace import settings. After a switch to a workspace that carries shortcuts or a
 * command bar it asks which to apply, unless asking is turned off; then the chosen ones apply.
 */
@Composable
private fun WorkspaceImportHost(state: EditorPanelState) {
    val bridge = LocalEditorBridge.current
    val saved = state.pendingImport
    val choices = state.importSettings
    fun apply(with: WorkspaceImportSettings) {
        saved?.let { workspace -> bridge?.changeSettings { WorkspaceCarry.apply(it, workspace, with.shortcuts, with.commandBar) } }
        state.pendingImport = null
        state.importSettingsOpen = false
    }
    if (saved != null && !choices.ask) { LaunchedEffect(saved) { apply(choices) }; return }
    if (saved == null && !state.importSettingsOpen) return
    var draft by remember(saved, state.importSettingsOpen) { mutableStateOf(choices) }
    StudioDialog(
        onDismissRequest = { state.pendingImport = null; state.importSettingsOpen = false },
        title = { Text(tr("Import settings", "导入设置")) },
        text = {
            Column {
                if (saved == null || saved.shortcuts != null) WorkspaceImportCheck(tr("Shortcut settings", "快捷键设置"), draft.shortcuts) { draft = draft.copy(shortcuts = !draft.shortcuts) }
                if (saved == null || saved.commandBar != null) WorkspaceImportCheck(tr("Command bar layout", "命令栏布局"), draft.commandBar) { draft = draft.copy(commandBar = !draft.commandBar) }
                WorkspaceImportCheck(tr("Always check when loading workspace", "载入工作区时始终确认"), draft.ask) { draft = draft.copy(ask = !draft.ask) }
            }
        },
        confirmButton = { TextButton(onClick = { state.updateImportSettings(draft); apply(draft) }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = { state.pendingImport = null; state.importSettingsOpen = false }) { Text(tr("Cancel", "取消")) } },
    )
}

@Composable
private fun WorkspaceImportCheck(label: String, on: Boolean, toggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = toggle).padding(horizontal = 4.dp, vertical = 8.dp),
    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
    Icon(if (on) InkloomIcons.CheckBox else InkloomIcons.Square, null, Modifier.size(18.dp), tint = Ink)
    Text(label, Modifier.padding(start = 10.dp), color = Ink, fontSize = 14.sp)
}

/** Pause between revealing one open panel and the next when the editor opens. */
private const val PANEL_REVEAL_PAUSE_MS = 40L

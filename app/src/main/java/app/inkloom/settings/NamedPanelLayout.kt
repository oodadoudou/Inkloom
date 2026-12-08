package app.inkloom.settings

import kotlinx.serialization.Serializable

@Serializable
data class ToolRailLayout(
    val visible: Boolean,
    val vertical: Boolean,
    val dock: String,
    val xDp: Float,
    val yDp: Float,
    val paletteLayout: String = ToolPaletteLayout.encode(ToolPaletteLayout.defaultEntries),
    /** The context bar instead of the column beside the rail; layouts saved before it existed get it. */
    val contextBar: Boolean = true,
    val contextBarXDp: Float = 0f,
    val contextBarYDp: Float = 0f,
    val toolOptions: Boolean = true,
    val panelRail: Boolean = true,
    val panelRailLeft: Boolean = false,
) {
    fun applyTo(settings: AppSettings): AppSettings = settings.copy(
        showToolbar = visible,
        verticalToolbar = vertical,
        toolbarDock = ToolbarDock.entries.firstOrNull { it.name == dock } ?: ToolbarDock.FREE,
        toolbarOffsetXDp = xDp.takeIf { it.isFinite() } ?: FloatingToolbarPlacement.MARGIN_DP,
        toolbarOffsetYDp = yDp.takeIf { it.isFinite() } ?: FloatingToolbarPlacement.MARGIN_DP,
        toolPaletteLayout = ToolPaletteLayout.encode(ToolPaletteLayout.decode(paletteLayout)),
        contextBar = contextBar,
        contextBarXDp = contextBarXDp.takeIf { it.isFinite() } ?: 0f,
        contextBarYDp = contextBarYDp.takeIf { it.isFinite() } ?: 0f,
        showToolOptions = toolOptions,
        showPanelRail = panelRail,
        panelRailLeft = panelRailLeft,
    )

    companion object {
        fun capture(settings: AppSettings) = ToolRailLayout(settings.showToolbar, settings.verticalToolbar,
            settings.toolbarDock.name, settings.toolbarOffsetXDp, settings.toolbarOffsetYDp,
            ToolPaletteLayout.encode(ToolPaletteLayout.decode(settings.toolPaletteLayout)),
            settings.contextBar, settings.contextBarXDp, settings.contextBarYDp,
            settings.showToolOptions, settings.showPanelRail, settings.panelRailLeft)
    }
}

/**
 * A saved workspace. It holds the palette layout and can carry the shortcut settings
 * and the command bar (Quick Access, and the Command Bar palette's [commandBarItems]) as they were
 * when it was saved; layouts saved before that carry neither. [shortcutDefaults] is the default-keys version [shortcuts] were at.
 */
@Serializable
data class NamedPanelLayout(val name: String, val layout: EditorPanelLayout,
                            val toolRail: ToolRailLayout? = null,
                            val shortcuts: String? = null,
                            val shortcutDefaults: Int = 0,
                            val commandBar: String? = null,
                            val commandBarItems: List<String>? = null) {
    val carriesSettings: Boolean get() = shortcuts != null || commandBar != null || commandBarItems != null
}

/** "Workspace import settings": which carried settings a switch applies, and whether to ask each time. */
data class WorkspaceImportSettings(val shortcuts: Boolean = true, val commandBar: Boolean = true, val ask: Boolean = true)

/** What a workspace carries beside its layout, and going back to the workspace in use. */
object WorkspaceCarry {
    private const val BUILT_IN_PREFIX = "builtin:"
    const val MAX_CARRIED_LENGTH = 256 * 1024
    const val MAX_COMMAND_BAR_ITEMS = 1000

    /** [saved] with the shortcut settings and the command bar of [settings]. */
    fun capture(saved: NamedPanelLayout, settings: AppSettings): NamedPanelLayout = saved.copy(
        shortcuts = ShortcutBindingCodec.encode(settings.shortcutBindings),
        shortcutDefaults = LegacyShortcutImport.DEFAULTS_VERSION,
        commandBar = QuickAccessCodec.encode(settings.quickAccess),
        commandBarItems = CanvasPreferences.decode(settings.canvasPreferences).commandBar)

    /**
     * [settings] after switching to [saved]: its tool rail always, its shortcuts and command bar
     * where asked for and carried. Shortcuts saved under older defaults gain the keys added since.
     */
    fun apply(settings: AppSettings, saved: NamedPanelLayout, shortcuts: Boolean, commandBar: Boolean): AppSettings {
        val railed = saved.toolRail?.applyTo(settings) ?: settings
        val keyed = saved.shortcuts?.takeIf { shortcuts }?.let { text ->
            val bindings = ShortcutBindingCodec.decode(text)
            railed.copy(shortcutBindings = if (saved.shortcutDefaults < LegacyShortcutImport.DEFAULTS_VERSION) LegacyShortcutImport.migrated(bindings, saved.shortcutDefaults) else bindings)
        } ?: railed
        if (!commandBar) return keyed
        val quick = saved.commandBar?.let { keyed.copy(quickAccess = QuickAccessCodec.decode(it)) } ?: keyed
        return saved.commandBarItems?.let { quick.copy(canvasPreferences = CanvasPreferences.decode(quick.canvasPreferences).copy(commandBar = it.map(app.inkloom.document.LegacyKeys::command)).encode()) } ?: quick
    }

    /** The name kept for a built-in workspace in use. */
    fun builtInKey(workspace: BuiltInWorkspace): String = BUILT_IN_PREFIX + workspace.name

    /** Whether [current] names [workspace], also under a name it had in an earlier version. */
    fun isBuiltIn(current: String?, workspace: BuiltInWorkspace): Boolean =
        current?.takeIf { it.startsWith(BUILT_IN_PREFIX) }?.let { app.inkloom.document.LegacyKeys.workspace(it.removePrefix(BUILT_IN_PREFIX)) } == workspace.name

    /** The workspace [current] names as it was saved (a built-in one as shipped), for Reload; null when it is gone or none is in use. */
    fun reloadTarget(current: String?, named: NamedPanelLayouts): NamedPanelLayout? = when {
        current == null -> null
        current.startsWith(BUILT_IN_PREFIX) -> BuiltInWorkspace.entries.firstOrNull { it.name == app.inkloom.document.LegacyKeys.workspace(current.removePrefix(BUILT_IN_PREFIX)) }?.let(BuiltInWorkspaces::snapshot)
        else -> named.entries.firstOrNull { it.name == current }
    }
}

@Serializable
data class NamedPanelLayouts(val entries: List<NamedPanelLayout> = emptyList()) {
    /** Saves under [name], replacing a layout of that name; [settings] gives the shortcuts and command bar it carries. */
    fun save(name: String, layout: EditorPanelLayout, toolRail: ToolRailLayout? = null, settings: AppSettings? = null): NamedPanelLayouts {
        val normalized = name.trim().take(40)
        if (normalized.isEmpty() || !EditorPanelLayouts.isValid(layout)) return this
        val withoutOld = entries.filterNot { it.name.equals(normalized, ignoreCase = true) }
        val saved = NamedPanelLayout(normalized, layout, toolRail).let { if (settings != null) WorkspaceCarry.capture(it, settings) else it }
        return copy(entries = (withoutOld + saved).takeLast(20))
    }

    fun rename(oldName: String, newName: String): NamedPanelLayouts {
        val old = entries.firstOrNull { it.name == oldName } ?: return this
        val normalized = newName.trim().take(40)
        if (normalized.isEmpty() || entries.any { it.name.equals(normalized, ignoreCase = true) && it.name != oldName }) return this
        return copy(entries = entries.map { if (it.name == oldName) old.copy(name = normalized) else it })
    }

    fun delete(name: String): NamedPanelLayouts = copy(entries = entries.filterNot { it.name == name })
}

/** The same layout tree is used for current state, named layouts and library backup. */
@Serializable
data class PanelWorkspaceBackup(
    val layout: EditorPanelLayout,
    val namedLayouts: NamedPanelLayouts,
    val toolRail: ToolRailLayout? = null,
    val orientationLayouts: Map<String, NamedPanelLayout> = emptyMap(),
    val activeOrientation: String? = null,
    /** How far this workspace has moved to [DefaultWorkspace]; backups made before the move have 0. */
    val defaultWorkspaceVersion: Int = 0,
) {
    /** Every saved layout with the panels added since it was saved. */
    fun withAllPanels(): PanelWorkspaceBackup = copy(layout = EditorPanelLayouts.withAllPanels(layout),
        namedLayouts = NamedPanelLayouts(namedLayouts.entries.map { it.copy(layout = EditorPanelLayouts.withAllPanels(it.layout)) }),
        orientationLayouts = orientationLayouts.mapValues { (_, saved) -> saved.copy(layout = EditorPanelLayouts.withAllPanels(saved.layout)) })

    /** The current and per-orientation layouts with untouched old defaults upgraded; named layouts are the user's and stay. */
    fun withUpgradedDefaults(): PanelWorkspaceBackup = copy(layout = BrushPanelPairing.upgraded(layout),
        orientationLayouts = orientationLayouts.mapValues { (_, saved) -> saved.copy(layout = BrushPanelPairing.upgraded(saved.layout)) })

    fun validate() {
        require(orientationLayouts.size <= 2 && orientationLayouts.keys.all { it == "LANDSCAPE" || it == "PORTRAIT" }) { "Invalid orientation layouts" }
        require(activeOrientation == null || activeOrientation == "LANDSCAPE" || activeOrientation == "PORTRAIT")
        (orientationLayouts.values + listOfNotNull(toolRail?.let { NamedPanelLayout("Current", layout, it) })).forEach { saved ->
            require(EditorPanelLayouts.isValid(saved.layout))
            saved.toolRail?.let { rail -> require(rail.xDp.isFinite() && rail.yDp.isFinite() && ToolbarDock.entries.any { it.name == rail.dock }) }
        }
        require(EditorPanelLayouts.isValid(layout)) { "Invalid current panel layout" }
        require(namedLayouts.entries.size <= 20) { "Too many named panel layouts" }
        require(namedLayouts.entries.map { it.name.lowercase(java.util.Locale.ROOT) }.distinct().size == namedLayouts.entries.size) {
            "Duplicate named panel layouts"
        }
        namedLayouts.entries.forEach {
            require(it.name.isNotBlank() && it.name.length <= 40 && EditorPanelLayouts.isValid(it.layout)) { "Invalid named panel layout" }
            require((it.shortcuts?.length ?: 0) <= WorkspaceCarry.MAX_CARRIED_LENGTH && (it.commandBar?.length ?: 0) <= WorkspaceCarry.MAX_CARRIED_LENGTH &&
                (it.commandBarItems?.size ?: 0) <= WorkspaceCarry.MAX_COMMAND_BAR_ITEMS) { "Workspace settings are too large" }
            it.toolRail?.let { rail ->
                require(rail.xDp.isFinite() && rail.yDp.isFinite() && ToolbarDock.entries.any { dock -> dock.name == rail.dock }) { "Invalid toolbar layout" }
                require(ToolPaletteLayout.decode(rail.paletteLayout).filterIsInstance<ToolPaletteEntry.Tool>().size == app.inkloom.model.EditorTool.entries.size) { "Invalid tool palette layout" }
            }
        }
    }
}

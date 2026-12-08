package app.inkloom.settings

import android.content.Context
import android.content.res.Configuration
import kotlinx.serialization.json.Json

/** One durable owner for panel trees, named layouts, orientation profiles and tool-rail layout. */
class EditorWorkspaceStore(private val context: Context) {
    private val preferences = context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val orientation get() = if (context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) "PORTRAIT" else "LANDSCAPE"

    fun load(): PanelWorkspaceBackup = synchronized(lock) { readSelected() }

    /** Whether this install has a layout of its own, saved now or by an older version. Ask before [load], which saves one. */
    fun hasSaved(): Boolean = preferences.contains("workspace") || preferences.contains("layout")

    /**
     * Brings the workspace up to [DefaultWorkspace.VERSION] once ([DefaultWorkspace.upgrade]);
     * the moved workspace, or null when there was nothing to move. [inDefault]: the default
     * workspace is the one in use.
     */
    fun adoptDefault(previousName: String, settings: AppSettings, hadOwnLayout: Boolean, inDefault: Boolean): PanelWorkspaceBackup? =
        synchronized(lock) {
            val stored = readSelected()
            // Versions before the number was kept marked the first move with a flag.
            val current = if (stored.defaultWorkspaceVersion == 0 && preferences.getBoolean(LEGACY_DEFAULT_ADOPTED, false))
                stored.copy(defaultWorkspaceVersion = 1) else stored
            val upgraded = DefaultWorkspace.upgrade(current, inDefault, hadOwnLayout, previousName, settings)
            val next = change { upgraded ?: current }
            preferences.edit().remove(LEGACY_DEFAULT_ADOPTED).apply()
            next.takeIf { upgraded != null && upgraded.layout != current.layout }
        }

    fun updateLayout(layout: EditorPanelLayout): PanelWorkspaceBackup = change { it.copy(layout = layout) }
    fun updateNamedLayouts(named: NamedPanelLayouts): PanelWorkspaceBackup = change { it.copy(namedLayouts = named) }
    fun updateToolRail(rail: ToolRailLayout): PanelWorkspaceBackup = change { it.copy(toolRail = rail) }
    /**
     * Puts [workspace] in place. A settings backup brings its own [PanelWorkspaceBackup.defaultWorkspaceVersion]
     * ([keepVersion]), so one made before the move moves too; a layout file keeps this install's.
     */
    fun restore(workspace: PanelWorkspaceBackup, keepVersion: Boolean = false): PanelWorkspaceBackup = change { old ->
        workspace.copy(toolRail = workspace.toolRail ?: old.toolRail, activeOrientation = orientation,
            defaultWorkspaceVersion = if (keepVersion) workspace.defaultWorkspaceVersion else old.defaultWorkspaceVersion)
    }

    private fun change(update: (PanelWorkspaceBackup) -> PanelWorkspaceBackup): PanelWorkspaceBackup = synchronized(lock) {
        val before = readSelected()
        val next = update(before).let { value -> value.copy(activeOrientation = orientation,
            orientationLayouts = value.orientationLayouts + (orientation to NamedPanelLayout(orientation, value.layout, value.toolRail))) }
        next.validate()
        if (next != before) write(next)
        next
    }

    private fun readSelected(): PanelWorkspaceBackup {
        val stored = preferences.getString("workspace", null)
        val value = if (stored != null) runCatching { decode(stored) }.getOrElse {
            val previous=preferences.getString("workspace.previous",null)?.let { runCatching { decode(it) }.getOrNull() }
                ?: PanelWorkspaceBackup(EditorPanelLayout(),NamedPanelLayouts(),ToolRailLayout.capture(AppSettings()))
            // Keep damaged bytes in private storage for recovery; prefer the last valid transaction.
            check(preferences.edit().putString("workspace.recovery",stored).putBoolean("recoveryNotice",true).commit())
            write(previous,durable=true)
            previous
        } else migrate()
        finishLegacyCleanup()
        val selected = if (value.activeOrientation != null && value.activeOrientation != orientation) {
            value.orientationLayouts[orientation]?.let { value.copy(layout = it.layout, toolRail = it.toolRail ?: value.toolRail) } ?: value
        } else value
        val normalized = selected.copy(activeOrientation = orientation,
            orientationLayouts = selected.orientationLayouts + (orientation to NamedPanelLayout(orientation, selected.layout, selected.toolRail)))
        if (normalized != value) write(normalized)
        return normalized
    }

    private fun migrate(): PanelWorkspaceBackup {
        val metrics=context.resources.displayMetrics
        val legacy = LegacyWorkspaceImport.fromPreferences(settings.all,
            metrics.widthPixels/metrics.density, (metrics.heightPixels/metrics.density-64f).coerceAtLeast(72f))
        fun <T> import(key: String, decode: (String) -> T): T? = preferences.getString(key, null)?.let { raw ->
            runCatching { decode(raw) }.getOrElse {
                check(preferences.edit().putString("workspace.legacyRecovery.$key", raw).putBoolean("recoveryNotice", true).commit())
                null
            }
        }
        val currentTree = import("layout") { raw ->
            require(raw.length < 64 * 1024) { "Panel layout data is too large" }
            BrushPanelPairing.upgraded(EditorPanelLayouts.withAllPanels(json.decodeFromString(EditorPanelLayout.serializer(), raw))).also { require(EditorPanelLayouts.isValid(it)) }
        }
        val named = import("named_layouts") { raw ->
            require(raw.length < WorkspaceLayoutCodec.MAX_FILE_BYTES) { "Named layout data is too large" }
            PanelWorkspaceBackup(EditorPanelLayout(), json.decodeFromString(NamedPanelLayouts.serializer(), raw)).withAllPanels().also {
                it.validate()
            }.namedLayouts
        } ?: NamedPanelLayouts()
        val oldProfile = legacy.orientationLayouts[orientation]
        // Only a brand-new install starts with Layers docked; anything saved before keeps its own layout.
        val fresh = currentTree == null && oldProfile == null && isFreshInstall()
        val firstLayout = if (fresh) BuiltInWorkspaces.freshInstall(metrics.widthPixels / metrics.density) else legacy.layout
        val migrated = legacy.copy(layout = currentTree ?: oldProfile?.layout ?: firstLayout, namedLayouts = named,
            toolRail = oldProfile?.toolRail ?: legacy.toolRail, activeOrientation = orientation).let { value ->
            value.copy(orientationLayouts = value.orientationLayouts + (orientation to NamedPanelLayout(orientation, value.layout, value.toolRail)))
        }
        migrated.validate()
        // Commit complete replacement first. If process termination interrupts cleanup, its presence wins.
        write(migrated, durable = true)
        finishLegacyCleanup()
        return migrated
    }
    /**
     * True on the first start after installing: no panel state, no language ever saved, and the app
     * never updated. A store cleared by hand (as tests do) still has the language it was cleared with.
     */
    private fun isFreshInstall(): Boolean {
        if (preferences.all.isNotEmpty() || settings.contains("language")) return false
        return runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.firstInstallTime == info.lastUpdateTime
        }.getOrDefault(false)
    }

    private fun finishLegacyCleanup() {
        if(preferences.getBoolean("legacyCleanupComplete",false)) return
        val cleanup=settings.edit()
        (LegacyWorkspaceImport.panelKeys+LegacyWorkspaceImport.railKeys).forEach(cleanup::remove)
        check(cleanup.commit()) { "Could not finish legacy settings migration" }
        check(preferences.edit().remove("layout").remove("named_layouts").putBoolean("legacyCleanupComplete",true).commit()) {
            "Could not finish workspace migration"
        }
    }
    fun takeRecoveryNotice(): Boolean = synchronized(lock) {
        val notice=preferences.getBoolean("recoveryNotice",false)
        if(notice) preferences.edit().remove("recoveryNotice").apply()
        notice
    }
    private fun decode(raw:String):PanelWorkspaceBackup {
        require(raw.length<=WorkspaceLayoutCodec.MAX_FILE_BYTES) { "Workspace data is too large" }
        return json.decodeFromString(PanelWorkspaceBackup.serializer(),raw).withAllPanels().withUpgradedDefaults().also(PanelWorkspaceBackup::validate)
    }
    private fun write(value: PanelWorkspaceBackup, durable: Boolean = false) {
        val encoded = json.encodeToString(PanelWorkspaceBackup.serializer(), value)
        require(encoded.length <= WorkspaceLayoutCodec.MAX_FILE_BYTES) { "Workspace data is too large" }
        val editor = preferences.edit().putString("workspace", encoded)
        preferences.getString("workspace",null)?.takeIf { runCatching { decode(it) }.isSuccess }?.let { editor.putString("workspace.previous",it) }
        if (durable) check(editor.commit()) { "Could not save workspace" } else editor.apply()
    }
    companion object {
        private val lock = Any()
        private const val LEGACY_DEFAULT_ADOPTED = "defaultWorkspaceAdopted"
    }
}

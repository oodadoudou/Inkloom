package app.inkloom.settings

/**
 * The workspace every editor opens in, whatever the document: notebook, canvas, pixel or comic
 * page. Installs move to it once; a layout the user had is kept as a named workspace, so the
 * Workspace menu brings it back.
 */
object DefaultWorkspace {
    val workspace = BuiltInWorkspace.TWO_COLUMN

    /**
     * Raised when [workspace] itself changes enough that installs should get it again. Version 1
     * moved installs to the two-column workspace; version 2 gives its middle column room for a
     * brush's everyday settings; version 3 packs its palettes edge to edge, each about as tall as
     * what it shows; version 4 closes the brush sizes and gives the brush tiles their height.
     */
    const val VERSION = 4

    /** The newest version that replaces the layout; later ones change only their own part of it. */
    private const val WHOLE_LAYOUT_VERSION = 3

    /**
     * [backup] brought up to [VERSION], once. A workspace from before any move (version 0) moves
     * to [workspace], keeping its own layout as [previousName] when [hadOwnLayout]. Later on, only
     * an install still in [workspace] ([inDefault]) gets the newer version of it, keeping the sizes
     * the user gave its palettes where only a part changed: a workspace the user switched to stays. Null when there is nothing to do.
     */
    fun upgrade(backup: PanelWorkspaceBackup, inDefault: Boolean, hadOwnLayout: Boolean, previousName: String,
                settings: AppSettings): PanelWorkspaceBackup? = when {
        backup.defaultWorkspaceVersion >= VERSION -> null
        backup.defaultWorkspaceVersion == 0 || inDefault && backup.defaultWorkspaceVersion < WHOLE_LAYOUT_VERSION ->
            adopt(backup, hadOwnLayout = hadOwnLayout && !inDefault, previousName, settings).copy(defaultWorkspaceVersion = VERSION)
        inDefault -> backup.copy(defaultWorkspaceVersion = VERSION, layout = BuiltInWorkspaces.withoutSizes(backup.layout),
            orientationLayouts = backup.orientationLayouts.mapValues { (_, saved) -> saved.copy(layout = BuiltInWorkspaces.withoutSizes(saved.layout)) })
        else -> backup.copy(defaultWorkspaceVersion = VERSION)
    }

    /**
     * [backup] in [workspace], in every orientation it has a layout for. With [hadOwnLayout] the
     * layout in use is first saved as [previousName], with its tool rail and the settings it carries.
     */
    fun adopt(backup: PanelWorkspaceBackup, hadOwnLayout: Boolean, previousName: String, settings: AppSettings): PanelWorkspaceBackup {
        val shipped = BuiltInWorkspaces.snapshot(workspace)
        val named = if (hadOwnLayout) backup.namedLayouts.save(previousName, backup.layout, backup.toolRail, settings) else backup.namedLayouts
        val rail = shipped.toolRail ?: backup.toolRail
        return backup.copy(layout = shipped.layout, toolRail = rail, namedLayouts = named,
            orientationLayouts = backup.orientationLayouts.mapValues { (_, saved) -> saved.copy(layout = shipped.layout, toolRail = rail) })
    }
}

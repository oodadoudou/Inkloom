package app.inkloom.settings

/**
 * The workspace every editor opens in, whatever the document: notebook, canvas, pixel or comic
 * page. Installs move to it once; a layout the user had is kept as a named workspace, so the
 * Workspace menu brings it back.
 */
object DefaultWorkspace {
    val workspace = BuiltInWorkspace.TWO_COLUMN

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

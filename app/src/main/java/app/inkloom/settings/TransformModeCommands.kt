package app.inkloom.settings

import app.inkloom.engine.v5.tools.SelectionTransformMode

/** Edit > Transform entries that start a transform in one mode (Free transform is CommandCatalog.FREE_TRANSFORM). */
object TransformModeCommands {
    private val entries: List<Triple<String, SelectionTransformMode, Pair<String, String>>> = listOf(
        Triple("selection.transform.scale", SelectionTransformMode.SCALE, "Scale up/Scale down" to "放大/缩小"),
        Triple("selection.transform.rotate", SelectionTransformMode.ROTATE, "Rotate" to "旋转"),
        Triple("selection.transform.distort", SelectionTransformMode.EDGE_DISTORT, "Distort" to "扭曲"),
        Triple("selection.transform.skew", SelectionTransformMode.SKEW, "Skew" to "斜切"),
        Triple("selection.transform.perspective", SelectionTransformMode.PERSPECTIVE, "Perspective" to "透视"),
        Triple("selection.transform.mesh", SelectionTransformMode.WARP, "Mesh transformation" to "网格变形"),
        Triple("selection.transform.lattice", SelectionTransformMode.LATTICE, "Lattice transformation" to "晶格变形"),
        Triple("selection.transform.puppet", SelectionTransformMode.PUPPET, "Puppet warp" to "操控变形"),
    )

    private val modes: Map<String, SelectionTransformMode> = entries.associate { it.first to it.second }

    val ids: Set<String> = modes.keys

    fun mode(id: String): SelectionTransformMode? = modes[id]

    val specs: List<CommandSpec> = entries.map { (id, _, names) -> CommandSpec(id, ShortcutCategory.EDITING, names.first, names.second) }
}

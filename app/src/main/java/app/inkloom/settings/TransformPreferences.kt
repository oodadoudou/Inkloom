package app.inkloom.settings

import app.inkloom.engine.v5.tools.MAX_MESH_NODES
import app.inkloom.engine.v5.tools.SelectionOverlap
import kotlinx.serialization.Serializable

/** What the transform panel keeps between transforms, beside its resampling. */
@Serializable
data class TransformPreferences(
    /** Divisions along a side of the mesh and the lattice. */
    val divisions: Int = 3,
    /** Where a mesh or lattice folds over itself. */
    val overlap: SelectionOverlap = SelectionOverlap.COVER,
    /** Vector lines and shapes keep their line width when they are scaled. */
    val keepLineWidth: Boolean = false,
) {
    fun sanitized() = copy(divisions = divisions.coerceIn(DIVISIONS))

    companion object {
        val DIVISIONS = 2 until MAX_MESH_NODES
    }
}

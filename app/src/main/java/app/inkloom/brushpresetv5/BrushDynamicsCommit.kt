package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * Saves a dynamics edit made live on the canvas. While a gesture runs the active brush carries the
 * edited preset under its own id; the finished gesture lands here once.
 *
 * A user brush is saved in place with a new revision. A factory brush gets the same treatment as
 * quick property edits until in-place factory edits exist: one user copy named [modifiedName].
 */
object BrushDynamicsCommit {
    /** The brush shown while a gesture runs: [source] carrying [edited], under the same id. */
    fun live(source: ImportedBrush, edited: BrushPresetV5): ImportedBrush =
        BrushPresetV5Import.writePreset(source, edited.copy(identity = BrushPresetV5Import.requirePreset(source).identity))

    /** The saved brush, or [source] itself when [edited] changes nothing. */
    fun commit(source: ImportedBrush, edited: BrushPresetV5, modifiedName: String): ImportedBrush {
        val original = BrushPresetV5Import.requirePreset(source)
        val next = edited.copy(identity = original.identity)
        if (next == original) return source
        val owned = OwnedBrushPreset(original, if (source.format == BrushFormat.SYSTEM) {
            PresetOwnership.Factory(source.id)
        } else PresetOwnership.User(source.id, source.derivedFromFactoryId))
        val revision = original.identity.version + 1
        val saved = EditorWorkingCopy.start(owned)
            .withValue(next.copy(identity = next.identity.copy(version = revision)))
            .commit(modifiedName)
        requireExecutable(saved.preset)
        return BrushPresetV5Import.writePreset(source, saved.preset, BrushFormat.INKLOOM).copy(
            derivedFromFactoryId = if (source.format == BrushFormat.SYSTEM) source.id else source.derivedFromFactoryId,
        )
    }

    private fun requireExecutable(preset: BrushPresetV5) {
        when (val result = BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(preset))) {
            BrushExecutionCapabilityResolution.Supported -> Unit
            is BrushExecutionCapabilityResolution.Unsupported -> error(result.reasons.joinToString { it.name })
        }
    }
}

/**
 * One live dynamics edit of the active brush: [source] is the brush as saved, [edited] the preset the
 * canvas draws with now. A finished gesture commits it once and the next change starts a new one.
 */
data class BrushDynamicsSession(val source: ImportedBrush, val edited: BrushPresetV5) {
    /** The brush the canvas uses while the gesture runs. */
    val live: ImportedBrush get() = BrushDynamicsCommit.live(source, edited)

    fun commit(modifiedName: String): ImportedBrush = BrushDynamicsCommit.commit(source, edited, modifiedName)

    companion object {
        /** Continues [session] for [active], or starts a new one when there is none or the brush changed. */
        fun next(session: BrushDynamicsSession?, active: ImportedBrush, edited: BrushPresetV5): BrushDynamicsSession =
            BrushDynamicsSession(session?.source?.takeIf { it.id == active.id } ?: active, edited)
    }
}

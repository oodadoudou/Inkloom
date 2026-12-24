package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.BrushToolRole
import app.inkloom.model.ImportedBrush

/** One transient quick edit. No library identity is allocated until a changed gesture commits. */
class QuickBrushEditSession private constructor(
    val source: ImportedBrush,
    private val workingCopy: EditorWorkingCopy,
    val options: List<BrushOptionDescriptor>,
) {
    val current: BrushPresetV5 get() = workingCopy.current
    val changed: Boolean get() = current != workingCopy.source.preset

    fun change(optionId: String, value: Float): QuickBrushEditSession {
        require(value.isFinite()) { "Brush parameter must be finite" }
        val option = requireNotNull(options.firstOrNull { it.id == optionId }) {
            "Quick parameter $optionId is not supported by this brush"
        }
        return QuickBrushEditSession(source, workingCopy.update {
            option.apply(it, value.coerceIn(option.valueRange.start, option.valueRange.endInclusive))
        }, options)
    }

    /**
     * The edited brush, saved in place: a user brush keeps its id; a factory brush becomes its one
     * in-place record (same name and slot, see [BrushInPlaceEdit]). An unchanged edit returns the
     * source, so callers can skip both saving and selection.
     */
    fun commit(): ImportedBrush {
        if (!changed) return source
        requireExecutable(current)
        return BrushInPlaceEdit.edited(source, factory = source.takeIf { it.format == BrushFormat.SYSTEM }, current)
    }

    companion object {
        /**
         * A session exposing exactly [optionIds] in that order, typically the brush's pinned settings.
         * Ids this brush's production program doesn't offer are left out, so they never show.
         */
        fun start(source: ImportedBrush, optionIds: List<String>): QuickBrushEditSession {
            require(source.toolBinding.role in setOf(BrushToolRole.PAINT, BrushToolRole.ERASE, BrushToolRole.SMUDGE, BrushToolRole.LIQUIFY)) {
                "Quick brush properties apply to painting, erasing, blending and liquifying. Use the tool controls for this tool."
            }
            val preset = BrushPresetV5Import.requirePreset(source)
            require(preset.identity.id == source.id) { "Brush identity does not match its saved program" }
            requireExecutable(preset)
            val owned = OwnedBrushPreset(preset, if (source.format == BrushFormat.SYSTEM) {
                PresetOwnership.Factory(source.id)
            } else PresetOwnership.User(source.id, source.derivedFromFactoryId))
            val available = BrushOptionDescriptors.offered(source, preset).flatMap { it.second }.associateBy { it.id }
            return QuickBrushEditSession(source, EditorWorkingCopy.start(owned), optionIds.distinct().mapNotNull(available::get))
        }

        private fun requireExecutable(preset: BrushPresetV5) {
            when (val result = BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(preset))) {
                BrushExecutionCapabilityResolution.Supported -> Unit
                is BrushExecutionCapabilityResolution.Unsupported -> error(result.reasons.joinToString { it.name })
            }
        }
    }
}

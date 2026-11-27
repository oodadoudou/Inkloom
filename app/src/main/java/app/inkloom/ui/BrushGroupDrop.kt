package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * Brushes put into a group, by a drop or the move and copy commands. As in Clip Studio Paint and
 * Procreate, the user's own brushes move; factory brushes cannot leave their category, so a copy
 * of each joins the group. [copy] copies every brush, naming the copies with [copySuffix].
 */
internal object BrushGroupDrop {
    /** The brushes of [ids] a drop onto [group] changes: those not already in it. */
    fun joining(ids: Set<String>, group: String, library: List<ImportedBrush>): Set<String> {
        val normalized = BrushGroupOperations.normalize(group)
        return library.filter { it.id in ids && !BrushGroupOperations.normalize(it.groupName).equals(normalized, true) }
            .mapTo(linkedSetOf(), ImportedBrush::id)
    }

    /** The user's brush records after putting [ids] (from [factory] or [brushes]) into [group]. */
    fun into(
        brushes: List<ImportedBrush>,
        factory: List<ImportedBrush>,
        ids: Set<String>,
        group: String,
        copy: Boolean,
        copySuffix: String,
        newId: () -> String,
    ): List<ImportedBrush> {
        val normalized = BrushGroupOperations.normalize(group)
        val source = (factory + brushes).filter { it.id in ids }
        val ownIds = source.filterNot { it.format == BrushFormat.SYSTEM }.mapTo(linkedSetOf(), ImportedBrush::id)
        val retained = if (copy) brushes else BrushGroupOperations.assignMany(brushes, ownIds, normalized)
        val firstSlot = (brushes.maxOfOrNull(ImportedBrush::sortOrder) ?: -1) + 1
        val copies = source.filter { copy || it.format == BrushFormat.SYSTEM }.mapIndexed { index, brush ->
            val id = newId()
            val name = if (copy) "${brush.name} $copySuffix" else brush.name
            brush.copy(
                id = id,
                name = name,
                format = BrushFormat.INKLOOM,
                groupName = normalized,
                lastUsedAt = 0L,
                sortOrder = firstSlot + index,
                v5PresetJson = reidentified(brush.v5PresetJson, id, name),
            )
        }
        return retained + copies
    }

    /** A copy's preset under its own id and name: the canvas refuses a brush whose preset names another. */
    private fun reidentified(json: String?, id: String, name: String): String? {
        val preset = BrushPresetV5Codec.decodeOrNull(json) ?: return json
        return BrushPresetV5Codec.encode(preset.copy(identity = preset.identity.copy(id = id, name = name)))
    }
}

package app.inkloom.brushpresetv5

import app.inkloom.importer.BrushLibraryInventory
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/** The library after an in-place edit, and the brush the user now sees in the edited one's place. */
data class InPlaceResult(val brushes: List<ImportedBrush>, val active: ImportedBrush)

/**
 * Edits apply to the brush the user sees, as in Clip Studio Paint: no renamed copy, no Save As.
 *
 * A factory brush can't change, so its first edit stores one user record in its place: same name,
 * group and slot, a fixed id derived from the factory's ([recordId]), and the factory hidden while
 * the record exists ([catalog]). Later edits update that record. Reset deletes it, and the factory
 * shows again. A user brush is updated where it is; its "initial" state is a stored snapshot.
 */
object BrushInPlaceEdit {
    private const val PREFIX = "user-edited-"

    /** The one id a factory brush's in-place record can have. */
    fun recordId(factoryId: String): String = PREFIX + factoryId

    /** The factory an in-place record stands for, or null for any other id. */
    fun factoryIdOf(brushId: String): String? = brushId.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.ifBlank { null }

    fun isInPlaceRecord(brush: ImportedBrush): Boolean {
        val factoryId = brush.derivedFromFactoryId ?: return false
        return brush.format != BrushFormat.SYSTEM && brush.id == recordId(factoryId)
    }

    /** The id the user thinks of: a factory's in-place record is that factory. Pins and locks key on it. */
    fun visibleId(brushId: String): String = factoryIdOf(brushId) ?: brushId

    /** Factory ids that a stored record currently stands in for. */
    fun replacedFactoryIds(stored: List<ImportedBrush>): Set<String> =
        stored.asSequence().filter(::isInPlaceRecord).mapNotNull { it.derivedFromFactoryId }.toSet()

    /** The factory catalog with each brush that has an in-place record marked hidden. */
    fun catalog(factory: List<ImportedBrush>, stored: List<ImportedBrush>): List<ImportedBrush> {
        val replaced = replacedFactoryIds(stored)
        if (replaced.isEmpty()) return factory
        return factory.map { if (it.id in replaced && !it.hidden) it.copy(hidden = true) else it }
    }

    /** [brushes] with each in-place record moved into its factory's slot, so it lists where the factory did. */
    fun inFactorySlots(brushes: List<ImportedBrush>): List<ImportedBrush> {
        val records = brushes.filter(::isInPlaceRecord).associateBy { requireNotNull(it.derivedFromFactoryId) }
        if (records.isEmpty()) return brushes
        val placed = records.filterKeys { factoryId -> brushes.any { it.id == factoryId && it.format == BrushFormat.SYSTEM } }.values.toSet()
        return brushes.flatMap { brush ->
            when {
                brush in placed -> emptyList()
                brush.format == BrushFormat.SYSTEM -> listOfNotNull(brush, records[brush.id]?.takeIf { it in placed })
                else -> listOf(brush)
            }
        }
    }

    /** What the library lists: usable factory and stored brushes, each in-place record in its factory's slot. */
    fun visible(factory: List<ImportedBrush>, stored: List<ImportedBrush>): List<ImportedBrush> =
        inFactorySlots(BrushLibraryInventory.selectable(catalog(factory, stored), stored)).filterNot(ImportedBrush::hidden)

    /**
     * Saves [preset] as [target]'s settings. A factory target gets (or updates) its in-place record;
     * a user target is replaced where it is. The revision goes up by one; render identity and seed stay.
     */
    fun apply(brushes: List<ImportedBrush>, target: ImportedBrush, preset: BrushPresetV5): InPlaceResult {
        val base = if (target.format == BrushFormat.SYSTEM) {
            brushes.firstOrNull { it.id == recordId(target.id) } ?: target
        } else target
        val edited = edited(base, factory = target.takeIf { it.format == BrushFormat.SYSTEM }, preset)
        val updated = if (brushes.any { it.id == edited.id }) brushes.map { if (it.id == edited.id) edited else it } else brushes + edited
        return InPlaceResult(updated, edited)
    }

    /** Saves [target]'s anti-aliasing ([app.inkloom.document.CspAntiAlias]) in place, as Tool property's four buttons do. */
    fun withAntiAlias(brushes: List<ImportedBrush>, target: ImportedBrush, mode: Int): InPlaceResult {
        val base = if (target.format == BrushFormat.SYSTEM) brushes.firstOrNull { it.id == recordId(target.id) } ?: target else target
        val applied = apply(brushes, target, BrushPresetV5Import.requirePreset(base))
        val edited = applied.active.copy(antiAliasMode = app.inkloom.document.CspAntiAlias.normalize(mode))
        return InPlaceResult(applied.brushes.map { if (it.id == edited.id) edited else it }, edited)
    }

    /** The record [preset] becomes for [base]; [factory] is set when [base] stands for (or is) a factory brush. */
    fun edited(base: ImportedBrush, factory: ImportedBrush?, preset: BrushPresetV5): ImportedBrush {
        val previous = BrushPresetV5Import.requirePreset(base)
        val id = factory?.let { recordId(it.id) } ?: base.id
        val name = preset.identity.name.ifBlank { base.name }
        val owned = preset.copy(
            identity = preset.identity.copy(id = id, name = name, version = previous.identity.version + 1,
                renderBrushId = previous.identity.renderBrushId),
            renderSeed = previous.renderSeed,
        )
        return BrushPresetV5Import.writePreset(base, owned, BrushFormat.INKLOOM).copy(
            id = id,
            name = name,
            groupName = base.groupName,
            sortOrder = base.sortOrder,
            hidden = false,
            derivedFromFactoryId = factory?.id ?: base.derivedFromFactoryId,
        )
    }

    /**
     * Returns [target] to its initial state. With an [initial] snapshot, that snapshot (keeping the
     * record's place and id); otherwise a factory's in-place record is deleted and the factory shows
     * again, and an older copy of a factory brush takes the factory's settings under its own name.
     * Any other brush is left as it is.
     */
    fun resetToInitial(
        brushes: List<ImportedBrush>,
        target: ImportedBrush,
        factory: List<ImportedBrush>,
        initial: ImportedBrush? = null,
    ): InPlaceResult {
        val record = (if (target.format == BrushFormat.SYSTEM) brushes.firstOrNull { it.id == recordId(target.id) } else target)
            ?: return InPlaceResult(brushes, target)
        if (initial != null && initial.id == record.id) {
            val restored = restored(record, initial)
            return InPlaceResult(brushes.map { if (it.id == record.id) restored else it }, restored)
        }
        val original = record.derivedFromFactoryId?.let { id -> factory.firstOrNull { it.id == id } }
            ?: return InPlaceResult(brushes, record)
        if (isInPlaceRecord(record)) return InPlaceResult(brushes.filterNot { it.id == record.id }, original.copy(hidden = false))
        // A copy made before edits saved in place: the factory's settings under the copy's own name.
        val owned = OwnedBrushPreset(BrushPresetV5Import.requirePreset(record), PresetOwnership.User(record.id, original.id))
        val reset = PresetOwnershipOperations.resetToFactory(owned, BrushPresetV5Import.requirePreset(original))
            ?: return InPlaceResult(brushes, record)
        val restored = edited(record, factory = null, reset.preset.copy(identity = reset.preset.identity.copy(name = record.name)))
        return InPlaceResult(brushes.map { if (it.id == record.id) restored else it }, restored)
    }

    /** The snapshot that [resetToInitial] will restore [target] to from now on. */
    fun saveAsInitial(target: ImportedBrush): ImportedBrush {
        require(target.format != BrushFormat.SYSTEM) { "A factory brush is its own initial state" }
        return target
    }

    /** Whether [resetToInitial] would change [target]. */
    fun canReset(brushes: List<ImportedBrush>, target: ImportedBrush, initial: ImportedBrush?): Boolean = when {
        target.format == BrushFormat.SYSTEM -> brushes.any { it.id == recordId(target.id) }
        initial != null && initial.id == target.id -> !sameSettings(initial, target)
        else -> target.derivedFromFactoryId != null
    }

    /** Whether two records draw alike: their programs match apart from the revision. */
    private fun sameSettings(a: ImportedBrush, b: ImportedBrush): Boolean {
        val first = BrushPresetV5Codec.decodeOrNull(a.v5PresetJson) ?: return false
        val second = BrushPresetV5Codec.decodeOrNull(b.v5PresetJson) ?: return false
        return first.copy(identity = first.identity.copy(version = 0)) == second.copy(identity = second.identity.copy(version = 0))
    }

    /** [initial]'s settings in [current]'s place, one revision on, so no compiled program is mistaken for it. */
    private fun restored(current: ImportedBrush, initial: ImportedBrush): ImportedBrush {
        val base = initial.copy(
            id = current.id,
            groupName = current.groupName,
            sortOrder = current.sortOrder,
            favorite = current.favorite,
            hidden = current.hidden,
            lastUsedAt = current.lastUsedAt,
            derivedFromFactoryId = current.derivedFromFactoryId,
        )
        val snapshot = BrushPresetV5Import.requirePreset(initial)
        val revision = BrushPresetV5Import.requirePreset(current).identity.version + 1
        val preset = snapshot.copy(identity = snapshot.identity.copy(id = current.id, version = revision))
        return BrushPresetV5Import.writePreset(base, preset, base.format).copy(
            id = current.id, groupName = current.groupName, sortOrder = current.sortOrder, hidden = current.hidden,
            derivedFromFactoryId = current.derivedFromFactoryId,
        )
    }
}

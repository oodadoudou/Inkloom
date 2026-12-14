package app.inkloom.brushpresetv5

import app.inkloom.importer.BrushLibraryInventory
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/** The library after an in-place edit, and the brush the user now sees in the edited one's place. */
data class InPlaceResult(val brushes: List<ImportedBrush>, val active: ImportedBrush)

/**
 * Edits apply to the brush the user sees: no renamed copy, no Save As.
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

    /** [stored] with each in-place record in its factory's current group, after a factory group is renamed or split. */
    fun followFactoryGroups(stored: List<ImportedBrush>, factory: List<ImportedBrush>): List<ImportedBrush> {
        val groups = factory.associate { it.id to it.groupName }
        return stored.map { brush ->
            val group = brush.takeIf(::isInPlaceRecord)?.derivedFromFactoryId?.let(groups::get)
            if (group != null && group != brush.groupName) brush.copy(groupName = group) else brush
        }
    }

    /**
     * [stored] with each brush made from a factory paint blend brush given that factory's paint tool
     * ([app.inkloom.document.PaintTool]) when it has none, as brushes saved before there was one.
     * One revision on, so no compiled program is mistaken for it.
     */
    fun followFactoryPaintTool(stored: List<ImportedBrush>, factory: List<ImportedBrush>): List<ImportedBrush> {
        val tools = factory.mapNotNull { brush ->
            BrushPresetV5Codec.decodeOrNull(brush.v5PresetJson)?.wetMix?.paintTool?.let { brush.id to it }
        }.toMap()
        if (tools.isEmpty()) return stored
        return stored.map { brush ->
            val tool = brush.derivedFromFactoryId?.let(tools::get) ?: return@map brush
            val preset = BrushPresetV5Codec.decodeOrNull(brush.v5PresetJson) ?: return@map brush
            val mix = preset.wetMix?.takeIf { it.paintTool == null } ?: return@map brush
            brush.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(wetMix = mix.copy(paintTool = tool),
                identity = preset.identity.copy(version = preset.identity.version + 1))))
        }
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

    /** Saves [target]'s anti-aliasing ([app.inkloom.document.BrushAntiAlias]) in place, as Tool property's four buttons do. */
    fun withAntiAlias(brushes: List<ImportedBrush>, target: ImportedBrush, mode: Int): InPlaceResult {
        val base = if (target.format == BrushFormat.SYSTEM) brushes.firstOrNull { it.id == recordId(target.id) } ?: target else target
        val applied = apply(brushes, target, BrushPresetV5Import.requirePreset(base))
        val edited = applied.active.copy(antiAliasMode = app.inkloom.document.BrushAntiAlias.normalize(mode))
        return InPlaceResult(applied.brushes.map { if (it.id == edited.id) edited else it }, edited)
    }

    /** Turns [target]'s dual brush on or off in place, keeping its settings; null when it has no dual brush. */
    fun withDualBrush(brushes: List<ImportedBrush>, target: ImportedBrush, on: Boolean): InPlaceResult? {
        val base = if (target.format == BrushFormat.SYSTEM) brushes.firstOrNull { it.id == recordId(target.id) } ?: target else target
        val preset = BrushPresetV5Import.requirePreset(base)
        val dual = preset.dual ?: return null
        if (dual.enabled == on) return null
        return apply(brushes, target, preset.copy(dual = dual.copy(enabled = on)))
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
            groupName = factory?.groupName ?: base.groupName,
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

    /**
     * The brush shown as [visibleId] back to its settings at lock time, as the sub tool lock does on
     * switching away: [snapshot] null stands for the factory brush itself, so its in-place record goes.
     * The brush keeps its place, name and group. Null when its settings are already those, or it is gone.
     */
    fun restoreLocked(brushes: List<ImportedBrush>, visibleId: String, snapshot: ImportedBrush?, factory: List<ImportedBrush>): InPlaceResult? {
        if (snapshot == null) {
            val original = factory.firstOrNull { it.id == visibleId } ?: return null
            if (brushes.none { it.id == recordId(visibleId) }) return null
            return InPlaceResult(brushes.filterNot { it.id == recordId(visibleId) }, original.copy(hidden = false))
        }
        val current = brushes.firstOrNull { it.id == snapshot.id } ?: return null
        if (sameSettings(current, snapshot) && current.antiAliasMode == snapshot.antiAliasMode) return null
        val back = restored(current, snapshot).copy(name = current.name)
        return InPlaceResult(brushes.map { if (it.id == back.id) back else it }, back)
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

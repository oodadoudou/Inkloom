package app.inkloom.settings

import app.inkloom.importer.BrushGroupOperations
import app.inkloom.model.BrushFormat
import app.inkloom.model.BrushToolRole
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The drawing tools, each a button of its own on the tool rail with its own sub tool
 * groups. A kind is a grouping of library categories; the engine still draws with [engineTool].
 * [categories] are the factory categories that are this kind's sub tool groups, in tab order.
 */
enum class BrushToolKind(val engineTool: EditorTool, val categories: List<String>) {
    PEN(EditorTool.PEN, listOf("Pen")),
    /** Crayon, chalk and pastel live in the Pencil tool's Pastel group. */
    PENCIL(EditorTool.PEN, listOf("Pencil", "Crayon")),
    /** Brush tool holds the Watercolor and Thick paint groups, and the Paint Blend set when it is turned on. */
    BRUSH(EditorTool.PEN, listOf("Brush", "Watercolor", "Paint Blend")),
    AIRBRUSH(EditorTool.PEN, listOf("Airbrush")),
    /** Decoration tool groups, each filled from the factory decoration brushes. */
    DECORATION(EditorTool.PEN, listOf("Effect", "Hatching", "Pattern", "Clothing", "Plant", "Landscape")),
    ERASER(EditorTool.ERASER, listOf("Erasers")),
    BLEND(EditorTool.SMUDGE, listOf("Blend")),
}

/** The kinds' mapping to library groups, the one place it is decided. Liquify keeps its own tool. */
object BrushToolKinds {
    /** The rail kinds added beside the Pen button; Eraser and Blend are the ERASER and SMUDGE buttons. */
    val railKinds: List<BrushToolKind> = listOf(BrushToolKind.PENCIL, BrushToolKind.BRUSH, BrushToolKind.AIRBRUSH, BrushToolKind.DECORATION)

    /** The kind of a factory category, or null for one outside every kind (Liquify). */
    fun ofCategory(category: String): BrushToolKind? =
        BrushToolKind.entries.firstOrNull { kind -> kind.categories.any { it.equals(category, ignoreCase = true) } }

    /** The everyday set sits in no kind's category; each brush lights the button of its kind. */
    private val everydayKinds: Map<String, BrushToolKind> = mapOf(
        "system-everyday-pencil" to BrushToolKind.PENCIL, "system-everyday-airbrush" to BrushToolKind.AIRBRUSH,
        "system-everyday-brush" to BrushToolKind.BRUSH, "system-everyday-watercolor" to BrushToolKind.BRUSH,
        "system-everyday-marker" to BrushToolKind.BRUSH, "system-everyday-effect" to BrushToolKind.DECORATION,
        "system-everyday-scatter" to BrushToolKind.DECORATION, "system-everyday-eraser" to BrushToolKind.ERASER,
        "system-everyday-ball-pen" to BrushToolKind.PEN, "system-everyday-pixel-pen" to BrushToolKind.PEN,
        "system-everyday-blur" to BrushToolKind.BLEND, "system-everyday-smudge" to BrushToolKind.BLEND,
    )

    private val factoryCategories: List<String> = BrushToolKind.entries.flatMap { it.categories } + "Liquify"

    fun isFactoryCategory(path: String): Boolean = factoryCategories.any { it.equals(path, ignoreCase = true) }

    /**
     * The kind a group's brushes belong to: the nearest assignment on the path or above it, then the
     * factory category it sits in, then its top name ([ShortcutBrushSelection.kindByName]), else Brush.
     * Null for the Liquify category, whose brushes stay with the Liquify tool.
     */
    fun ofGroup(path: String, assignments: Map<String, BrushToolKind>): BrushToolKind? {
        val normalized = BrushGroupOperations.normalize(path)
        if (normalized.isBlank()) return BrushToolKind.BRUSH
        var current: String? = normalized
        while (current != null) {
            assignments.entries.firstOrNull { it.key.equals(current, ignoreCase = true) }?.let { return it.value }
            current = BrushGroupOperations.parent(current)
        }
        val top = normalized.substringBefore('/')
        if (isFactoryCategory(top)) return ofCategory(top)
        return ShortcutBrushSelection.kindByName(top) ?: BrushToolKind.BRUSH
    }

    /** The kind [brush] belongs to: its group's, or for a brush outside any group its role's and name's. */
    fun of(brush: ImportedBrush, assignments: Map<String, BrushToolKind>): BrushToolKind? {
        if (brush.format == BrushFormat.SYSTEM) return ofCategory(brush.groupName) ?: everydayKinds[brush.id]
        if (brush.groupName.isNotBlank()) return ofGroup(brush.groupName, assignments)
        return when (brush.toolBinding.role) {
            BrushToolRole.ERASE -> BrushToolKind.ERASER
            BrushToolRole.SMUDGE, BrushToolRole.CLONE -> BrushToolKind.BLEND
            BrushToolRole.LIQUIFY -> null
            else -> ShortcutBrushSelection.kindByName(brush.name)?.takeIf { it.engineTool == EditorTool.PEN } ?: BrushToolKind.BRUSH
        }
    }

    /**
     * The kind lit on the rail: the eraser and blend tools are their own kinds; a drawing brush's kind
     * is its group's, Pen when that kind draws with another engine tool. Null for every other tool.
     */
    fun current(tool: EditorTool, brush: ImportedBrush?, assignments: Map<String, BrushToolKind>): BrushToolKind? = when (tool) {
        EditorTool.ERASER -> BrushToolKind.ERASER
        EditorTool.SMUDGE -> BrushToolKind.BLEND
        EditorTool.PEN -> brush?.let { of(it, assignments) }?.takeIf { it.engineTool == EditorTool.PEN } ?: BrushToolKind.PEN
        else -> null
    }

    /** The kind's groups among [groups] (factory categories and user group paths), in their order. */
    fun groupsOf(kind: BrushToolKind, groups: List<String>, assignments: Map<String, BrushToolKind>): List<String> =
        groups.filter { group -> if (isFactoryCategory(group)) ofCategory(group) == kind else ofGroup(group, assignments) == kind }

    /**
     * The brush a kind's button returns to: the one last used with it, else the first of its first
     * group (G Pen for Pen). [brushes] is every selectable brush, factory ones first.
     */
    fun rememberedBrush(kind: BrushToolKind, memory: Map<BrushToolKind, String>, brushes: List<ImportedBrush>,
                        assignments: Map<String, BrushToolKind>): ImportedBrush? {
        val usable = brushes.filter { !it.hidden && it.toolBinding.isSupported && of(it, assignments) == kind }
        memory[kind]?.let { id -> usable.firstOrNull { it.id == id }?.let { return it } }
        return kind.categories.firstNotNullOfOrNull { category ->
            usable.firstOrNull { it.groupName.equals(category, ignoreCase = true) }
        } ?: usable.firstOrNull()
    }

    /** [memory] with [brush] as the last one used with its kind. */
    fun remember(memory: Map<BrushToolKind, String>, brush: ImportedBrush, assignments: Map<String, BrushToolKind>): Map<BrushToolKind, String> {
        val kind = of(brush, assignments) ?: return memory
        return if (memory[kind] == brush.id) memory else memory + (kind to brush.id)
    }

    /** The group the kind's pop-up opens on: the brush's own when it is one of the kind's, else the kind's first. */
    fun popupGroup(kind: BrushToolKind, brush: ImportedBrush?, assignments: Map<String, BrushToolKind>): String =
        brush?.takeIf { of(it, assignments) == kind }?.groupName?.ifBlank { null } ?: kind.categories.first()

    /** [assignments] with [path] moved to [kind]; a factory category's kind is fixed. */
    fun assign(assignments: Map<String, BrushToolKind>, path: String, kind: BrushToolKind): Map<String, BrushToolKind> {
        val normalized = BrushGroupOperations.normalize(path)
        if (normalized.isBlank() || isFactoryCategory(normalized)) return assignments
        return assignments.filterKeys { !it.equals(normalized, ignoreCase = true) } + (normalized to kind)
    }

    /** A renamed group keeps its kind, and so do the groups inside it. */
    fun renamed(assignments: Map<String, BrushToolKind>, oldPath: String, newPath: String): Map<String, BrushToolKind> {
        val old = BrushGroupOperations.normalize(oldPath)
        val new = BrushGroupOperations.normalize(newPath)
        if (old.isBlank() || new.isBlank()) return assignments
        val moved = assignments.mapKeys { (path, _) ->
            when {
                path.equals(old, ignoreCase = true) -> new
                path.startsWith("$old/", ignoreCase = true) -> new + path.substring(old.length)
                else -> path
            }
        }
        // A new name that suggests another tool does not move the group.
        val kind = ofGroup(old, assignments)
        return if (kind != null && ofGroup(new, moved) != kind) assign(moved, new, kind) else moved
    }

    /** A deleted group's kind, and its children's, are forgotten. */
    fun deleted(assignments: Map<String, BrushToolKind>, path: String): Map<String, BrushToolKind> {
        val normalized = BrushGroupOperations.normalize(path)
        return assignments.filterKeys { !BrushGroupOperations.isWithin(it, normalized) }
    }

    /** What a brush-group shortcut picks: P toggles Pen and Pencil; B steps Brush, Airbrush, Decoration. */
    fun shortcutKind(group: ShortcutBrushGroup, current: BrushToolKind?, toggle: Boolean = false): BrushToolKind = when (group) {
        ShortcutBrushGroup.PEN -> if (toggle && current == BrushToolKind.PEN) BrushToolKind.PENCIL else BrushToolKind.PEN
        ShortcutBrushGroup.PENCIL -> BrushToolKind.PENCIL
        ShortcutBrushGroup.BRUSH -> if (!toggle) BrushToolKind.BRUSH else when (current) {
            BrushToolKind.BRUSH -> BrushToolKind.AIRBRUSH
            BrushToolKind.AIRBRUSH -> BrushToolKind.DECORATION
            else -> BrushToolKind.BRUSH
        }
    }

    /**
     * The brush a brush-group shortcut selects for [kind]: the shortcut's own group when the user set
     * one in Settings (Pen, Pencil and Brush only), else the brush the kind last drew with.
     */
    fun shortcutBrush(kind: BrushToolKind, settings: AppSettings, brushes: List<ImportedBrush>): ImportedBrush? {
        val group = when (kind) {
            BrushToolKind.PEN -> ShortcutBrushGroup.PEN
            BrushToolKind.PENCIL -> ShortcutBrushGroup.PENCIL
            BrushToolKind.BRUSH -> ShortcutBrushGroup.BRUSH
            else -> null
        }
        val target = group?.let { settings.shortcutBrushGroupTargets.forGroup(it) }?.takeIf(String::isNotBlank)
        return target?.let { ShortcutBrushSelection.preferred(brushes, requireNotNull(group), it) }
            ?: rememberedBrush(kind, settings.brushKindBrushes, brushes, settings.brushGroupKinds)
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun encodeGroupKinds(assignments: Map<String, BrushToolKind>): String =
        buildJsonObject { assignments.forEach { (path, kind) -> put(path, JsonPrimitive(kind.name)) } }.toString()

    fun decodeGroupKinds(raw: String?): Map<String, BrushToolKind> = decodeObject(raw).mapNotNull { (path, value) ->
        val normalized = BrushGroupOperations.normalize(path)
        val kind = BrushToolKind.entries.firstOrNull { it.name == value }
        if (normalized.isBlank() || kind == null || isFactoryCategory(normalized)) null else normalized to kind
    }.toMap()

    fun encodeKindBrushes(memory: Map<BrushToolKind, String>): String =
        buildJsonObject { memory.forEach { (kind, id) -> put(kind.name, JsonPrimitive(id)) } }.toString()

    fun decodeKindBrushes(raw: String?): Map<BrushToolKind, String> = decodeObject(raw).mapNotNull { (name, id) ->
        BrushToolKind.entries.firstOrNull { it.name == name }?.takeIf { id.isNotBlank() }?.let { it to id }
    }.toMap()

    private fun decodeObject(raw: String?): List<Pair<String, String>> = runCatching {
        json.parseToJsonElement(raw.orEmpty().ifBlank { "{}" }).jsonObject.mapNotNull { (key, value) ->
            runCatching { key to value.jsonPrimitive.content }.getOrNull()
        }
    }.getOrDefault(emptyList())
}

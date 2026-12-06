package app.inkloom.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One button of CSP's Quick Access palette: a command (a menu command, a tool or an auto action,
 * by its id), a drawing colour (ARGB as hex), a brush (its id) or a separator.
 */
data class QuickAccessItem(val kind: Kind, val value: String = "") {
    /** [GROUP] heads a group of the buttons after it, named [value] (CSP's Quick Access groups). */
    enum class Kind { COMMAND, COLOR, BRUSH, SEPARATOR, GROUP }

    val argb: Int? get() = if (kind == Kind.COLOR) value.toLongOrNull(16)?.toInt() else null

    companion object {
        fun command(id: String) = QuickAccessItem(Kind.COMMAND, id)
        fun color(argb: Int) = QuickAccessItem(Kind.COLOR, "%08X".format(argb))
        fun brush(id: String) = QuickAccessItem(Kind.BRUSH, id)
        val SEPARATOR = QuickAccessItem(Kind.SEPARATOR)
        fun group(name: String) = QuickAccessItem(Kind.GROUP, name)
    }
}

data class QuickAccessSet(val id: String, val name: String, val items: List<QuickAccessItem> = emptyList())

/** The palette's sets, the one shown, and whether buttons show as a list with names or as tiles. */
data class QuickAccess(
    val sets: List<QuickAccessSet> = QuickAccessSets.DEFAULT,
    val current: String = sets.firstOrNull()?.id.orEmpty(),
    val list: Boolean = false,
    /** CSP's tile sizes: small, medium, large. */
    val tileSize: Int = 1,
) {
    val shown: QuickAccessSet get() = sets.firstOrNull { it.id == current } ?: sets.first()
}

object QuickAccessSets {
    const val MAX_SETS = 16
    const val MAX_ITEMS = 96
    const val MAX_NAME_LENGTH = 24
    private const val MAX_VALUE_LENGTH = 128

    /** A fresh install's set: what a painter reaches for between strokes. */
    val DEFAULT: List<QuickAccessSet> = listOf(QuickAccessSet("set-1", "1", listOf(
        ShortcutAction.UNDO.name, ShortcutAction.REDO.name, CommandCatalog.CLEAR_LAYER, CommandCatalog.FILL_SELECTION,
        CommandCatalog.TRANSFORM, ShortcutAction.DESELECT.name, ShortcutAction.FLIP_VIEW_HORIZONTAL.name, ShortcutAction.RESET_VIEW_ROTATION.name,
        ShortcutAction.FIT_PAGE.name, CommandCatalog.SWAP_COLORS, CommandCatalog.TRANSPARENT_COLOR, ShortcutAction.NEW_LAYER.name,
    ).map(QuickAccessItem::command)))

    fun normalize(value: QuickAccess): QuickAccess {
        val sets = value.sets.map { set ->
            QuickAccessSet(set.id.trim().take(MAX_VALUE_LENGTH), set.name.take(MAX_NAME_LENGTH), set.items
                .map { it.copy(value = it.value.trim().take(MAX_VALUE_LENGTH)) }
                .filter { it.kind == QuickAccessItem.Kind.SEPARATOR || (it.value.isNotEmpty() && (it.kind != QuickAccessItem.Kind.COLOR || it.argb != null)) }
                .take(MAX_ITEMS))
        }.filter { it.id.isNotEmpty() }.distinctBy(QuickAccessSet::id).take(MAX_SETS).ifEmpty { DEFAULT }
        return QuickAccess(sets, value.current.takeIf { id -> sets.any { it.id == id } } ?: sets.first().id, value.list, value.tileSize.coerceIn(0, 2))
    }

    private fun QuickAccess.withShown(change: (QuickAccessSet) -> QuickAccessSet): QuickAccess =
        normalize(copy(sets = sets.map { if (it.id == shown.id) change(it) else it }))

    /** Adds a set named [name] and shows it. */
    fun withSet(value: QuickAccess, id: String, name: String): QuickAccess =
        if (value.sets.size >= MAX_SETS || value.sets.any { it.id == id }) value else normalize(value.copy(sets = value.sets + QuickAccessSet(id, name), current = id))

    /** Removes the set shown and shows its neighbour; the last set stays. */
    fun withoutShown(value: QuickAccess): QuickAccess {
        if (value.sets.size <= 1) return value
        val at = value.sets.indexOfFirst { it.id == value.shown.id }
        val left = value.sets.filterIndexed { index, _ -> index != at }
        return normalize(value.copy(sets = left, current = left[at.coerceAtMost(left.lastIndex)].id))
    }

    fun renamed(value: QuickAccess, name: String): QuickAccess = value.withShown { it.copy(name = name) }

    fun shown(value: QuickAccess, id: String): QuickAccess = normalize(value.copy(current = id))

    /** Adds [item] to the set shown; a button already there is not added twice, separators always are. */
    fun withItem(value: QuickAccess, item: QuickAccessItem): QuickAccess = value.withShown { set ->
        if (item.kind != QuickAccessItem.Kind.SEPARATOR && item.kind != QuickAccessItem.Kind.GROUP && item in set.items) set else set.copy(items = set.items + item)
    }

    fun withoutItem(value: QuickAccess, index: Int): QuickAccess = value.withShown { set -> set.copy(items = set.items.filterIndexed { at, _ -> at != index }) }

    /** Moves the button at [from] to stand at [to]. */
    fun moved(value: QuickAccess, from: Int, to: Int): QuickAccess = value.withShown { set ->
        if (from == to || from !in set.items.indices || to !in set.items.indices) set
        else set.copy(items = set.items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun nextName(value: QuickAccess): String = generateSequence(value.sets.size + 1) { it + 1 }.map(Int::toString).first { name -> value.sets.none { it.name == name } }
}

/** Stores the Quick Access sets as JSON in preferences and backups. */
object QuickAccessCodec {
    private const val MAX_TEXT_LENGTH = 256 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    fun toJson(value: QuickAccess): JsonObject = QuickAccessSets.normalize(value).let { normal ->
        buildJsonObject {
            put("current", normal.current)
            put("list", normal.list)
            put("tile", normal.tileSize)
            put("sets", buildJsonArray {
                normal.sets.forEach { set ->
                    add(buildJsonObject {
                        put("id", set.id)
                        put("name", set.name)
                        put("items", buildJsonArray {
                            set.items.forEach { item -> add(buildJsonObject { put("kind", item.kind.name); if (item.value.isNotEmpty()) put("value", item.value) }) }
                        })
                    })
                }
            })
        }
    }

    fun encode(value: QuickAccess): String = toJson(value).toString()

    /** Null or unreadable text gives the default sets. */
    fun decode(text: String?): QuickAccess = if (text.isNullOrBlank() || text.length > MAX_TEXT_LENGTH) QuickAccess() else runCatching { fromJson(json.parseToJsonElement(text)) }.getOrDefault(QuickAccess())

    fun fromJson(element: JsonElement): QuickAccess {
        val root = element.jsonObject
        val sets = root.getValue("sets").jsonArray.mapNotNull { value ->
            runCatching {
                val set = value.jsonObject
                QuickAccessSet(set.getValue("id").jsonPrimitive.content, set["name"]?.jsonPrimitive?.content.orEmpty(),
                    set["items"]?.jsonArray?.mapNotNull { item ->
                        runCatching {
                            val kind = QuickAccessItem.Kind.entries.first { it.name == item.jsonObject.getValue("kind").jsonPrimitive.content }
                            QuickAccessItem(kind, item.jsonObject["value"]?.jsonPrimitive?.content.orEmpty().let { if (kind == QuickAccessItem.Kind.COMMAND) app.inkloom.document.LegacyKeys.command(it) else it })
                        }.getOrNull()
                    }.orEmpty())
            }.getOrNull()
        }
        return QuickAccessSets.normalize(QuickAccess(sets, root["current"]?.jsonPrimitive?.content.orEmpty(), root["list"]?.jsonPrimitive?.boolean ?: false,
            root["tile"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1))
    }
}

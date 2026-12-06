package app.inkloom.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * CSP's auto action: a named list of command ids, replayed in order. Strokes are never steps.
 * [skipped] holds the indexes of steps switched off: they stay listed and are passed over when
 * played. [set] is the auto action set it belongs to. [settings] holds, by step index, the
 * values a step's dialog was applied with (a filter's settings); such a step replays them without
 * the dialog unless its index is in [asking], CSP's "change settings" switch.
 */
data class AutoAction(
    val id: String,
    val name: String,
    val steps: List<String> = emptyList(),
    val skipped: Set<Int> = emptySet(),
    val set: String = AutoActions.DEFAULT_SET,
    val settings: Map<Int, String> = emptyMap(),
    val asking: Set<Int> = emptySet(),
) {
    /** The steps that play when started at step [from]: each with its index, the switched-off ones left out. */
    fun playable(from: Int = 0): List<String> = steps.filterIndexed { index, _ -> index >= from && index !in skipped }

    /** [playable] with each step's recorded settings and whether it asks for them. */
    fun playableSteps(from: Int = 0): List<AutoActionStep> = steps.indices.filter { it >= from && it !in skipped }
        .map { AutoActionStep(steps[it], settings[it], it in asking) }

    /**
     * This action with its steps rearranged: [order] lists old step indexes in their new order (an
     * index may repeat, to copy a step). Switches and settings go with their steps.
     */
    fun rearranged(order: List<Int>): AutoAction {
        val kept = order.filter { it in steps.indices }
        return copy(steps = kept.map(steps::get),
            skipped = kept.withIndex().filter { it.value in skipped }.mapTo(linkedSetOf()) { it.index },
            settings = kept.withIndex().mapNotNull { (at, old) -> settings[old]?.let { at to it } }.toMap(),
            asking = kept.withIndex().filter { it.value in asking }.mapTo(linkedSetOf()) { it.index })
    }
}

/** One step as it plays: the command, the values it was recorded with, and whether its dialog opens instead. */
data class AutoActionStep(val id: String, val settings: String? = null, val ask: Boolean = false)

/** A named group of auto actions. The default set has no entry until it is renamed. */
data class AutoActionSet(val id: String, val name: String)

object AutoActions {
    const val MAX_ACTIONS = 64
    const val MAX_STEPS = 200
    const val MAX_SETS = 24
    const val MAX_NAME_LENGTH = 48
    /** The set every action recorded before sets existed belongs to. It cannot be deleted. */
    const val DEFAULT_SET = "default"
    private const val MAX_ID_LENGTH = 128
    /** A step's recorded settings: a filter's values fit easily. */
    const val MAX_SETTINGS_LENGTH = 8 * 1024

    fun normalize(values: List<AutoAction>): List<AutoAction> = values
        .map { action ->
            val steps = action.steps.map(String::trim)
            val kept = steps.indices.filter { steps[it].isNotEmpty() && steps[it].length <= MAX_ID_LENGTH }.take(MAX_STEPS)
            // A dropped step takes its switches and settings with it; the others keep theirs at their new places.
            action.copy(steps = steps, settings = action.settings.filterValues { it.length <= MAX_SETTINGS_LENGTH }).rearranged(kept)
                .copy(id = action.id.trim().take(MAX_ID_LENGTH), name = action.name.take(MAX_NAME_LENGTH),
                    set = action.set.trim().take(MAX_ID_LENGTH).ifEmpty { DEFAULT_SET })
        }
        .filter { it.id.isNotEmpty() }
        .distinctBy(AutoAction::id)
        .take(MAX_ACTIONS)

    fun normalizeSets(sets: List<AutoActionSet>): List<AutoActionSet> = sets
        .map { AutoActionSet(it.id.trim().take(MAX_ID_LENGTH), it.name.take(MAX_NAME_LENGTH)) }
        .filter { it.id.isNotEmpty() }.distinctBy(AutoActionSet::id).take(MAX_SETS)

    /**
     * Every set in order: the default set first (named [defaultName] until renamed), then the
     * others; a set that only an action names is listed too, so no action is ever out of reach.
     */
    fun sets(sets: List<AutoActionSet>, actions: List<AutoAction>, defaultName: String): List<AutoActionSet> {
        val declared = normalizeSets(sets)
        val default = declared.firstOrNull { it.id == DEFAULT_SET } ?: AutoActionSet(DEFAULT_SET, defaultName)
        val orphans = actions.map(AutoAction::set).distinct().filter { id -> id != DEFAULT_SET && declared.none { it.id == id } }
        return listOf(default) + declared.filter { it.id != DEFAULT_SET } + orphans.map { AutoActionSet(it, it) }
    }

    fun inSet(actions: List<AutoAction>, set: String): List<AutoAction> = actions.filter { it.set == set }

    fun withAction(values: List<AutoAction>, action: AutoAction): List<AutoAction> =
        normalize(if (values.any { it.id == action.id }) values.map { if (it.id == action.id) action else it } else values + action)

    fun without(values: List<AutoAction>, id: String): List<AutoAction> = withoutStepsFor(values.filterNot { it.id == id }, setOf(id))

    /** [values] without the steps that ran an action in [removed]: they would play nothing; switches and settings move up with the rest. */
    private fun withoutStepsFor(values: List<AutoAction>, removed: Set<String>): List<AutoAction> {
        val gone = removed.mapTo(hashSetOf(), CommandCatalog::autoActionCommandId)
        return values.map { action ->
            if (action.steps.none { it in gone }) action else action.rearranged(action.steps.indices.filter { action.steps[it] !in gone })
        }
    }

    fun withSet(sets: List<AutoActionSet>, set: AutoActionSet): List<AutoActionSet> =
        normalizeSets(if (sets.any { it.id == set.id }) sets.map { if (it.id == set.id) set else it } else sets + set)

    /** Removes [set] and its actions; the default set stays. */
    fun withoutSet(sets: List<AutoActionSet>, actions: List<AutoAction>, set: String): Pair<List<AutoActionSet>, List<AutoAction>> =
        if (set == DEFAULT_SET) sets to actions
        else sets.filterNot { it.id == set } to withoutStepsFor(actions.filterNot { it.set == set }, actions.filter { it.set == set }.mapTo(hashSetOf(), AutoAction::id))

    /** Switches step [index] of [action] on or off. */
    fun toggledStep(action: AutoAction, index: Int): AutoAction =
        if (index !in action.steps.indices) action else action.copy(skipped = if (index in action.skipped) action.skipped - index else action.skipped + index)

    /** Switches CSP's "change settings" of step [index]: on, the step's dialog opens when it plays. */
    fun toggledAsking(action: AutoAction, index: Int): AutoAction =
        if (index !in action.steps.indices) action else action.copy(asking = if (index in action.asking) action.asking - index else action.asking + index)

    /** [action] without step [index]; the switches of the steps after it move up with them. */
    fun withoutStep(action: AutoAction, index: Int): AutoAction =
        if (index !in action.steps.indices) action else action.rearranged(action.steps.indices.filter { it != index })

    /** Step [from] dragged to place [to] within [action]. */
    fun movedStep(action: AutoAction, from: Int, to: Int): AutoAction {
        if (from !in action.steps.indices) return action
        val order = action.steps.indices.toMutableList().apply { removeAt(from); add(to.coerceIn(0, size), from) }
        return action.rearranged(order)
    }

    /** Action [id] dragged to place [to] among the actions of its set; actions of other sets keep their places. */
    fun movedAction(values: List<AutoAction>, id: String, to: Int): List<AutoAction> {
        val action = values.firstOrNull { it.id == id } ?: return values
        val siblings = inSet(values, action.set).toMutableList().apply { remove(action); add(to.coerceIn(0, size), action) }
        val queue = ArrayDeque(siblings)
        return values.map { if (it.set == action.set) queue.removeFirst() else it }
    }

    /** CSP's Duplicate auto action: a copy named [name] with the id [newId], right after the original. */
    fun duplicated(values: List<AutoAction>, id: String, newId: String, name: String): List<AutoAction> {
        val index = values.indexOfFirst { it.id == id }
        if (index < 0 || values.size >= MAX_ACTIONS) return values
        return normalize(values.toMutableList().apply { add(index + 1, values[index].copy(id = newId, name = name.take(MAX_NAME_LENGTH))) })
    }

    /** CSP's Move auto action to a different set; with [copyId], Copy auto action to a different set. */
    fun toSet(values: List<AutoAction>, id: String, set: String, copyId: String? = null): List<AutoAction> {
        val action = values.firstOrNull { it.id == id } ?: return values
        if (copyId == null) return values.map { if (it.id == id) it.copy(set = set) else it }
        return if (values.size >= MAX_ACTIONS) values else normalize(values + action.copy(id = copyId, set = set))
    }

    /** The first "<base> n" not already taken. */
    fun nextName(values: List<AutoAction>, base: String): String =
        generateSequence(values.size + 1) { it + 1 }.map { "$base $it" }.first { name -> values.none { it.name == name } }

    fun nextSetName(sets: List<AutoActionSet>, base: String): String =
        generateSequence(sets.size + 1) { it + 1 }.map { "$base $it" }.first { name -> sets.none { it.name == name } }

    /**
     * [imported] joined to [actions] as the new set [set]: every action gets a fresh id from
     * [newId], and steps that play another action of the file follow it to its new id.
     */
    fun withImported(actions: List<AutoAction>, imported: List<AutoAction>, set: String, newId: () -> String): List<AutoAction> {
        val ids = imported.associate { it.id to newId() }
        val commands = ids.entries.associate { (old, new) -> CommandCatalog.autoActionCommandId(old) to CommandCatalog.autoActionCommandId(new) }
        return normalize(actions + imported.map { action ->
            action.copy(id = ids.getValue(action.id), set = set, steps = action.steps.map { commands[it] ?: it })
        })
    }
}

/** Stores auto actions and their sets as JSON in preferences and backups. */
object AutoActionCodec {
    private const val MAX_TEXT_LENGTH = 512 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    private fun actionJson(action: AutoAction): JsonObject = buildJsonObject {
        put("id", action.id)
        put("name", action.name)
        put("steps", buildJsonArray { action.steps.forEach { add(JsonPrimitive(it)) } })
        if (action.skipped.isNotEmpty()) put("skipped", buildJsonArray { action.skipped.sorted().forEach { add(JsonPrimitive(it)) } })
        if (action.set != AutoActions.DEFAULT_SET) put("set", action.set)
        if (action.settings.isNotEmpty()) put("settings", buildJsonObject { action.settings.toSortedMap().forEach { (index, value) -> put(index.toString(), value) } })
        if (action.asking.isNotEmpty()) put("asking", buildJsonArray { action.asking.sorted().forEach { add(JsonPrimitive(it)) } })
    }

    private fun action(element: JsonElement): AutoAction? = runCatching {
        val item = element.jsonObject
        AutoAction(
            id = item.getValue("id").jsonPrimitive.content,
            name = item["name"]?.jsonPrimitive?.content.orEmpty(),
            steps = item["steps"]?.jsonArray?.map { app.inkloom.document.LegacyKeys.command(it.jsonPrimitive.content) }.orEmpty(),
            skipped = item["skipped"]?.jsonArray?.mapTo(linkedSetOf()) { it.jsonPrimitive.int }.orEmpty(),
            set = item["set"]?.jsonPrimitive?.content ?: AutoActions.DEFAULT_SET,
            settings = item["settings"]?.jsonObject?.entries?.mapNotNull { (index, value) ->
                index.toIntOrNull()?.let { it to value.jsonPrimitive.content } }?.toMap().orEmpty(),
            asking = item["asking"]?.jsonArray?.mapTo(linkedSetOf()) { it.jsonPrimitive.int }.orEmpty(),
        )
    }.getOrNull()

    /** The actions alone, as saved before sets existed; still what a backup's "autoActions" holds. */
    fun toJson(values: List<AutoAction>): JsonArray = buildJsonArray { AutoActions.normalize(values).forEach { add(actionJson(it)) } }

    fun setsToJson(sets: List<AutoActionSet>): JsonArray = buildJsonArray {
        AutoActions.normalizeSets(sets).forEach { set -> add(buildJsonObject { put("id", set.id); put("name", set.name) }) }
    }

    fun encode(values: List<AutoAction>): String = toJson(values).toString()

    fun encodeSets(sets: List<AutoActionSet>): String = setsToJson(sets).toString()

    fun decode(text: String?): List<AutoAction> = if (text.isNullOrBlank() || text.length > MAX_TEXT_LENGTH) emptyList() else runCatching {
        AutoActions.normalize(json.parseToJsonElement(text).jsonArray.mapNotNull(::action))
    }.getOrDefault(emptyList())

    fun decodeSets(text: String?): List<AutoActionSet> = if (text.isNullOrBlank() || text.length > MAX_TEXT_LENGTH) emptyList() else runCatching {
        AutoActions.normalizeSets(json.parseToJsonElement(text).jsonArray.mapNotNull { element ->
            runCatching { element.jsonObject.let { AutoActionSet(it.getValue("id").jsonPrimitive.content, it["name"]?.jsonPrimitive?.content.orEmpty()) } }.getOrNull()
        })
    }.getOrDefault(emptyList())
}

/** One auto action set as a file, to pass on or keep: its name and its actions. */
object AutoActionSetFile {
    const val FILE_EXTENSION = "inkloom-actions.json"
    const val MIME_TYPE = "application/json"
    const val MAX_FILE_BYTES = 512 * 1024
    private const val FORMAT = "inkloom-auto-actions"
    private const val VERSION = 1
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    data class Content(val name: String, val actions: List<AutoAction>)

    fun encode(name: String, actions: List<AutoAction>): ByteArray = json.encodeToString(JsonObject.serializer(), buildJsonObject {
        put("format", FORMAT)
        put("version", VERSION)
        put("name", name.take(AutoActions.MAX_NAME_LENGTH))
        // The set is the file: actions are written without one and join whichever set they are imported as.
        put("actions", AutoActionCodec.toJson(actions.map { it.copy(set = AutoActions.DEFAULT_SET) }))
    }).toByteArray(Charsets.UTF_8)

    fun decode(bytes: ByteArray): Result<Content> = runCatching {
        require(bytes.isNotEmpty() && bytes.size <= MAX_FILE_BYTES) { "Not an auto action set file." }
        val root = json.parseToJsonElement(bytes.toString(Charsets.UTF_8)).jsonObject
        require(root["format"]?.jsonPrimitive?.content == FORMAT) { "Not an auto action set file." }
        require((root["version"]?.jsonPrimitive?.int ?: 0) in 1..VERSION) { "Unsupported auto action set version." }
        val actions = AutoActionCodec.decode(root.getValue("actions").toString())
        require(actions.isNotEmpty()) { "The auto action set is empty." }
        Content(root["name"]?.jsonPrimitive?.content.orEmpty().take(AutoActions.MAX_NAME_LENGTH), actions)
    }
}

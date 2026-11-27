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
 * played. [set] is the auto action set it belongs to.
 */
data class AutoAction(
    val id: String,
    val name: String,
    val steps: List<String> = emptyList(),
    val skipped: Set<Int> = emptySet(),
    val set: String = AutoActions.DEFAULT_SET,
) {
    /** The steps that play when started at step [from]: each with its index, the switched-off ones left out. */
    fun playable(from: Int = 0): List<String> = steps.filterIndexed { index, _ -> index >= from && index !in skipped }
}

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

    fun normalize(values: List<AutoAction>): List<AutoAction> = values
        .map { action ->
            val steps = action.steps.map(String::trim)
            val kept = steps.indices.filter { steps[it].isNotEmpty() && steps[it].length <= MAX_ID_LENGTH }.take(MAX_STEPS)
            action.copy(id = action.id.trim().take(MAX_ID_LENGTH), name = action.name.take(MAX_NAME_LENGTH), steps = kept.map(steps::get),
                // A dropped step takes its switch with it; the others keep theirs at their new places.
                skipped = kept.withIndex().filter { (_, old) -> old in action.skipped }.mapTo(linkedSetOf()) { it.index },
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

    fun without(values: List<AutoAction>, id: String): List<AutoAction> = values.filterNot { it.id == id }

    fun withSet(sets: List<AutoActionSet>, set: AutoActionSet): List<AutoActionSet> =
        normalizeSets(if (sets.any { it.id == set.id }) sets.map { if (it.id == set.id) set else it } else sets + set)

    /** Removes [set] and its actions; the default set stays. */
    fun withoutSet(sets: List<AutoActionSet>, actions: List<AutoAction>, set: String): Pair<List<AutoActionSet>, List<AutoAction>> =
        if (set == DEFAULT_SET) sets to actions else sets.filterNot { it.id == set } to actions.filterNot { it.set == set }

    /** Switches step [index] of [action] on or off. */
    fun toggledStep(action: AutoAction, index: Int): AutoAction =
        if (index !in action.steps.indices) action else action.copy(skipped = if (index in action.skipped) action.skipped - index else action.skipped + index)

    /** [action] without step [index]; the switches of the steps after it move up with them. */
    fun withoutStep(action: AutoAction, index: Int): AutoAction = if (index !in action.steps.indices) action else action.copy(
        steps = action.steps.filterIndexed { at, _ -> at != index },
        skipped = action.skipped.filter { it != index }.mapTo(linkedSetOf()) { if (it > index) it - 1 else it })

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
    }

    private fun action(element: JsonElement): AutoAction? = runCatching {
        val item = element.jsonObject
        AutoAction(
            id = item.getValue("id").jsonPrimitive.content,
            name = item["name"]?.jsonPrimitive?.content.orEmpty(),
            steps = item["steps"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
            skipped = item["skipped"]?.jsonArray?.mapTo(linkedSetOf()) { it.jsonPrimitive.int }.orEmpty(),
            set = item["set"]?.jsonPrimitive?.content ?: AutoActions.DEFAULT_SET,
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

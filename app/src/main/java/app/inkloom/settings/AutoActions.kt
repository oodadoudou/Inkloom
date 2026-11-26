package app.inkloom.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** CSP's auto action: a named list of command ids, replayed in order. Strokes are never steps. */
data class AutoAction(val id: String, val name: String, val steps: List<String> = emptyList())

object AutoActions {
    const val MAX_ACTIONS = 64
    const val MAX_STEPS = 200
    const val MAX_NAME_LENGTH = 48
    private const val MAX_ID_LENGTH = 128

    fun normalize(values: List<AutoAction>): List<AutoAction> = values
        .map { it.copy(id = it.id.trim().take(MAX_ID_LENGTH), name = it.name.take(MAX_NAME_LENGTH),
            steps = it.steps.map(String::trim).filter { step -> step.isNotEmpty() && step.length <= MAX_ID_LENGTH }.take(MAX_STEPS)) }
        .filter { it.id.isNotEmpty() }
        .distinctBy(AutoAction::id)
        .take(MAX_ACTIONS)

    fun withAction(values: List<AutoAction>, action: AutoAction): List<AutoAction> =
        normalize(if (values.any { it.id == action.id }) values.map { if (it.id == action.id) action else it } else values + action)

    fun without(values: List<AutoAction>, id: String): List<AutoAction> = values.filterNot { it.id == id }

    /** The first "<base> n" not already taken. */
    fun nextName(values: List<AutoAction>, base: String): String =
        generateSequence(values.size + 1) { it + 1 }.map { "$base $it" }.first { name -> values.none { it.name == name } }
}

/** Stores auto actions as a JSON array in preferences and backups. */
object AutoActionCodec {
    private const val MAX_TEXT_LENGTH = 512 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    fun toJson(values: List<AutoAction>): JsonArray = buildJsonArray {
        AutoActions.normalize(values).forEach { action ->
            add(buildJsonObject {
                put("id", action.id)
                put("name", action.name)
                put("steps", buildJsonArray { action.steps.forEach { add(JsonPrimitive(it)) } })
            })
        }
    }

    fun encode(values: List<AutoAction>): String = toJson(values).toString()

    fun decode(text: String?): List<AutoAction> = if (text.isNullOrBlank() || text.length > MAX_TEXT_LENGTH) emptyList() else runCatching {
        AutoActions.normalize(json.parseToJsonElement(text).jsonArray.mapNotNull { element ->
            runCatching {
                val item = element.jsonObject
                AutoAction(
                    id = item.getValue("id").jsonPrimitive.content,
                    name = item["name"]?.jsonPrimitive?.content.orEmpty(),
                    steps = item["steps"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
                )
            }.getOrNull()
        })
    }.getOrDefault(emptyList())
}

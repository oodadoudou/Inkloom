package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One of CSP's font lists: a name and its fonts, as [FontFavorites] keeps entries (`system:` / `font:`, "default"). */
@Serializable
data class FontList(val name: String, val entries: List<String> = emptyList())

/** CSP's font lists, kept beside the imported fonts. */
class FontLists(root: File) {
    private val file = File(File(root, "fonts"), "lists.json")
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized fun list(): List<FontList> = runCatching {
        if (file.isFile) json.decodeFromString<List<FontList>>(file.readText()) else emptyList()
    }.getOrDefault(emptyList())

    /** A new empty list named [name] (made unique), and the lists after it. */
    @Synchronized fun create(name: String): List<FontList> {
        val lists = list()
        val base = name.trim().ifEmpty { "List" }
        val unique = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { n -> lists.none { it.name == n } }
        return save(lists + FontList(unique))
    }

    @Synchronized fun delete(name: String): List<FontList> = save(list().filterNot { it.name == name })

    @Synchronized fun setEntries(name: String, entries: List<String>): List<FontList> =
        save(list().map { if (it.name == name) it.copy(entries = entries.distinct()) else it })

    private fun save(lists: List<FontList>): List<FontList> {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(FontList.serializer()), lists))
        return lists
    }
}

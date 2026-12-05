package app.inkloom.document

import java.io.File

/** CSP's favourite fonts: font references (`system:` / `font:`, "" for the default) the font list shows first. */
class FontFavorites(root: File) {
    private val file = File(File(root, "fonts"), "favorites.txt")

    @Synchronized fun list(): List<String> = runCatching { if (file.isFile) file.readLines().filter { it.isNotBlank() }.distinct() else emptyList() }
        .getOrDefault(emptyList())

    /** [reference] added to the favourites, or taken off when it was one; the new list. */
    @Synchronized fun toggle(reference: String?): List<String> {
        val key = reference ?: DEFAULT
        val next = list().let { if (key in it) it - key else it + key }
        file.parentFile?.mkdirs()
        file.writeText(next.joinToString("\n"))
        return next
    }

    /** [entries] from a library backup added to the favourites; the new list. */
    @Synchronized fun merge(entries: List<String>): List<String> {
        val next = (list() + entries.filter { it.isNotBlank() }).distinct()
        file.parentFile?.mkdirs()
        file.writeText(next.joinToString("\n"))
        return next
    }

    companion object {
        /** The default font's entry. */
        const val DEFAULT = "default"
        fun reference(entry: String): String? = entry.takeUnless { it == DEFAULT }
    }
}

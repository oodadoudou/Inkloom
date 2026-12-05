package app.inkloom.document

import java.util.Locale

/** The materials and the user's folders, edited together by folder commands. */
data class MaterialShelf(val materials: List<Material>, val folders: List<String>)

/**
 * What the material grid shows: a folder (with its subfolders; null is everything), or the Favorite
 * folder ([favorites]), a tag, and search text.
 */
data class MaterialFilter(val folder: String? = null, val tag: String? = null, val query: String = "", val favorites: Boolean = false)

/** CSP's Material palette menu > Sorting: by name, date added, frequency of use or folder name. */
enum class MaterialSort { NAME, DATE, FREQUENCY, FOLDER }

/** CSP's Material palette menu > View: details, large thumbnails or small thumbnails. */
enum class MaterialDisplay { DETAILS, LARGE, SMALL }

/**
 * CSP's material tree, tags and search. Folders are paths such as `Characters/Hair`, stored on each
 * material; empty folders are kept in a list of their own. Every result is a new value.
 */
object MaterialLibrary {
    const val SEPARATOR = "/"
    const val MAX_DEPTH = 6
    const val MAX_SEGMENT = 40
    const val MAX_TAGS = 16
    const val MAX_TAG = 24

    /** A clean folder path: trimmed segments, no empty ones, at most [MAX_DEPTH] deep. */
    fun folderPath(raw: String): String = raw.replace('\\', '/').split('/')
        .map { it.trim().take(MAX_SEGMENT) }.filter { it.isNotEmpty() && it != "." && it != ".." }
        .take(MAX_DEPTH).joinToString(SEPARATOR)

    fun parent(path: String): String = path.substringBeforeLast(SEPARATOR, "")
    fun name(path: String): String = path.substringAfterLast(SEPARATOR)
    fun depth(path: String): Int = if (path.isEmpty()) 0 else path.count { it == '/' } + 1

    /** Tags trimmed, without a leading `#`, each once regardless of case, at most [MAX_TAGS]. */
    fun tags(raw: List<String>): List<String> = raw.map { it.trim().removePrefix("#").trim().take(MAX_TAG) }
        .filter(String::isNotEmpty).distinctBy { it.lowercase(Locale.ROOT) }.take(MAX_TAGS)

    /** Tags typed as one line, split at commas (either width) and `#`. */
    fun parseTags(text: String): List<String> = tags(text.split(',', '，', '#', '、'))

    /** [material] with its name, folder and tags cleaned up; a blank name keeps [fallbackName]. */
    fun normalized(material: Material, fallbackName: String = material.name): Material = material.copy(
        name = material.name.trim().take(80).ifBlank { fallbackName }, folder = folderPath(material.folder), tags = tags(material.tags))

    /** Every folder, with its ancestors, in tree order (parents before children, CSP's categories first, other siblings by name). */
    fun tree(shelf: MaterialShelf): List<String> {
        val paths = (shelf.folders + shelf.materials.map { it.folder }).map(::folderPath).filter(String::isNotEmpty)
        val all = paths.flatMap { path -> path.split(SEPARATOR).indices.map { i -> path.split(SEPARATOR).take(i + 1).joinToString(SEPARATOR) } }.toSet()
        return all.sortedWith { a, b -> compareSegments(a.split(SEPARATOR), b.split(SEPARATOR)) }
    }

    private fun compareSegments(a: List<String>, b: List<String>): Int {
        MaterialCategories.rank(a[0]).compareTo(MaterialCategories.rank(b[0])).takeIf { it != 0 }?.let { return it }
        for (i in 0 until minOf(a.size, b.size)) {
            val order = a[i].compareTo(b[i], ignoreCase = true).takeIf { it != 0 } ?: a[i].compareTo(b[i])
            if (order != 0) return order
        }
        return a.size - b.size
    }

    /** Whether [material] lies in [folder] or one of its subfolders. */
    fun inFolder(material: Material, folder: String): Boolean =
        folder.isEmpty() || material.folder == folder || material.folder.startsWith(folder + SEPARATOR)

    /**
     * Whether [material] matches every word of [query]: a word matches the name, the folder or a tag;
     * a `#word` must be one of the tags.
     */
    fun matches(material: Material, query: String): Boolean = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty).all { word ->
        val term = word.lowercase(Locale.ROOT)
        if (term.startsWith("#") && term.length > 1) material.tags.any { it.lowercase(Locale.ROOT) == term.drop(1) }
        else material.name.lowercase(Locale.ROOT).contains(term) || material.folder.lowercase(Locale.ROOT).contains(term) ||
            material.tags.any { it.lowercase(Locale.ROOT).contains(term) }
    }

    /** The materials [filter] shows, in [sort] order ([descending] reverses it); newest first by default. */
    fun filter(materials: List<Material>, filter: MaterialFilter, sort: MaterialSort = MaterialSort.DATE, descending: Boolean = true): List<Material> =
        sorted(materials.filter { material ->
            (!filter.favorites || material.favorite) &&
            (filter.folder == null || inFolder(material, filter.folder)) &&
                (filter.tag == null || material.tags.any { it.equals(filter.tag, ignoreCase = true) }) &&
                matches(material, filter.query)
        }, sort, descending)

    /** [materials] by [sort], ascending or [descending]; ties go by name. */
    fun sorted(materials: List<Material>, sort: MaterialSort, descending: Boolean): List<Material> {
        val byName = compareBy<Material, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val order: Comparator<Material> = when (sort) {
            MaterialSort.NAME -> byName
            MaterialSort.DATE -> compareBy<Material> { it.createdAt }.then(byName)
            MaterialSort.FREQUENCY -> compareBy<Material> { it.uses }.then(byName)
            MaterialSort.FOLDER -> compareBy<Material, String>(String.CASE_INSENSITIVE_ORDER) { it.folder }.then(byName)
        }
        return materials.sortedWith(if (descending) order.reversed() else order)
    }

    /** The tags used by [materials], most used first, then by name. */
    fun tagsOf(materials: List<Material>): List<String> = materials.flatMap { it.tags }
        .groupBy { it.lowercase(Locale.ROOT) }.values
        .sortedWith(compareByDescending<List<String>> { it.size }.thenBy { it.first().lowercase(Locale.ROOT) })
        .map { it.first() }

    /** A new empty folder [name] inside [parent]. */
    fun addFolder(shelf: MaterialShelf, parent: String, name: String): MaterialShelf {
        val path = folderPath(listOf(parent, name.replace('/', ' ')).filter(String::isNotEmpty).joinToString(SEPARATOR))
        require(path.isNotEmpty() && depth(path) > depth(folderPath(parent))) { "Folders can be up to $MAX_DEPTH deep" }
        return if (path in tree(shelf)) shelf else shelf.copy(folders = shelf.folders + path)
    }

    /**
     * Moves or renames the folder [from] to [to], with everything in it. Moving a folder into itself
     * is refused; a folder already named [to] is merged into.
     */
    fun moveFolder(shelf: MaterialShelf, from: String, to: String): MaterialShelf {
        val source = folderPath(from); val target = folderPath(to)
        require(source.isNotEmpty() && target.isNotEmpty()) { "Choose a folder" }
        if (target == source) return shelf
        require(!target.startsWith(source + SEPARATOR)) { "A folder cannot go inside itself" }
        fun moved(path: String) = when {
            path == source -> target
            path.startsWith(source + SEPARATOR) -> folderPath(target + path.removePrefix(source))
            else -> path
        }
        return MaterialShelf(shelf.materials.map { it.copy(folder = moved(it.folder)) }, shelf.folders.map(::moved).distinct())
    }

    /** Deletes the folder [path]; its materials and subfolders move up into its parent. */
    fun deleteFolder(shelf: MaterialShelf, path: String): MaterialShelf {
        val source = folderPath(path)
        if (source.isEmpty()) return shelf
        val parent = parent(source)
        fun lifted(folder: String) = when {
            folder == source -> parent
            folder.startsWith(source + SEPARATOR) -> folderPath(listOf(parent, folder.removePrefix(source + SEPARATOR)).filter(String::isNotEmpty).joinToString(SEPARATOR))
            else -> folder
        }
        return MaterialShelf(shelf.materials.map { it.copy(folder = lifted(it.folder)) }, shelf.folders.map(::lifted).filter(String::isNotEmpty).distinct())
    }
}

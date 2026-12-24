package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.model.ImportedBrush
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * One category of the brush tree: a name, its brushes by id in the order the panel shows them, and
 * its sub-categories. A brush may sit in several categories; taking it out of one never deletes it.
 */
@Serializable
data class BrushCategory(
    val id: String,
    val name: String,
    val brushIds: List<String> = emptyList(),
    val children: List<BrushCategory> = emptyList(),
    /** Its sub-categories and brushes are folded under its header. */
    val collapsed: Boolean = false,
)

/** One tile: a brush as it sits in one category. */
data class BrushPlace(val categoryId: String, val brushId: String)

/** A category as a brush pack keeps it: its name, its brushes (by id here, by file in the pack) and its sub-categories. */
@Serializable
data class BrushPackNode(val name: String, val brushes: List<String> = emptyList(), val children: List<BrushPackNode> = emptyList())

/**
 * The brushes panel's one tree. The top-level categories are its tabs: Basic first, then the user's
 * own, then My brushes last. Every category holds brushes and sub-categories, at most [MAX_DEPTH]
 * levels below the top. [open] is the category the user is on: imports land there. [known] lists the
 * brushes already filed once, so a brush the user took out of every category is not filed again.
 */
@Serializable
data class BrushTree(
    val tops: List<BrushCategory> = emptyList(),
    val open: String? = null,
    val known: List<String> = emptyList(),
    /** Factory additions already handed out, so a deleted one stays deleted. */
    val added: List<String> = emptyList(),
    val schema: Int = SCHEMA,
) {
    // ---- Reading ----

    fun find(id: String?): BrushCategory? = id?.let { wanted -> all().firstOrNull { it.id == wanted } }

    /** Every category, depth first in the order the panel shows them. */
    fun all(): Sequence<BrushCategory> = sequence {
        suspend fun SequenceScope<BrushCategory>.walk(category: BrushCategory) { yield(category); category.children.forEach { walk(it) } }
        tops.forEach { walk(it) }
    }

    /** The categories from the top down to [id]; empty when there is no such category. */
    fun path(id: String): List<BrushCategory> {
        fun search(chain: List<BrushCategory>, category: BrushCategory): List<BrushCategory>? {
            val here = chain + category
            if (category.id == id) return here
            return category.children.firstNotNullOfOrNull { search(here, it) }
        }
        return tops.firstNotNullOfOrNull { search(emptyList(), it) }.orEmpty()
    }

    /** 0 for a tab, 1 for its sub-categories and so on; -1 when there is no such category. */
    fun depth(id: String): Int = path(id).size - 1

    fun parentId(id: String): String? = path(id).let { it.getOrNull(it.size - 2)?.id }

    /** How many levels of sub-categories sit below [category]. */
    fun height(category: BrushCategory): Int = category.children.maxOfOrNull { height(it) + 1 } ?: 0

    /** The category the user is on, or the first tab. */
    val openCategory: BrushCategory? get() = find(open) ?: tops.firstOrNull()

    /** The tab holding the category the user is on. */
    val openTop: BrushCategory? get() = openCategory?.let { path(it.id).firstOrNull() }

    /** The first category, in panel order, holding [brushId] (or the in-place edit of it). */
    fun locate(brushId: String): String? {
        val id = BrushInPlaceEdit.visibleId(brushId)
        return all().firstOrNull { id in it.brushIds }?.id
    }

    fun allBrushIds(): Set<String> = all().flatMapTo(mutableSetOf()) { it.brushIds.asSequence() }

    /**
     * The brushes of [categoryId] that exist, in order; ids of deleted brushes are skipped. A category
     * keeps a factory brush by its own id, and shows the in-place edit of it while there is one.
     */
    fun brushes(categoryId: String, library: Map<String, ImportedBrush>): List<ImportedBrush> =
        find(categoryId)?.brushIds.orEmpty().mapNotNull { id -> library[BrushInPlaceEdit.recordId(id)] ?: library[id]?.takeUnless { it.hidden } }

    /** The pack of [categoryId]: its name, brushes and sub-categories, with brush ids. */
    fun packOf(categoryId: String): BrushPackNode? {
        fun node(category: BrushCategory): BrushPackNode = BrushPackNode(category.name, category.brushIds, category.children.map(::node))
        return find(categoryId)?.let(::node)
    }

    // ---- Categories ----

    /** Shows [id]: its tab opens and every category above it unfolds. */
    fun select(id: String): BrushTree {
        val chain = path(id).ifEmpty { return this }
        val above = chain.dropLast(1).mapTo(mutableSetOf()) { it.id }
        return mapCategories { if (it.id in above && it.collapsed) it.copy(collapsed = false) else it }.copy(open = id)
    }

    /**
     * A new category named [name] inside [parentId], or a new tab before My brushes when [parentId]
     * is null; after the others or at position [at]. Refused below [MAX_DEPTH].
     */
    fun addCategory(parentId: String?, name: String, id: String = newId(), at: Int? = null): BrushTree {
        val category = BrushCategory(id, cleanName(name).ifEmpty { return this })
        if (find(id) != null || count() >= MAX_CATEGORIES) return this
        if (parentId == null) {
            val mine = tops.indexOfFirst { it.id == MINE }.let { if (it < 0) tops.size else it }
            val first = if (tops.firstOrNull()?.id == BASIC) 1 else 0
            val index = (at?.plus(first) ?: mine).coerceIn(first, mine)
            return copy(tops = tops.toMutableList().apply { add(index, category) })
        }
        if (depth(parentId).let { it < 0 || it + 1 > MAX_DEPTH }) return this
        return mapCategory(parentId) { parent ->
            parent.copy(children = parent.children.toMutableList().apply { add((at ?: size).coerceIn(0, size), category) })
        }
    }

    fun rename(id: String, name: String): BrushTree {
        val trimmed = cleanName(name).ifEmpty { return this }
        return mapCategory(id) { it.copy(name = trimmed) }
    }

    fun setCollapsed(id: String, collapsed: Boolean): BrushTree = mapCategory(id) { it.copy(collapsed = collapsed) }

    /** The brushes in [id] and its sub-categories that sit in no category outside it, in panel order. */
    fun brushesOnlyIn(id: String): List<String> {
        val inside = find(id)?.let(::subtree) ?: return emptyList()
        val insideIds = inside.mapTo(mutableSetOf()) { it.id }
        val elsewhere = all().filter { it.id !in insideIds }.flatMapTo(mutableSetOf()) { it.brushIds.asSequence() }
        return inside.flatMap { it.brushIds }.distinct().filter { it !in elsewhere }
    }

    /**
     * Deletes [id] with its sub-categories; Basic and My brushes stay. Their brushes stay in the
     * library: those of them that [rehome] accepts and that sit in no other category go to My brushes.
     */
    fun delete(id: String, rehome: (String) -> Boolean = { true }): BrushTree {
        if (id == BASIC || id == MINE) return this
        val removed = find(id) ?: return this
        val goneIds = subtree(removed).mapTo(mutableSetOf()) { it.id }
        val trimmed = copy(tops = tops.filter { it.id != id }.map { it.without(goneIds) })
        val orphans = brushesOnlyIn(id).filter(rehome)
        val next = if (orphans.isEmpty()) trimmed else trimmed.ensureTops().addBrushes(MINE, orphans)
        val shown = if (open in goneIds) parentId(id) ?: tops.firstOrNull()?.id else open
        return next.copy(open = shown)
    }

    /**
     * Moves [id] into [newParentId] (a tab when null) at position [index] among its new siblings.
     * Refused for Basic and My brushes, into itself, and when it would reach below [MAX_DEPTH].
     */
    fun move(id: String, newParentId: String?, index: Int): BrushTree {
        if (id == BASIC || id == MINE) return this
        val moving = find(id) ?: return this
        if (newParentId != null) {
            if (path(newParentId).any { it.id == id }) return this
            val depth = depth(newParentId).takeIf { it >= 0 } ?: return this
            if (depth + 1 + height(moving) > MAX_DEPTH) return this
        } else if (height(moving) > MAX_DEPTH) return this
        val goneIds = setOf(id)
        val without = copy(tops = tops.filter { it.id != id }.map { it.without(goneIds) })
        return if (newParentId == null) {
            val mine = without.tops.indexOfFirst { it.id == MINE }.let { if (it < 0) without.tops.size else it }
            val first = if (without.tops.firstOrNull()?.id == BASIC) 1 else 0
            without.copy(tops = without.tops.toMutableList().apply { add(index.coerceIn(first, mine), moving) })
        } else without.mapCategory(newParentId) { parent ->
            parent.copy(children = parent.children.toMutableList().apply { add(index.coerceIn(0, size), moving) })
        }
    }

    // ---- Brushes ----

    /** Puts [brushIds] into [categoryId], after the others or before position [at]; one already there moves. */
    fun addBrushes(categoryId: String, brushIds: List<String>, at: Int? = null): BrushTree {
        val ids = brushIds.filter(String::isNotBlank).map(BrushInPlaceEdit::visibleId).distinct().ifEmpty { return this }
        return mapCategory(categoryId) { category ->
            val rest = category.brushIds.filterNot { it in ids }
            val index = (at ?: rest.size).coerceIn(0, rest.size)
            category.copy(brushIds = (rest.take(index) + ids + rest.drop(index)).take(MAX_BRUSHES))
        }.copy(known = (known + ids).distinct())
    }

    fun removeBrushes(places: Collection<BrushPlace>): BrushTree {
        val byCategory = places.groupBy({ it.categoryId }, { BrushInPlaceEdit.visibleId(it.brushId) })
        if (byCategory.isEmpty()) return this
        return mapCategories { category -> byCategory[category.id]?.let { gone -> category.copy(brushIds = category.brushIds - gone.toSet()) } ?: category }
    }

    /** Moves the tiles in [places] into [categoryId] (before position [at]), out of where they were. */
    fun moveBrushes(places: Collection<BrushPlace>, categoryId: String, at: Int? = null): BrushTree {
        if (find(categoryId) == null) return this
        return removeBrushes(places.filter { it.categoryId != categoryId }).addBrushes(categoryId, places.map { it.brushId }, at)
    }

    /** Puts the brushes of [places] into [categoryId] as well, leaving them where they were. */
    fun copyBrushes(places: Collection<BrushPlace>, categoryId: String): BrushTree =
        if (find(categoryId) == null) this else addBrushes(categoryId, places.map { it.brushId })

    /** A new category named [name] inside [parentId] (a tab when null), holding the brushes of [places] moved there. */
    fun newCategoryFrom(places: Collection<BrushPlace>, parentId: String?, name: String, id: String = newId()): BrushTree {
        val made = addCategory(parentId, name, id)
        return if (made === this) this else made.moveBrushes(places, id).select(id)
    }

    /** Moves a tile within [categoryId] from position [from] to position [to]. */
    fun moveBrushWithin(categoryId: String, from: Int, to: Int): BrushTree = mapCategory(categoryId) { category ->
        if (from !in category.brushIds.indices || to !in category.brushIds.indices || from == to) category
        else category.copy(brushIds = category.brushIds.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Replaces [old] by [new] wherever it sits, as duplicating or resetting a brush does. */
    fun replaceBrush(old: String, new: String): BrushTree =
        mapCategories { category -> category.copy(brushIds = category.brushIds.map { if (it == old) new else it }.distinct()) }
            .copy(known = (known + new).distinct())

    /** Takes [brushId] out of every category, after the brush itself was deleted. */
    fun forget(brushId: String): BrushTree {
        val id = BrushInPlaceEdit.visibleId(brushId)
        return mapCategories { it.copy(brushIds = it.brushIds - id) }
    }

    /**
     * Files brushes into [parentId] by path: each entry's segments name the sub-categories below
     * [parentId] it goes into (none: [parentId] itself), and [folders] are made first, in their order,
     * even when empty. A sub-category of the same name is reused. Paths deeper than [MAX_DEPTH] are cut
     * at the deepest level allowed and their brushes land there; the second value says whether that
     * happened. [idFor] names a new sub-category from its parent and its name.
     */
    fun place(
        parentId: String,
        entries: List<Pair<List<String>, String>>,
        folders: List<List<String>> = emptyList(),
        idFor: (String, String) -> String = { _, _ -> newId() },
    ): Pair<BrushTree, Boolean> {
        val base = depth(parentId).takeIf { it >= 0 } ?: return this to false
        val room = MAX_DEPTH - base
        var tree = this
        var flattened = false
        fun ensure(segments: List<String>): String {
            val cleaned = segments.map(::cleanName).filter(String::isNotEmpty)
            if (cleaned.size > room) flattened = true
            var at = parentId
            for (name in cleaned.take(room)) {
                val existing = tree.find(at)?.children?.firstOrNull { it.name.equals(name, ignoreCase = true) }
                at = existing?.id ?: idFor(at, name).let { id ->
                    val unique = if (tree.find(id) == null) id else newId()
                    val grown = tree.addCategory(at, name, unique)
                    if (grown === tree) return at
                    tree = grown; unique
                }
            }
            return at
        }
        folders.forEach { ensure(it) }
        entries.groupBy({ ensure(it.first) }, { it.second }).forEach { (category, ids) -> tree = tree.addBrushes(category, ids) }
        return tree.copy(known = (tree.known + entries.map { BrushInPlaceEdit.visibleId(it.second) }).distinct()) to flattened
    }

    /**
     * Files the brushes of a named group, so importing it again after it grew adds to it: into the
     * category of that name, [parentId] itself, one inside it or one anywhere else that holds no
     * factory brushes, and into a new one in [parentId] when there is none. Otherwise as [place].
     */
    fun placeGroup(parentId: String, entries: List<Pair<List<String>, String>>): Pair<BrushTree, Boolean> {
        var tree = this
        var flattened = false
        entries.groupBy { it.first.firstOrNull().orEmpty() }.forEach { (group, members) ->
            val name = cleanName(group)
            val here = tree.find(parentId)
            val existing = (listOfNotNull(here) + here?.children.orEmpty() + tree.all().filter { it.brushIds.none { id -> id.startsWith("system-") } }).firstOrNull { it.name.equals(name, ignoreCase = true) }
            val (placed, cut) = if (existing == null) tree.place(parentId, members) else tree.place(existing.id, members.map { it.first.drop(1) to it.second })
            tree = placed; flattened = flattened || cut
        }
        return tree to flattened
    }

    /** Recreates [pack] as a sub-category of [parentId], its sub-categories below it, cut at [MAX_DEPTH]. */
    fun placePack(parentId: String, pack: BrushPackNode, idFor: (String, String) -> String = { _, _ -> newId() }): Pair<BrushTree, Boolean> {
        val entries = mutableListOf<Pair<List<String>, String>>()
        val folders = mutableListOf<List<String>>()
        fun walk(node: BrushPackNode, path: List<String>) {
            val here = path + node.name
            folders += here
            node.brushes.forEach { entries += here to it }
            node.children.forEach { walk(it, here) }
        }
        walk(pack, emptyList())
        return place(parentId, entries, folders, idFor)
    }

    /**
     * Imported brushes never filed before go into My brushes by their group path, as a library and
     * its groups; the tree is unchanged when there are none.
     */
    fun withUnfiled(imported: List<ImportedBrush>): BrushTree {
        val seen = known.toSet()
        val fresh = imported.filterNot { it.hidden || BrushInPlaceEdit.visibleId(it.id) in seen }.ifEmpty { return this }
        return ensureTops().place(MINE, fresh.map { groupSegments(it.groupName) to it.id }, idFor = ::pathId).first
    }

    /** Basic first and My brushes last, made when missing. */
    fun ensureTops(names: BrushTreeNames? = null): BrushTree {
        val basic = tops.firstOrNull { it.id == BASIC } ?: BrushCategory(BASIC, names?.basic ?: "Basic")
        val mine = tops.firstOrNull { it.id == MINE } ?: BrushCategory(MINE, names?.mine ?: "My brushes")
        val middle = tops.filter { it.id != BASIC && it.id != MINE }
        val next = listOf(basic) + middle + mine
        return if (next == tops) this else copy(tops = next)
    }

    private fun count(): Int = all().count()

    private fun subtree(category: BrushCategory): List<BrushCategory> = listOf(category) + category.children.flatMap(::subtree)

    private fun BrushCategory.without(ids: Set<String>): BrushCategory =
        copy(children = children.filter { it.id !in ids }.map { it.without(ids) })

    private fun mapCategories(transform: (BrushCategory) -> BrushCategory): BrushTree {
        fun walk(category: BrushCategory): BrushCategory = transform(category).let { it.copy(children = it.children.map(::walk)) }
        return copy(tops = tops.map(::walk))
    }

    private fun mapCategory(id: String, transform: (BrushCategory) -> BrushCategory): BrushTree {
        if (find(id) == null) return this
        return mapCategories { if (it.id == id) transform(it) else it }
    }

    companion object {
        /** 2: Basic has a sub-category for each kind of brush. */
        const val SCHEMA = 3
        /** Sub-categories reach at most this many levels below the tabs. */
        const val MAX_DEPTH = 5
        const val MAX_NAME = 40
        const val MAX_CATEGORIES = 2_000
        const val MAX_BRUSHES = 5_000
        const val BASIC = "basic"
        const val MINE = "mine"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun encode(tree: BrushTree): String = json.encodeToString(serializer(), tree)

        /** Null when nothing was saved yet or the text is damaged: the caller migrates the old pages. */
        fun decode(text: String?): BrushTree? = text?.takeIf(String::isNotBlank)
            ?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
            ?.takeIf { it.tops.isNotEmpty() }

        fun newId(): String = UUID.randomUUID().toString()

        /** A sub-category made from a path keeps the same id however often it is made: its parent's id and its name. */
        fun pathId(parentId: String, name: String): String = "$parentId/${name.lowercase()}"

        fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)

        /** A brush's stored group as path segments: "Library/Inks" is the Inks group of the Library library. */
        fun groupSegments(groupName: String): List<String> =
            app.inkloom.importer.BrushGroupOperations.normalize(groupName).split('/').filter(String::isNotBlank)
    }
}

/** The names the factory categories get, in the user's language. */
data class BrushTreeNames(
    val basic: String,
    val mine: String,
    val everyday: String,
    val mixing: String,
    val binary: String,
    val more: String,
    /** The name of one of Basic's kinds ("pencil", "blur" …) in the user's language. */
    val kind: (String) -> String = { it },
    /** A factory brush group's name ("Pencil", "Erasers" …) in the user's language. */
    val factoryGroup: (String) -> String = { it },
)

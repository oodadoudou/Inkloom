package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog

/**
 * The first brush tree, from what the library held before it: the brush pages of 1.1.0, or nothing
 * but the brushes' own groups (1.0.2). It only reads the old pages and groups and never changes or
 * deletes them, and the same library always gives the same tree, so it can run again without harm.
 *
 * - Basic holds one sub-category per kind of brush (pencil, airbrush … binary) with the everyday
 *   set in them, then any factory page the user had changed, then every factory group under More.
 *   A factory page left as it came adds nothing: its brushes are all under More.
 * - The pages the user made become tabs of their own, in their order.
 * - Each imported library becomes a sub-category of My brushes, holding its groups (and deeper
 *   folders) as sub-categories in their original order. Brushes with no group sit in My brushes.
 */
object BrushTreeMigration {
    private enum class PageKind { EVERYDAY, MIXING, BINARY, MINE, USER }

    // 1.1.0 named its first pages in the language of the day; both names count as the factory page.
    private val everydayNames = setOf("basic", "基本")
    private val mixingNames = setOf("paint mixing", "颜料混合")
    private val binaryNames = setOf("binary", "二值")
    private val mineNames = setOf("my brushes", "我的笔刷")

    /** Basic's kinds, in order, each with the factory brushes it starts with. */
    val KINDS: List<Pair<String, List<String>>> = listOf(
        "pencil" to listOf("system-everyday-pencil"),
        "airbrush" to listOf("system-everyday-airbrush"),
        "brush" to listOf("system-everyday-brush"),
        "watercolor" to listOf("system-everyday-watercolor"),
        "marker" to listOf("system-everyday-marker"),
        "eraser" to listOf("system-everyday-eraser"),
        "blur" to listOf("system-everyday-blur", "system-everyday-smudge"),
        "effect" to listOf("system-everyday-effect"),
        "scatter" to listOf("system-everyday-scatter"),
        "ball-pen" to listOf("system-everyday-ball-pen"),
        "pixel-pen" to listOf("system-everyday-pixel-pen"),
        "binary" to BrushPages.BINARY_IDS,
    )

    /** The kinds each schema brought; a tree saved since an earlier one keeps those of its own time as the user left them. */
    private val kindsSince = mapOf("ball-pen" to 3, "pixel-pen" to 3)

    fun kindId(kind: String) = "${BrushTree.BASIC}/kind-$kind"

    /**
     * A tree saved before Basic had its kinds gets them at the top of Basic, those it lacks only;
     * nothing else changes. [shown] are the factory brush ids the library shows.
     */
    fun upgrade(tree: BrushTree, names: BrushTreeNames, shown: Set<String>): BrushTree {
        if (tree.schema >= BrushTree.SCHEMA) return tree
        var next = tree.ensureTops(names)
        var at = 0
        KINDS.forEach { (kind, ids) ->
            val id = kindId(kind)
            if (tree.schema < (kindsSince[kind] ?: 2) && next.find(id) == null) next = next.addCategory(BrushTree.BASIC, names.kind(kind), id, at).addBrushes(id, ids.filter { it in shown })
            at++
        }
        return next.copy(schema = BrushTree.SCHEMA)
    }

    /**
     * A tree that holds none of the factory brushes [shown] (damaged, or emptied by a fault) gets
     * Basic's kinds back with their brushes on the next launch; any other tree is left as it is.
     */
    fun repair(tree: BrushTree, names: BrushTreeNames, shown: Set<String>): BrushTree {
        if (shown.isEmpty() || tree.allBrushIds().any { it in shown }) return tree
        var next = upgrade(tree.copy(schema = 1), names, shown)
        KINDS.forEach { (kind, ids) ->
            val id = kindId(kind)
            if (next.find(id)?.brushIds?.isEmpty() == true) next = next.addBrushes(id, ids.filter { it in shown })
        }
        return next.copy(schema = BrushTree.SCHEMA)
    }

    /**
     * @param pagesText the 1.1.0 brush pages as saved, blank when there were none.
     * @param system the factory brushes the library shows.
     * @param imported the user's usable imported brushes, in their display order.
     * @param registeredGroups the groups the user made, empty ones included.
     * @param factoryGroups the factory groups in the order the library listed them.
     */
    fun build(
        pagesText: String?,
        system: List<ImportedBrush>,
        imported: List<ImportedBrush>,
        registeredGroups: List<String>,
        names: BrushTreeNames,
        factoryGroups: List<String>,
    ): BrushTree {
        val visibleSystem = system.filterNot { it.hidden }
        val importedIds = imported.filterNot { it.hidden }.mapTo(mutableSetOf()) { BrushInPlaceEdit.visibleId(it.id) }
        val saved = BrushPages.decode(pagesText)
        val pages = saved?.pages ?: BrushPages.initial(visibleSystem, emptyList(),
            BrushPageNames(names.everyday, names.mixing, names.mine, names.binary)).pages
        fun kind(page: BrushPage) = when (page.name.trim().lowercase()) {
            in everydayNames -> PageKind.EVERYDAY
            in mixingNames -> PageKind.MIXING
            in binaryNames -> PageKind.BINARY
            in mineNames -> PageKind.MINE
            else -> PageKind.USER
        }
        var tree = BrushTree(listOf(BrushCategory(BrushTree.BASIC, names.basic), BrushCategory(BrushTree.MINE, names.mine)))
        val pageCategory = mutableMapOf<Int, String>()

        // Basic: a sub-category for each kind, the factory pages the user changed, then every factory group under More.
        val shownIds = visibleSystem.mapTo(mutableSetOf()) { it.id }
        KINDS.forEach { (kind, ids) ->
            tree = tree.addCategory(BrushTree.BASIC, names.kind(kind), kindId(kind)).addBrushes(kindId(kind), ids.filter { it in shownIds })
        }
        val untouched = BrushPages.initial(visibleSystem, emptyList(), BrushPageNames(names.everyday, names.mixing, names.mine, names.binary)).pages
        fun asItCame(page: BrushPage) = untouched.any { kind(it) == kind(page) && it.brushIds.toSet() == page.brushIds.toSet() }
        pages.forEachIndexed { index, page ->
            val pageKind = kind(page)
            if (pageKind !in setOf(PageKind.EVERYDAY, PageKind.MIXING, PageKind.BINARY)) return@forEachIndexed
            if (asItCame(page) || page.brushIds.isEmpty()) {
                pageCategory[index] = if (pageKind == PageKind.BINARY) kindId("binary") else kindId("pencil")
                return@forEachIndexed
            }
            val id = "${BrushTree.BASIC}/page-$index"
            tree = tree.addCategory(BrushTree.BASIC, page.name, id).addBrushes(id, page.brushIds)
            pageCategory[index] = id
        }
        val groups = (factoryGroups + visibleSystem.map { it.groupName }).filter(String::isNotBlank)
            .filterNot { it.equals(SystemBrushCatalog.EVERYDAY_GROUP, ignoreCase = true) }.distinctBy(String::lowercase)
        val more = "${BrushTree.BASIC}/more"
        val inGroups = groups.map { group -> group to visibleSystem.filter { it.groupName.equals(group, ignoreCase = true) }.map { it.id } }
            .filter { it.second.isNotEmpty() }
        if (inGroups.isNotEmpty()) {
            tree = tree.addCategory(BrushTree.BASIC, names.more, more)
            inGroups.forEach { (group, ids) ->
                val id = BrushTree.pathId(more, group)
                tree = tree.addCategory(more, names.factoryGroup(group), id).addBrushes(id, ids)
            }
        }

        // The user's own pages: tabs between Basic and My brushes.
        pages.forEachIndexed { index, page ->
            if (kind(page) != PageKind.USER) return@forEachIndexed
            val id = "top/page-$index"
            tree = tree.addCategory(null, page.name, id).addBrushes(id, page.brushIds)
            pageCategory[index] = id
        }

        // My brushes: what the user put on it besides imported brushes, then each library with its groups.
        pages.forEachIndexed { index, page ->
            if (kind(page) != PageKind.MINE) return@forEachIndexed
            tree = tree.addBrushes(BrushTree.MINE, page.brushIds.filterNot { BrushInPlaceEdit.visibleId(it) in importedIds })
            pageCategory.putIfAbsent(index, BrushTree.MINE)
        }
        val usable = imported.filterNot { it.hidden }
        val folders = BrushGroupOperations.treePaths(usable, registeredGroups).map(BrushTree::groupSegments)
        tree = tree.place(BrushTree.MINE, usable.map { BrushTree.groupSegments(it.groupName) to it.id }, folders, BrushTree::pathId).first

        // With no page saved as shown, the panel opens on Basic's first kind, or on My brushes for a library of the user's own.
        val shown = saved?.let { pageCategory[it.currentIndex] } ?: if (importedIds.isEmpty()) kindId(KINDS.first().first) else BrushTree.MINE
        return tree.copy(known = (tree.allBrushIds() + importedIds).sorted(), open = shown)
    }
}

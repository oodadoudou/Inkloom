package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.model.ImportedBrush

/**
 * The first brush tree, from what the library held before it: the brush pages of 1.1.0, or nothing
 * but the brushes' own groups (1.0.2). It only reads the old pages and groups and never changes or
 * deletes them, and the same library always gives the same tree, so it can run again without harm.
 *
 * - The factory pages (Basic, the paint mixing set, Binary) become sub-categories of Basic, with
 *   every factory group after them under Basic › More.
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

        // Basic: the factory pages as they were arranged, then every factory group under More.
        pages.forEachIndexed { index, page ->
            if (kind(page) !in setOf(PageKind.EVERYDAY, PageKind.MIXING, PageKind.BINARY)) return@forEachIndexed
            val id = "${BrushTree.BASIC}/page-$index"
            tree = tree.addCategory(BrushTree.BASIC, page.name, id).addBrushes(id, page.brushIds)
            pageCategory[index] = id
        }
        val groups = (factoryGroups + visibleSystem.map { it.groupName }).filter(String::isNotBlank).distinctBy(String::lowercase)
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

        val shown = saved?.let { pageCategory[it.currentIndex] }
        return tree.copy(known = (tree.allBrushIds() + importedIds).sorted(), open = shown ?: BrushTree.MINE)
    }
}

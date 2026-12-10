package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One page of the brush tiles: a name and its brushes, in the order the tiles show them. */
@Serializable
data class BrushPage(val name: String, val brushIds: List<String> = emptyList())

/** The names of the first pages, in the user's language. */
data class BrushPageNames(val basic: String, val mixing: String, val mine: String, val binary: String)

/**
 * The brush tiles' pages, as the user arranges them: each page holds brushes from the library by id.
 * A brush may sit on several pages; taking it off a page never deletes it. [current] is the page shown.
 * [added] names the factory pages already handed out, so a page that came later reaches saved pages once
 * and stays away after the user deletes it.
 */
@Serializable
data class BrushPages(val pages: List<BrushPage> = emptyList(), val current: Int = 0, val added: List<String> = emptyList()) {
    val currentIndex: Int get() = current.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
    val currentPage: BrushPage? get() = pages.getOrNull(currentIndex)

    fun select(index: Int): BrushPages = if (index in pages.indices) copy(current = index) else this

    /** A new empty page after the others, shown at once. A blank name gets a numbered one. */
    fun addPage(name: String): BrushPages {
        val next = pages + BrushPage(name.trim().take(MAX_NAME).ifEmpty { "${pages.size + 1}" })
        return copy(pages = next.takeLast(MAX_PAGES), current = (next.size - 1).coerceAtMost(MAX_PAGES - 1))
    }

    fun renamePage(index: Int, name: String): BrushPages {
        val trimmed = name.trim().take(MAX_NAME)
        if (index !in pages.indices || trimmed.isEmpty()) return this
        return copy(pages = pages.mapIndexed { i, page -> if (i == index) page.copy(name = trimmed) else page })
    }

    /** A copy of the page right after it, with the same brushes, shown at once. */
    fun duplicatePage(index: Int, name: String): BrushPages {
        val page = pages.getOrNull(index) ?: return this
        if (pages.size >= MAX_PAGES) return this
        val next = pages.toMutableList().apply { add(index + 1, page.copy(name = name.trim().take(MAX_NAME).ifEmpty { page.name })) }
        return copy(pages = next, current = index + 1)
    }

    /** Removes the page; its brushes stay in the library. The last page cannot be removed. */
    fun deletePage(index: Int): BrushPages {
        if (index !in pages.indices || pages.size <= 1) return this
        val next = pages.filterIndexed { i, _ -> i != index }
        val shown = when {
            currentIndex > index -> currentIndex - 1
            currentIndex == index -> index.coerceAtMost(next.size - 1)
            else -> currentIndex
        }
        return copy(pages = next, current = shown)
    }

    /** Moves the page from [from] to [to]; the page shown stays the same page. */
    fun movePage(from: Int, to: Int): BrushPages {
        if (from !in pages.indices || to !in pages.indices || from == to) return this
        val shownPage = pages[currentIndex]
        val next = pages.toMutableList().apply { add(to, removeAt(from)) }
        return copy(pages = next, current = next.indexOf(shownPage).coerceAtLeast(0))
    }

    /** Puts [brushId] on page [index], after the others or before position [at]; a brush already there moves. */
    fun addBrush(index: Int, brushId: String, at: Int? = null): BrushPages {
        val page = pages.getOrNull(index) ?: return this
        if (brushId.isBlank()) return this
        val id = BrushInPlaceEdit.visibleId(brushId)
        val ids = page.brushIds.filterNot { it == id }.toMutableList()
        if (ids.size >= MAX_BRUSHES) return this
        ids.add((at ?: ids.size).coerceIn(0, ids.size), id)
        return replace(index, page.copy(brushIds = ids))
    }

    /** Puts several brushes after the others on page [index], as an import does. */
    fun addBrushes(index: Int, brushIds: List<String>): BrushPages =
        brushIds.fold(this) { pages, id -> pages.addBrush(index, id) }

    fun removeBrush(index: Int, brushId: String): BrushPages {
        val page = pages.getOrNull(index) ?: return this
        return replace(index, page.copy(brushIds = page.brushIds - BrushInPlaceEdit.visibleId(brushId)))
    }

    /** Moves a tile within page [index] from position [from] to position [to]. */
    fun moveBrush(index: Int, from: Int, to: Int): BrushPages {
        val page = pages.getOrNull(index) ?: return this
        if (from !in page.brushIds.indices || to !in page.brushIds.indices || from == to) return this
        val ids = page.brushIds.toMutableList().apply { add(to, removeAt(from)) }
        return replace(index, page.copy(brushIds = ids))
    }

    /** Moves [brushId] from page [from] to the end of page [to]. */
    fun moveBrushToPage(brushId: String, from: Int, to: Int): BrushPages {
        if (from == to || from !in pages.indices || to !in pages.indices) return this
        val moved = addBrush(to, brushId)
        return if (moved === this) this else moved.removeBrush(from, brushId)
    }

    /** Replaces [old] by [new] where it appears, as duplicating or resetting a brush does. */
    fun replaceBrush(old: String, new: String): BrushPages =
        copy(pages = pages.map { page -> page.copy(brushIds = page.brushIds.map { if (it == old) new else it }.distinct()) })

    /** Takes [brushId] off every page, after the brush itself was deleted. */
    fun forget(brushId: String): BrushPages = copy(pages = pages.map { it.copy(brushIds = it.brushIds - BrushInPlaceEdit.visibleId(brushId)) })

    /**
     * The brushes of page [index] that exist, in order; ids of deleted brushes are skipped. A page keeps
     * a factory brush by its own id, and shows the in-place edit of it while there is one.
     */
    fun brushes(index: Int, library: Map<String, ImportedBrush>): List<ImportedBrush> =
        pages.getOrNull(index)?.brushIds.orEmpty().mapNotNull { id -> library[BrushInPlaceEdit.recordId(id)] ?: library[id]?.takeUnless { it.hidden } }

    /**
     * Pages added to the factory set after these pages were first made, after the user's own; the page
     * shown stays the same. Brushes missing from [system] are left out, and a page with none is not added.
     */
    fun withNewPages(system: List<ImportedBrush>, names: BrushPageNames): BrushPages {
        if (BINARY_PAGE in added) return this
        val ids = system.filterNot { it.hidden }.map { it.id }.toSet()
        val page = BrushPage(names.binary, BINARY_IDS.filter { it in ids })
        if (page.brushIds.isEmpty() || pages.size >= MAX_PAGES) return copy(added = added + BINARY_PAGE)
        return copy(pages = pages + page, added = added + BINARY_PAGE)
    }

    private fun replace(index: Int, page: BrushPage) = copy(pages = pages.mapIndexed { i, old -> if (i == index) page else old })

    companion object {
        const val MAX_PAGES = 30
        const val MAX_BRUSHES = 500
        const val MAX_NAME = 24
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(pages: BrushPages): String = json.encodeToString(serializer(), pages)

        /** Null when nothing was saved yet or the text is damaged: the caller builds [initial] pages. */
        fun decode(text: String?): BrushPages? = text?.takeIf(String::isNotBlank)
            ?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
            ?.takeIf { it.pages.isNotEmpty() }

        /** The everyday brushes of the Basic page, by id, in tile order. */
        val BASIC_IDS = listOf(
            "system-hb-pencil", "system-soft-airbrush", "system-painting-pen", "system-watercolor",
            "system-marker", "system-g-pen", "system-hard-eraser", "system-soft-eraser", "system-blend-blur",
        )

        /** The binary page: the pen and eraser that leave no soft edge. */
        val BINARY_IDS = listOf(SystemBrushCatalog.BINARY_PEN_ID, SystemBrushCatalog.BINARY_ERASER_ID)
        private const val BINARY_PAGE = "binary"

        /**
         * The first pages, from the library as it is: Basic (the everyday brushes), Paint mixing (the
         * paint-blend set), Binary (the pen and eraser with no soft edge) and, when there are imported
         * brushes, My brushes.
         */
        fun initial(system: List<ImportedBrush>, imported: List<ImportedBrush>, names: BrushPageNames): BrushPages {
            val systemIds = system.filterNot { it.hidden }.map { it.id }.toSet()
            val basic = BrushPage(names.basic, BASIC_IDS.filter { it in systemIds })
            val blend = BrushPage(names.mixing, system.filter { !it.hidden && it.groupName.equals(SystemBrushCatalog.PAINT_BLEND_GROUP, ignoreCase = true) }.map { it.id })
            val mine = imported.filterNot { it.hidden }.map { it.id }.distinct().take(MAX_BRUSHES)
            val binary = BrushPage(names.binary, BINARY_IDS.filter { it in systemIds })
            return BrushPages(listOfNotNull(basic, blend.takeIf { it.brushIds.isNotEmpty() }, binary.takeIf { it.brushIds.isNotEmpty() },
                mine.takeIf { it.isNotEmpty() }?.let { BrushPage(names.mine, it) }), added = listOf(BINARY_PAGE))
        }
    }
}

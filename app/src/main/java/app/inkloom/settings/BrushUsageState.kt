package app.inkloom.settings

import kotlinx.serialization.Serializable

@Serializable
data class BrushLibraryScrollPosition(val index: Int = 0, val offset: Int = 0)

/** Library references only: using, pinning or clearing a brush never changes its preset. */
@Serializable
data class BrushUsageState(
    val recentIds: List<String> = emptyList(),
    val pinnedIds: List<String> = emptyList(),
    val category: String? = null,
    val categoryPins: Map<String, List<String>> = emptyMap(),
    val lastPaintBrushId: String? = null,
    val lastEraserBrushId: String? = null,
    val eraserUsesPaintTip: Boolean = false,
    val lastSmudgeBrushId: String? = null,
    val smudgeUsesPaintTip: Boolean = false,
    val scrollPositions: Map<String, BrushLibraryScrollPosition> = emptyMap(),
    val categoryScroll: BrushLibraryScrollPosition = BrushLibraryScrollPosition(),
    val lastViewedBrushId: String? = null,
) {
    fun toggleCategoryPin(category: String, id: String): BrushUsageState {
        if (id.isBlank()) return this
        val old = categoryPins[category].orEmpty()
        val updated = if (id in old) old - id else listOf(id) + old
        return copy(categoryPins = if (updated.isEmpty()) categoryPins - category
            else categoryPins + (category to updated))
    }

    fun orderInCategory(category: String, ids: List<String>): List<String> {
        val available = ids.toHashSet()
        val pins = categoryPins[category].orEmpty().filter { it in available }
        val pinned = pins.toHashSet()
        return pins + ids.filterNot { it in pinned }
    }

    fun used(id: String, eraser: Boolean? = null): BrushUsageState {
        if (id.isBlank()) return this
        return copy(
            recentIds = if (id in pinnedIds) recentIds else (listOf(id) + recentIds).distinct().take(RECENT_COUNT),
            lastPaintBrushId = if (eraser == false) id else lastPaintBrushId,
            lastEraserBrushId = if (eraser == true) id else lastEraserBrushId,
            eraserUsesPaintTip = if (eraser == true) false else eraserUsesPaintTip,
        )
    }

    fun borrowPaintTipForEraser(id: String): BrushUsageState = copy(
        lastEraserBrushId = id,
        eraserUsesPaintTip = true,
        recentIds = (listOf(id) + recentIds).distinct().take(RECENT_COUNT),
    )

    fun borrowPaintTipForSmudge(id: String): BrushUsageState = copy(
        lastSmudgeBrushId = id,
        smudgeUsesPaintTip = true,
        recentIds = (listOf(id) + recentIds).distinct().take(RECENT_COUNT),
    )

    fun useSmudgeBrush(id: String): BrushUsageState = used(id).copy(
        lastSmudgeBrushId = id,
        smudgeUsesPaintTip = false,
    )

    fun pin(id: String): BrushUsageState = if (id.isBlank()) this else
        copy(pinnedIds = (listOf(id) + pinnedIds).distinct(), recentIds = recentIds - id)

    fun unpin(id: String): BrushUsageState = copy(pinnedIds = pinnedIds - id).used(id)

    fun clear(id: String): BrushUsageState = copy(pinnedIds = pinnedIds - id, recentIds = recentIds - id)

    /** Every reference to [old] now names [new]: a brush edited or reset in place keeps its recents and pins. */
    fun replacingId(old: String, new: String): BrushUsageState {
        if (old == new || old.isBlank() || new.isBlank()) return this
        fun List<String>.swapped() = map { if (it == old) new else it }.distinct()
        fun String?.swapped() = if (this == old) new else this
        return copy(
            recentIds = recentIds.swapped(),
            pinnedIds = pinnedIds.swapped(),
            categoryPins = categoryPins.mapValues { it.value.swapped() },
            lastPaintBrushId = lastPaintBrushId.swapped(),
            lastEraserBrushId = lastEraserBrushId.swapped(),
            lastSmudgeBrushId = lastSmudgeBrushId.swapped(),
            lastViewedBrushId = lastViewedBrushId.swapped(),
        )
    }

    fun displayedIds(available: Set<String>): List<String> =
        (pinnedIds + recentIds).distinct().filter { it in available }

    companion object {
        const val RECENT_COUNT = 8
        const val RECENT_CATEGORY = "@recent"
    }
}

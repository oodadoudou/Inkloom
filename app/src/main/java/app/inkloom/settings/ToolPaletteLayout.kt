package app.inkloom.settings

import app.inkloom.model.EditorTool

sealed interface ToolPaletteEntry {
    data class Tool(val tool: EditorTool) : ToolPaletteEntry
    /** A drawing tool of its own beside Pen: Pencil, Brush, Airbrush, Decoration ([BrushToolKinds.railKinds]). */
    data class Kind(val kind: BrushToolKind) : ToolPaletteEntry
    /** Zoom, Hand, Rotate or Move layer ([ViewToolKinds.railKinds]). */
    data class View(val kind: ViewToolKind) : ToolPaletteEntry
    data object Separator : ToolPaletteEntry
}

/**
 * Durable CSP-style tool rail order. A separator creates a visual tool group. The Pen, Eraser and
 * Blend (SMUDGE) buttons are tool entries; Pencil, Brush, Airbrush and Decoration are kind entries.
 */
object ToolPaletteLayout {
    /** Kind tokens are prefixed so they never read as an engine tool's name. */
    private const val KIND_PREFIX = "KIND_"
    private const val VIEW_PREFIX = "VIEW_"

    /** Clip Studio Paint's palette: the view tools, selection and eyedropper, the drawing tools, then fill to correct line. */
    val defaultEntries: List<ToolPaletteEntry> = listOf<Any?>(
        ViewToolKind.ZOOM, ViewToolKind.HAND, ViewToolKind.ROTATE, ViewToolKind.MOVE_LAYER,
        null,
        EditorTool.SELECT, EditorTool.EYEDROPPER,
        null,
        EditorTool.PEN, BrushToolKind.PENCIL, BrushToolKind.BRUSH, BrushToolKind.AIRBRUSH, BrushToolKind.DECORATION,
        EditorTool.ERASER, EditorTool.SMUDGE, EditorTool.LIQUIFY,
        null,
        EditorTool.FILL, EditorTool.GRADIENT, EditorTool.SHAPE, EditorTool.FRAME, EditorTool.RULER,
        EditorTool.TEXT, EditorTool.CORRECT_LINE,
        null,
        EditorTool.HIGHLIGHTER, EditorTool.NOTE, EditorTool.LINK, EditorTool.IMAGE, EditorTool.LASER,
    ).map { item ->
        when (item) {
            is EditorTool -> ToolPaletteEntry.Tool(item)
            is BrushToolKind -> ToolPaletteEntry.Kind(item)
            is ViewToolKind -> ToolPaletteEntry.View(item)
            else -> ToolPaletteEntry.Separator
        }
    }

    fun decode(raw: String?): List<ToolPaletteEntry> {
        val tokens = raw.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
        if (tokens.isEmpty()) return defaultEntries
        val parsed = tokens.mapNotNull { token ->
            if (token == "|") ToolPaletteEntry.Separator
            else runCatching { ToolPaletteEntry.Tool(EditorTool.valueOf(token)) }.getOrNull()
                ?: kindToken(token)?.let(ToolPaletteEntry::Kind)
                ?: viewToken(token)?.let(ToolPaletteEntry::View)
        }
        val tools = parsed.filterIsInstance<ToolPaletteEntry.Tool>().map { it.tool }
        if (tools.size != tools.toSet().size) return defaultEntries
        // Tools added in later versions join the end of a customized rail instead of resetting it.
        val missing = EditorTool.entries.filterNot { it in tools }.map(ToolPaletteEntry::Tool)
        return normalize(parsed + missing)
    }

    private fun viewToken(token: String): ViewToolKind? = if (!token.startsWith(VIEW_PREFIX)) null
        else ViewToolKinds.railKinds.firstOrNull { it.name == token.removePrefix(VIEW_PREFIX) }

    private fun kindToken(token: String): BrushToolKind? = if (!token.startsWith(KIND_PREFIX)) null
        else BrushToolKinds.railKinds.firstOrNull { it.name == token.removePrefix(KIND_PREFIX) }

    /**
     * A rail saved before the drawing tools were split: each missing kind goes right after the kind
     * before it, so Pencil, Brush, Airbrush and Decoration follow Pen and nothing else moves.
     */
    private fun withKinds(entries: List<ToolPaletteEntry>): List<ToolPaletteEntry> {
        val output = entries.toMutableList()
        var previous: ToolPaletteEntry = ToolPaletteEntry.Tool(EditorTool.PEN)
        BrushToolKinds.railKinds.forEach { kind ->
            val entry = ToolPaletteEntry.Kind(kind)
            if (entry !in output) output.add(output.indexOf(previous).let { if (it < 0) output.size else it + 1 }, entry)
            previous = entry
        }
        return output
    }

    fun encode(entries: List<ToolPaletteEntry>): String = normalize(entries).joinToString(",") {
        when (it) {
            is ToolPaletteEntry.Tool -> it.tool.name
            is ToolPaletteEntry.Kind -> KIND_PREFIX + it.kind.name
            is ToolPaletteEntry.View -> VIEW_PREFIX + it.kind.name
            ToolPaletteEntry.Separator -> "|"
        }
    }

    fun move(entries: List<ToolPaletteEntry>, from: Int, to: Int): List<ToolPaletteEntry> {
        if (from !in entries.indices || to !in 0..entries.size || from == to || from + 1 == to) return normalize(entries)
        val moved = entries.toMutableList()
        val item = moved.removeAt(from)
        moved.add((if (to > from) to - 1 else to).coerceIn(0, moved.size), item)
        return normalize(moved)
    }

    fun addSeparator(entries: List<ToolPaletteEntry>, index: Int = entries.size): List<ToolPaletteEntry> =
        normalize(entries.toMutableList().apply { add(index.coerceIn(0, size), ToolPaletteEntry.Separator) })

    fun removeSeparator(entries: List<ToolPaletteEntry>, index: Int): List<ToolPaletteEntry> =
        if (entries.getOrNull(index) != ToolPaletteEntry.Separator) normalize(entries)
        else normalize(entries.toMutableList().apply { removeAt(index) })

    /** Every tool and rail kind once, in the given order, with missing ones added and no stray separators. */
    fun normalize(entries: List<ToolPaletteEntry>): List<ToolPaletteEntry> {
        val seen = mutableSetOf<EditorTool>()
        val seenKinds = mutableSetOf<BrushToolKind>()
        val seenViews = mutableSetOf<ViewToolKind>()
        val output = mutableListOf<ToolPaletteEntry>()
        entries.forEach { entry ->
            when (entry) {
                is ToolPaletteEntry.Tool -> if (seen.add(entry.tool)) output += entry
                is ToolPaletteEntry.Kind -> if (entry.kind in BrushToolKinds.railKinds && seenKinds.add(entry.kind)) output += entry
                is ToolPaletteEntry.View -> if (seenViews.add(entry.kind)) output += entry
                ToolPaletteEntry.Separator -> if (output.lastOrNull().let { it != null && it != ToolPaletteEntry.Separator }) output += entry
            }
        }
        EditorTool.entries.filter(seen::add).forEach { output += ToolPaletteEntry.Tool(it) }
        while (output.lastOrNull() == ToolPaletteEntry.Separator) output.removeAt(output.lastIndex)
        return withViews(withKinds(output))
    }

    /** A rail saved before the view tools: they join its end as one group, and nothing else moves. */
    private fun withViews(entries: List<ToolPaletteEntry>): List<ToolPaletteEntry> {
        val missing = ViewToolKinds.railKinds.map(ToolPaletteEntry::View).filterNot { it in entries }
        if (missing.isEmpty()) return entries
        return entries + (if (entries.isEmpty()) emptyList() else listOf(ToolPaletteEntry.Separator)) + missing
    }

    /** A rail button's height and a separator's, in dp. */
    const val TOOL_DP = 32f
    const val SEPARATOR_DP = 5f

    fun railHeightDp(entries: List<ToolPaletteEntry>): Float =
        entries.sumOf { (if (it == ToolPaletteEntry.Separator) SEPARATOR_DP else TOOL_DP).toDouble() }.toFloat()

    /**
     * The rail's columns for an edge [availableDp] tall: one when it fits, else two of about equal
     * height, as CSP's Tool palette wraps on a short screen. Neither column starts or ends with a separator.
     */
    fun railColumns(entries: List<ToolPaletteEntry>, availableDp: Float): List<List<ToolPaletteEntry>> {
        if (entries.size < 2 || railHeightDp(entries) <= availableDp) return listOf(entries)
        val half = railHeightDp(entries) / 2f
        var height = 0f
        val cut = entries.indexOfFirst { entry ->
            height += if (entry == ToolPaletteEntry.Separator) SEPARATOR_DP else TOOL_DP
            height >= half
        } + 1
        val first = entries.take(cut).dropLastWhile { it == ToolPaletteEntry.Separator }
        val second = entries.drop(cut).dropWhile { it == ToolPaletteEntry.Separator }
        return listOf(first, second).filter { it.isNotEmpty() }
    }
}

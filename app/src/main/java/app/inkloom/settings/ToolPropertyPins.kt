package app.inkloom.settings

import app.inkloom.model.EditorTool
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The settings each non-brush tool shows in its Tool Settings (CSP's eye column), in order, by tool.
 * A tool without an entry shows [ToolPropertyPins.defaults]; ids a sub tool doesn't offer are left out
 * when read, so a pin survives switching sub tools.
 */
@Serializable
data class ToolPropertyPins(val byTool: Map<String, List<String>> = emptyMap()) {
    /** The stored order for [tool], before filtering by what its sub tool offers. */
    fun stored(tool: EditorTool): List<String> = byTool[tool.name] ?: defaults(tool)

    /** The ids to show for [tool]: [stored] minus repeats and ids not in [offered]. */
    fun pinned(tool: EditorTool, offered: Collection<String>): List<String> {
        val available = offered.toSet()
        return stored(tool).filter { it in available }.distinct()
    }

    /** Pins or unpins one setting of [tool]; the others keep their order and a new pin goes last. */
    fun toggled(tool: EditorTool, id: String, on: Boolean): ToolPropertyPins {
        if (id.isBlank()) return this
        val current = stored(tool)
        val next = when {
            on && id in current -> return this
            on -> current + id
            id !in current -> return this
            else -> current - id
        }
        return copy(byTool = byTool + (tool.name to next.distinct()))
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** CSP's default Tool Settings for each tool, as far as its manual lists them. */
        fun defaults(tool: EditorTool): List<String> = when (tool) {
            EditorTool.FILL -> listOf(FILL_CLOSE_GAP, FILL_TOLERANCE, FILL_AREA_SCALING)
            EditorTool.SELECT -> listOf(SELECT_MODE, SELECT_TOLERANCE, SELECT_PEN_SIZE, SELECT_GAP)
            EditorTool.TEXT -> listOf(TEXT_FONT, TEXT_SIZE, TEXT_STYLE, TEXT_ALIGNMENT, TEXT_DIRECTION)
            EditorTool.RULER -> listOf(RULER_SNAP, RULER_SIDES)
            EditorTool.GRADIENT -> listOf(GRADIENT_COLORS, GRADIENT_EDGE, GRADIENT_REVERSE)
            EditorTool.EYEDROPPER -> listOf(EYEDROPPER_PAPER)
            EditorTool.CORRECT_LINE -> listOf(CORRECT_STRENGTH)
            EditorTool.FRAME -> listOf(FRAME_GUTTER_X, FRAME_GUTTER_Y)
            EditorTool.LIQUIFY -> listOf(SIZE, LIQUIFY_FORCE)
            EditorTool.SHAPE -> listOf(SHAPE_OUTPUT, SHAPE_SIDES)
            EditorTool.HIGHLIGHTER, EditorTool.SMUDGE -> listOf(SIZE, OPACITY)
            EditorTool.LASER -> listOf(SIZE)
            else -> emptyList()
        }

        fun encode(pins: ToolPropertyPins): String = json.encodeToString(serializer(), pins)

        /** An empty set (every tool on its defaults) when [text] is missing or damaged. */
        fun decode(text: String?): ToolPropertyPins =
            text?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: ToolPropertyPins()

        const val SIZE = "size"
        const val OPACITY = "opacity"
        const val FILL_CLOSE_GAP = "fill.closeGap"
        const val FILL_TOLERANCE = "fill.tolerance"
        const val FILL_AREA_SCALING = "fill.areaScaling"
        const val SELECT_MODE = "select.mode"
        const val SELECT_TOLERANCE = "select.tolerance"
        const val SELECT_PEN_SIZE = "select.penSize"
        const val SELECT_GAP = "select.gap"
        const val TEXT_FONT = "text.font"
        const val TEXT_SIZE = "text.size"
        const val TEXT_STYLE = "text.style"
        const val TEXT_ALIGNMENT = "text.alignment"
        const val TEXT_DIRECTION = "text.direction"
        const val RULER_SNAP = "ruler.snap"
        const val RULER_SIDES = "ruler.sides"
        const val GRADIENT_COLORS = "gradient.colors"
        const val GRADIENT_EDGE = "gradient.edge"
        const val GRADIENT_REVERSE = "gradient.reverse"
        const val EYEDROPPER_PAPER = "eyedropper.paper"
        const val CORRECT_STRENGTH = "correct.strength"
        const val FRAME_GUTTER_X = "frame.gutterX"
        const val FRAME_GUTTER_Y = "frame.gutterY"
        const val LIQUIFY_FORCE = "liquify.force"
        const val SHAPE_OUTPUT = "shape.output"
        const val SHAPE_SIDES = "shape.sides"
    }
}

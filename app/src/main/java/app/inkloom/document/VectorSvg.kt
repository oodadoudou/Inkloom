package app.inkloom.document

import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * CSP's vector layer SVG import and export. Export writes each line as a stroked path in page
 * pixels. Import reads the stroked outlines of path, line, polyline, polygon, rect, circle and
 * ellipse elements (curves and arcs flattened), through their own and their groups' transforms,
 * and places the picture's viewBox over the page.
 */
object VectorSvg {
    private const val CURVE_STEPS = 16
    private const val MAX_STROKES = 20_000
    private val elementPattern = Regex("<(/?)(svg|g|path|line|polyline|polygon|rect|circle|ellipse)\\b([^>]*)>", RegexOption.IGNORE_CASE)
    private val attributePattern = Regex("([\\w:-]+)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')")
    private val numberPattern = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    fun export(content: VectorLayerContent, pageWidth: Float, pageHeight: Float): String = VectorGeometry.svg(content.strokes, pageWidth, pageHeight)

    /** The lines of an SVG document for a [pageWidth] × [pageHeight] page; empty when it has none. */
    fun import(svg: String, pageWidth: Float, pageHeight: Float): List<VectorStroke> {
        require(pageWidth > 0f && pageHeight > 0f)
        var box = floatArrayOf(0f, 0f, pageWidth, pageHeight)
        val strokes = ArrayList<VectorStroke>()
        // The transform in force: one entry per open group.
        val groups = ArrayDeque<SvgMatrix>().apply { addLast(SvgMatrix.IDENTITY) }
        for (match in elementPattern.findAll(svg)) {
            val closing = match.groupValues[1] == "/"
            val name = match.groupValues[2].lowercase(Locale.ROOT)
            val body = match.groupValues[3]
            if (name == "g") {
                if (closing) { if (groups.size > 1) groups.removeLast() }
                else if (!body.trimEnd().endsWith("/")) groups.addLast(groups.last() * SvgMatrix.parse(attributes(body)["transform"]))
                continue
            }
            if (closing) continue
            val attributes = attributes(body)
            if (name == "svg") { box = viewBox(attributes) ?: box; continue }
            val style = Style.of(attributes) ?: continue
            val matrix = groups.last() * SvgMatrix.parse(attributes["transform"])
            val polylines = when (name) {
                "path" -> path(attributes["d"].orEmpty())
                "line" -> listOf(listOf(number(attributes, "x1") to number(attributes, "y1"), number(attributes, "x2") to number(attributes, "y2")))
                "polyline", "polygon" -> points(attributes["points"].orEmpty()).let { if (name == "polygon" && it.size > 1) listOf(it + it.first()) else listOf(it) }
                "rect" -> rect(attributes)
                "circle" -> ellipse(number(attributes, "cx"), number(attributes, "cy"), number(attributes, "r"), number(attributes, "r"))
                else -> ellipse(number(attributes, "cx"), number(attributes, "cy"), number(attributes, "rx"), number(attributes, "ry"))
            }
            val drawn = style.copy(width = style.width * matrix.scale)
            polylines.filter { it.size >= 2 }.forEach { line ->
                if (strokes.size < MAX_STROKES) strokes += stroke(line.map(matrix::apply), drawn, box, pageWidth)
            }
        }
        return strokes
    }

    private fun stroke(line: List<Pair<Float, Float>>, style: Style, box: FloatArray, pageWidth: Float): VectorStroke {
        val (left, top, width, height) = box.toList()
        val points = ArrayList<Float>(line.size * 3)
        line.forEach { (x, y) -> points += (x - left) / width; points += (y - top) / height; points += 1f }
        return VectorStroke(points = points, colorArgb = style.color, diameter = (style.width * pageWidth / width).coerceIn(.01f, 2000f),
            opacity = style.opacity, minimumPressureScale = 1f)
    }

    private data class Style(val color: Int, val width: Float, val opacity: Float) {
        companion object {
            /** The outline's colour, width and opacity; a filled shape with no stroke is outlined in its fill. */
            fun of(attributes: Map<String, String>): Style? {
                val css = attributes["style"].orEmpty().split(';').mapNotNull { part ->
                    part.split(':', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().lowercase(Locale.ROOT) to it[1].trim() }
                }.toMap()
                fun value(key: String) = css[key] ?: attributes[key]
                val strokeColor = value("stroke")?.takeUnless { it == "none" }?.let(::color)
                val fillColor = value("fill")?.takeUnless { it == "none" }?.let(::color)
                val strokeOn = strokeColor != null
                val base = strokeColor ?: fillColor ?: if (value("stroke") == "none" && value("fill") == "none") return null else 0xFF000000.toInt()
                val width = if (strokeOn) value("stroke-width")?.let { numberPattern.find(it)?.value?.toFloatOrNull() } ?: 1f else 1f
                val opacity = (value("opacity")?.toFloatOrNull() ?: 1f) *
                    ((if (strokeOn) value("stroke-opacity") else value("fill-opacity"))?.toFloatOrNull() ?: 1f)
                return Style(base, width.coerceAtLeast(.01f), opacity.coerceIn(0f, 1f))
            }
        }
    }

    private fun attributes(text: String): Map<String, String> =
        attributePattern.findAll(text).associate { it.groupValues[1].lowercase(Locale.ROOT) to (it.groupValues[3].ifEmpty { it.groupValues[4] }) }

    private fun number(attributes: Map<String, String>, key: String): Float =
        attributes[key]?.let { numberPattern.find(it)?.value?.toFloatOrNull() } ?: 0f

    private fun viewBox(attributes: Map<String, String>): FloatArray? {
        attributes["viewbox"]?.let { box -> numberPattern.findAll(box).map { it.value.toFloat() }.toList().takeIf { it.size == 4 && it[2] > 0f && it[3] > 0f }?.let { return it.toFloatArray() } }
        val width = attributes["width"]?.let { numberPattern.find(it)?.value?.toFloatOrNull() }
        val height = attributes["height"]?.let { numberPattern.find(it)?.value?.toFloatOrNull() }
        return if (width != null && height != null && width > 0f && height > 0f) floatArrayOf(0f, 0f, width, height) else null
    }

    /** CSS colour: #rgb, #rrggbb, rgb(r, g, b) and a few names. */
    fun color(text: String): Int? {
        val value = text.trim().lowercase(Locale.ROOT)
        if (value.startsWith("#")) {
            val hex = value.drop(1)
            val full = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex
            return full.takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
        }
        if (value.startsWith("rgb")) {
            val parts = numberPattern.findAll(value).map { it.value.toFloat().toInt().coerceIn(0, 255) }.toList()
            if (parts.size >= 3) return (0xFF shl 24) or (parts[0] shl 16) or (parts[1] shl 8) or parts[2]
        }
        return when (value) {
            "black" -> 0xFF000000.toInt(); "white" -> 0xFFFFFFFF.toInt(); "red" -> 0xFFFF0000.toInt()
            "green" -> 0xFF008000.toInt(); "blue" -> 0xFF0000FF.toInt(); "gray", "grey" -> 0xFF808080.toInt()
            else -> null
        }
    }

    private fun points(text: String): List<Pair<Float, Float>> =
        numberPattern.findAll(text).map { it.value.toFloat() }.chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }.toList()

    private fun rect(attributes: Map<String, String>): List<List<Pair<Float, Float>>> {
        val x = number(attributes, "x"); val y = number(attributes, "y"); val w = number(attributes, "width"); val h = number(attributes, "height")
        if (w <= 0f || h <= 0f) return emptyList()
        return listOf(listOf(x to y, x + w to y, x + w to y + h, x to y + h, x to y))
    }

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): List<List<Pair<Float, Float>>> {
        if (rx <= 0f || ry <= 0f) return emptyList()
        val steps = 48
        return listOf((0..steps).map { i -> val t = i * 2.0 * Math.PI / steps; (cx + rx * cos(t)).toFloat() to (cy + ry * sin(t)).toFloat() })
    }

    /** Path data as polylines, one per subpath. */
    fun path(data: String): List<List<Pair<Float, Float>>> {
        val tokens = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").findAll(data).map { it.value }.toList()
        val result = ArrayList<List<Pair<Float, Float>>>()
        var current = ArrayList<Pair<Float, Float>>()
        var x = 0f; var y = 0f; var startX = 0f; var startY = 0f
        var lastControlX = 0f; var lastControlY = 0f
        var command = 'M'
        var index = 0
        fun next(): Float = tokens.getOrNull(index++)?.toFloatOrNull() ?: 0f
        fun hasNumber() = tokens.getOrNull(index)?.firstOrNull()?.let { it.isDigit() || it == '-' || it == '+' || it == '.' } == true
        fun finish() { if (current.size >= 2) result += current; current = ArrayList() }
        fun lineTo(nx: Float, ny: Float) { if (current.isEmpty()) current += x to y; current += nx to ny; x = nx; y = ny }
        fun cubic(x1: Float, y1: Float, x2: Float, y2: Float, ex: Float, ey: Float) {
            if (current.isEmpty()) current += x to y
            val sx = x; val sy = y
            for (s in 1..CURVE_STEPS) {
                val t = s / CURVE_STEPS.toFloat(); val u = 1f - t
                current += (u * u * u * sx + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * ex) to
                    (u * u * u * sy + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * ey)
            }
            x = ex; y = ey; lastControlX = x2; lastControlY = y2
        }
        fun quadratic(x1: Float, y1: Float, ex: Float, ey: Float) {
            cubic(x + 2f / 3f * (x1 - x), y + 2f / 3f * (y1 - y), ex + 2f / 3f * (x1 - ex), ey + 2f / 3f * (y1 - ey), ex, ey)
            lastControlX = x1; lastControlY = y1
        }
        while (index < tokens.size) {
            val token = tokens[index]
            if (token.length == 1 && token[0].isLetter()) { command = token[0]; index++ }
            else if (!hasNumber()) { index++; continue }
            val relative = command.isLowerCase()
            val ox = if (relative) x else 0f; val oy = if (relative) y else 0f
            when (command.uppercaseChar()) {
                'M' -> { finish(); x = ox + next(); y = oy + next(); startX = x; startY = y; command = if (relative) 'l' else 'L' }
                'L' -> lineTo(ox + next(), oy + next())
                'H' -> lineTo(ox + next(), y)
                'V' -> lineTo(x, oy + next())
                'C' -> cubic(ox + next(), oy + next(), ox + next(), oy + next(), ox + next(), oy + next())
                'S' -> { val cx = 2 * x - lastControlX; val cy = 2 * y - lastControlY; cubic(cx, cy, ox + next(), oy + next(), ox + next(), oy + next()) }
                'Q' -> quadratic(ox + next(), oy + next(), ox + next(), oy + next())
                'T' -> quadratic(2 * x - lastControlX, 2 * y - lastControlY, ox + next(), oy + next())
                'A' -> {
                    val rx = next(); val ry = next(); val rotation = next(); val large = next() != 0f; val sweep = next() != 0f
                    val ex = ox + next(); val ey = oy + next()
                    if (current.isEmpty()) current += x to y
                    current += SvgArc.points(x, y, rx, ry, rotation, large, sweep, ex, ey)
                    x = ex; y = ey
                }
                'Z' -> { lineTo(startX, startY); finish(); continue }
                else -> index++
            }
            if (command.uppercaseChar() != 'C' && command.uppercaseChar() != 'S' && command.uppercaseChar() != 'Q' && command.uppercaseChar() != 'T') {
                lastControlX = x; lastControlY = y
            }
            if (!hasNumber() && index < tokens.size && !(tokens[index].length == 1 && tokens[index][0].isLetter())) index++
        }
        finish()
        return result
    }
}

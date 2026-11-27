package app.inkloom.document

/**
 * A timesheet as CSV, one row per frame: the frame number, then a column per animation folder
 * headed by its name. A cell holds the drawing's number where its cel starts and `|` while it
 * holds; a track ends where its column does (or at `×`). Importing matches columns to folders by
 * name and accepts drawing names as well as numbers; a blank cell between keys is a hold.
 */
object TimesheetCsv {
    const val MIME_TYPE = "text/csv"
    const val HOLD = "|"
    const val FRAME_HEADER = "Frame"
    private val holds = setOf("", "|", "｜", "-", "—")
    private val ends = setOf("×", "x", "X", "✕")

    fun encode(page: InkPage): String {
        val tracks = Timesheet.tracks(page)
        val columns = tracks.map { folder -> Timesheet.column(requireNotNull(folder.animation)) }
        val rows = columns.maxOfOrNull { it.size } ?: 0
        val lines = listOf(listOf(FRAME_HEADER) + tracks.map { it.name }) + List(rows) { frame ->
            listOf("${frame + 1}") + columns.mapIndexed { track, cells ->
                val cell = cells.getOrNull(frame)
                when {
                    cell == null -> ""
                    !cell.key -> HOLD
                    else -> Timesheet.number(page, tracks[track].id, cell.layerId)?.toString()
                        ?: page.layers.firstOrNull { it.id == cell.layerId }?.name.orEmpty()
                }
            }
        }
        return "\uFEFF" + lines.joinToString("\r\n") { row -> row.joinToString(",", transform = ::quoted) } + "\r\n"
    }

    /** [page] with every track named in [text] rewritten from it; fails without changing anything on a bad sheet. */
    fun decode(page: InkPage, text: String): InkPage {
        val rows = parse(text.removePrefix("\uFEFF"))
        require(rows.isNotEmpty()) { "The timesheet is empty" }
        val header = rows.first()
        val tracks = Timesheet.tracks(page)
        val claimed = mutableSetOf<String>()
        val matches = header.drop(1).mapIndexedNotNull { index, name ->
            val folder = tracks.firstOrNull { it.name == name.trim() && it.id !in claimed }
                ?: tracks.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) && it.id !in claimed }
            folder?.also { claimed += it.id }?.let { index + 1 to it }
        }
        require(matches.isNotEmpty()) { "No column matches an animation folder on this page" }
        return matches.fold(page) { current, (column, folder) ->
            Timesheet.setColumn(current, folder.id, cells(page, folder, rows.drop(1).map { it.getOrElse(column) { "" }.trim() }))
        }
    }

    /** One column's cells: up to its end mark (blanks before it hold), or else up to its last written cell. */
    private fun cells(page: InkPage, folder: InkLayer, tokens: List<String>): List<SheetCell> {
        val end = tokens.indexOfFirst { it in ends }
        val used = if (end >= 0) tokens.take(end) else tokens.take(tokens.indexOfLast { it.isNotEmpty() } + 1)
        val drawings = Timesheet.drawings(page, folder.id)
        var shown: String? = null
        return used.mapIndexed { row, token ->
            if (token in holds) {
                SheetCell(requireNotNull(shown) { "${folder.name} starts with a hold on frame ${row + 1}" }, key = false)
            } else {
                val drawing = token.toIntOrNull()?.let { drawings.getOrNull(it - 1) } ?: drawings.firstOrNull { it.name == token }
                val id = requireNotNull(drawing) { "Cel $token is not in ${folder.name}" }.id
                shown = id
                SheetCell(id, key = true)
            }
        }
    }

    private fun quoted(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + field.replace("\"", "\"\"") + "\"" else field

    /** RFC 4180 rows: quoted fields may hold commas, quotes and line breaks. A tab or semicolon sheet works too. */
    internal fun parse(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delimiter = listOf(',', '\t', ';').maxBy { candidate -> firstLine.count { it == candidate } }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() { row.add(field.toString()); field.clear() }
        fun endRow() { endField(); if (row.any { it.isNotEmpty() } || row.size > 1) rows.add(row); row = mutableListOf() }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
                quoted -> field.append(c)
                c == delimiter -> endField()
                c == '\r' && text.getOrNull(i + 1) == '\n' -> { endRow(); i++ }
                c == '\n' || c == '\r' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

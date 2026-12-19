package app.inkloom.importer

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.security.MessageDigest

/**
 * Takes a .sutg sub tool group apart. A group is the same SQLite file as a .sut with several nodes:
 * a root, and the sub tools below it, each with a Variant row and sharing the group's material
 * files. Every sub tool becomes a .sut of its own, so it is read, kept and refreshed like one
 * imported alone, and a group imported again after it grew only brings in what is new.
 */
object SutGroupReader {
    const val EXTENSION = "sutg"

    /** One sub tool of a group. [source] is its own .sut; null when it could not be taken out, for the reason in [failure]. */
    data class SubTool(val name: String, val groupName: String, val source: File?, val contentHash: String?, val failure: String? = null)

    private class Node(val rowId: Long, val uuid: String, val name: String, val next: String, val firstChild: String, val variantId: Long)

    /** The group a file is named after: "Pencils.sutg", and a second download's "Pencils (1).sutg", hold "Pencils". */
    fun title(fileName: String): String = fileName.substringBeforeLast('.').replace(Regex("""\s*\(\d+\)$"""), "").ifBlank { "Sub tools" }

    /** The sub tools of [group] in their order, each written into [directory]. [fileName] names the group when the file itself does not. */
    fun split(group: File, fileName: String, directory: File): List<SubTool> {
        val tools = SQLiteDatabase.openDatabase(group.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db -> subTools(nodes(db), title(fileName)) }
        require(tools.isNotEmpty()) { "The sub tool group holds no sub tools" }
        return tools.map { (node, path) ->
            runCatching { extract(group, node, directory) }.fold(
                { (file, hash) -> SubTool(node.name, path, file, hash) },
                { SubTool(node.name, path, null, null, it.message ?: "unreadable sub tool") },
            )
        }
    }

    private fun nodes(db: SQLiteDatabase): List<Node> =
        db.rawQuery("SELECT rowid, hex(NodeUuid), NodeName, hex(NodeNextUuid), hex(NodeFirstChildUuid), NodeVariantID FROM Node ORDER BY rowid", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(Node(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getString(2).orEmpty().trim(),
                cursor.getString(3).orEmpty(), cursor.getString(4).orEmpty(), cursor.getLong(5))) }
        }

    /** Walks from the root through first child and next; whatever the links miss follows in file order, so no sub tool is lost. */
    private fun subTools(nodes: List<Node>, title: String): List<Pair<Node, String>> {
        val byUuid = nodes.filter { it.uuid.isNotEmpty() }.associateBy(Node::uuid)
        val linked = nodes.flatMapTo(mutableSetOf()) { listOf(it.next, it.firstChild) }
        val found = mutableListOf<Pair<Node, String>>()
        val visited = mutableSetOf<Long>()
        fun segment(name: String) = name.replace('/', '∕')
        fun walk(first: Node, path: List<String>) {
            var node: Node? = first
            while (node != null && visited.add(node.rowId)) {
                val child = byUuid[node.firstChild]
                if (child != null) walk(child, path + listOf(segment(node.name).ifBlank { if (path.isEmpty()) segment(title) else "" }).filter(String::isNotEmpty))
                else if (node.variantId > 0) found += node to path.ifEmpty { listOf(segment(title)) }.joinToString("/")
                node = byUuid[node.next]
            }
        }
        nodes.filter { it.uuid !in linked }.forEach { walk(it, emptyList()) }
        nodes.filter { it.rowId !in visited }.forEach { walk(it, emptyList()) }
        return found
    }

    private fun extract(group: File, node: Node, directory: File): Pair<File, String> {
        val temporary = File(directory, ".${System.nanoTime()}-${node.rowId}.sut.tmp")
        try {
            val hash = SQLiteDatabase.openOrCreateDatabase(temporary, null).use { db ->
                db.execSQL("ATTACH DATABASE ? AS source", arrayOf(group.absolutePath))
                db.execSQL("CREATE TABLE Node AS SELECT * FROM source.Node WHERE rowid=${node.rowId}")
                db.execSQL("UPDATE Node SET NodeNextUuid=NULL")
                db.execSQL("CREATE TABLE Variant AS SELECT * FROM source.Variant WHERE VariantID=${node.variantId} LIMIT 1")
                val digest = MessageDigest.getInstance("SHA-256")
                digest.add(node.name)
                val references = db.rawQuery("SELECT * FROM Variant", null).use { cursor ->
                    check(cursor.moveToFirst()) { "the sub tool has no settings" }
                    buildList { for (index in 0 until cursor.columnCount) {
                        // Where the sub tool sits in this group says nothing about what it is.
                        if (cursor.getColumnName(index) in POSITION_COLUMNS) continue
                        digest.add(cursor.getColumnName(index))
                        if (cursor.getType(index) == Cursor.FIELD_TYPE_BLOB) cursor.getBlob(index).let { digest.update(it); add(it) }
                        else digest.add(cursor.getString(index).orEmpty())
                    } }
                }
                val materials = materials(db, references)
                materials.forEach { (_, path, size) -> digest.add(path); digest.add(size.toString()) }
                db.execSQL("CREATE TABLE MaterialFile AS SELECT * FROM source.MaterialFile WHERE rowid IN (${materials.joinToString { it.first.toString() }}) ORDER BY rowid")
                db.execSQL("DETACH DATABASE source")
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            val safeName = node.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)
            val target = File(directory, "$hash-$safeName.sut")
            if (!target.exists()) check(temporary.renameTo(target)) { "the sub tool could not be kept" }
            return target to hash
        } finally {
            temporary.delete()
            File(temporary.path + "-journal").delete()
        }
    }

    /** The material files a sub tool's [references] name, once each: row, path and size. */
    private fun materials(db: SQLiteDatabase, references: List<ByteArray>): List<Triple<Long, String, Long>> =
        db.rawQuery("SELECT rowid, OriginalPath, length(FileData) FROM source.MaterialFile WHERE FileData IS NOT NULL ORDER BY rowid", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(Triple(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getLong(2))) }
        }.filter { it.second.isNotEmpty() }.distinctBy { it.second }.filter { (_, path, _) ->
            SutBrushParser.pathEncodings(path).any { encoded -> references.any { SutBrushParser.indexOf(it, encoded) >= 0 } }
        }

    private fun MessageDigest.add(value: String) { update(value.encodeToByteArray()); update(0) }

    private val POSITION_COLUMNS = setOf("_PW_ID", "VariantID")
}

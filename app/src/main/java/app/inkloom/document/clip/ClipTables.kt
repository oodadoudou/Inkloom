package app.inkloom.document.clip

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import java.io.File

/** One database row by column name: Long, Double, String, ByteArray or null. */
class ClipRow(private val values: Map<String, Any?>) {
    fun has(column: String): Boolean = values[column] != null
    fun long(column: String): Long = when (val v = values[column]) {
        is Long -> v; is Double -> v.toLong(); is String -> v.toLongOrNull() ?: 0L; else -> 0L
    }
    fun int(column: String): Int = long(column).coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    fun double(column: String): Double = when (val v = values[column]) {
        is Double -> v; is Long -> v.toDouble(); is String -> v.toDoubleOrNull() ?: 0.0; else -> 0.0
    }
    fun string(column: String): String? = when (val v = values[column]) {
        is String -> v; is ByteArray -> v.toString(Charsets.UTF_8); null -> null; else -> v.toString()
    }
    fun blob(column: String): ByteArray? = when (val v = values[column]) {
        is ByteArray -> v; is String -> v.toByteArray(Charsets.UTF_8); else -> null
    }
}

/**
 * Read access to the `.clip` database. CSP adds tables and columns only when a file needs them,
 * so callers ask which columns exist and select only those (missing = no value).
 */
interface ClipTables {
    fun columns(table: String): Set<String>
    /** All rows of [table] with the [columns] that exist; BLOBs above [maxBlobBytes] read as null. */
    fun rows(table: String, columns: Collection<String>, maxBlobBytes: Int = DEFAULT_MAX_BLOB): List<ClipRow>

    companion object { const val DEFAULT_MAX_BLOB = 1_048_576 }
}

/** The Android implementation over a read-only copy of the embedded database. */
class AndroidClipTables private constructor(private val db: SQLiteDatabase) : ClipTables, AutoCloseable {
    private val known = HashMap<String, Set<String>>()

    override fun columns(table: String): Set<String> = known.getOrPut(table) {
        if (!SAFE_NAME.matches(table)) return@getOrPut emptySet()
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildSet { while (cursor.moveToNext()) add(cursor.getString(name)) }
        }
    }

    override fun rows(table: String, columns: Collection<String>, maxBlobBytes: Int): List<ClipRow> {
        val present = columns.filter { it in columns(table) && SAFE_NAME.matches(it) }.distinct()
        if (present.isEmpty()) return emptyList()
        // A CursorWindow holds about 2 MB; large BLOBs (previews, vector data) are never selected.
        val select = present.joinToString(", ") { c ->
            "CASE WHEN typeof(\"$c\") = 'blob' AND length(\"$c\") > $maxBlobBytes THEN NULL ELSE \"$c\" END AS \"$c\""
        }
        return db.rawQuery("SELECT $select FROM \"$table\"", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    if (size >= MAX_ROWS) clipFailure("The Clip Studio file has too many layers.", "Clip Studio 文件的图层过多。")
                    add(ClipRow(present.indices.associate { i -> present[i] to value(cursor, i) }))
                }
            }
        }
    }

    private fun value(cursor: Cursor, i: Int): Any? = when (cursor.getType(i)) {
        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
        Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
        Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(i)
        else -> null
    }

    override fun close() = db.close()

    companion object {
        private val SAFE_NAME = Regex("[A-Za-z0-9_]{1,64}")
        const val MAX_ROWS = 100_000

        fun open(file: File): AndroidClipTables = try {
            AndroidClipTables(SQLiteDatabase.openDatabase(file.path, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS))
        } catch (failure: RuntimeException) {
            clipFailure("The Clip Studio file's layer database cannot be read.", "无法读取 Clip Studio 文件的图层数据库。", failure)
        }
    }
}

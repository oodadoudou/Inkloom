package app.inkloom.document.clip

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import java.io.File

/**
 * Typed row edits on a copy of the template's database. Values are bound with their own storage
 * class (Long, Double, String, ByteArray, null), never through string coercion, because .clip readers check
 * storage classes (Offscreen.BlockData must be a BLOB, ExternalChunk.ExternalID TEXT; §3.2).
 *
 * Opened with NO_LOCALIZED_COLLATORS so Android adds no `android_metadata` table, and without
 * write-ahead logging so the file stays a plain rollback-journal database.
 */
class ClipDatabaseWriter private constructor(private val db: SQLiteDatabase) : AutoCloseable {
    private val known = HashMap<String, List<String>>()
    private var closed = false

    fun columns(table: String): List<String> = known.getOrPut(table) {
        requireName(table)
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildList { while (cursor.moveToNext()) add(cursor.getString(name)) }
        }
    }

    /** Every row of [table] as column → value, keeping each value's storage class. */
    fun rows(table: String): List<Map<String, Any?>> {
        val names = columns(table)
        if (names.isEmpty()) return emptyList()
        return db.rawQuery("SELECT ${names.joinToString(", ") { "\"$it\"" }} FROM \"$table\"", null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(names.indices.associate { i -> names[i] to value(cursor, i) })
            }
        }
    }

    /** Adds [column] to [table] when it is not there yet (.clip adds columns on first use). */
    fun ensureColumn(table: String, column: String, declaration: String = "INTEGER DEFAULT NULL") {
        requireName(table); requireName(column)
        if (column in columns(table)) return
        db.execSQL("ALTER TABLE \"$table\" ADD COLUMN \"$column\" $declaration")
        known.remove(table)
    }

    fun deleteAll(table: String) {
        requireName(table)
        db.execSQL("DELETE FROM \"$table\"")
        // AUTOINCREMENT ids restart at 1, as in a .clip file written from scratch.
        db.execSQL("UPDATE sqlite_sequence SET seq = 0 WHERE name = ?", arrayOf(table))
    }

    /** Inserts one row; `_PW_ID` is left to SQLite and columns the table lacks are an error. */
    fun insert(table: String, values: Map<String, Any?>) {
        val present = columns(table)
        val names = values.keys.filter { it != PW_ID }
        val missing = names.filter { it !in present }
        require(missing.isEmpty()) { "Template table $table has no column ${missing.joinToString()}" }
        val sql = "INSERT INTO \"$table\" (${names.joinToString(", ") { "\"$it\"" }}) VALUES (${names.joinToString(", ") { "?" }})"
        db.compileStatement(sql).use { statement ->
            names.forEachIndexed { i, name -> bind(statement, i + 1, values[name]) }
            statement.executeInsert()
        }
    }

    /** Sets [values] on the rows of [table] where [keyColumn] equals [key] (all rows when null). */
    fun update(table: String, values: Map<String, Any?>, keyColumn: String? = null, key: Any? = null) {
        val present = columns(table)
        val names = values.keys.filter { it in present }
        if (names.isEmpty()) return
        val where = keyColumn?.let { requireName(it); " WHERE \"$it\" = ?" }.orEmpty()
        db.compileStatement("UPDATE \"$table\" SET ${names.joinToString(", ") { "\"$it\" = ?" }}$where").use { statement ->
            names.forEachIndexed { i, name -> bind(statement, i + 1, values[name]) }
            if (keyColumn != null) bind(statement, names.size + 1, key)
            statement.executeUpdateDelete()
        }
    }

    fun <T> transaction(block: () -> T): T {
        db.beginTransaction()
        try { return block().also { db.setTransactionSuccessful() } } finally { db.endTransaction() }
    }

    /** Compacts the file and closes it; the database file is then ready to embed. */
    fun finish() {
        db.execSQL("VACUUM")
        db.rawQuery("PRAGMA journal_mode = DELETE", null).use { it.moveToFirst() }
        close()
    }

    override fun close() {
        if (closed) return
        closed = true
        db.close()
    }

    private fun bind(statement: SQLiteStatement, index: Int, value: Any?) {
        when (value) {
            null -> statement.bindNull(index)
            is Long -> statement.bindLong(index, value)
            is Int -> statement.bindLong(index, value.toLong())
            is Boolean -> statement.bindLong(index, if (value) 1 else 0)
            is Double -> statement.bindDouble(index, value)
            is Float -> statement.bindDouble(index, value.toDouble())
            is String -> statement.bindString(index, value)
            is ByteArray -> statement.bindBlob(index, value)
            else -> error("Unsupported value ${value::class.java.simpleName}")
        }
    }

    private fun value(cursor: Cursor, i: Int): Any? = when (cursor.getType(i)) {
        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
        Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
        Cursor.FIELD_TYPE_BLOB -> cursor.getBlob(i)
        else -> null
    }

    private fun requireName(name: String) = require(SAFE_NAME.matches(name)) { "Unsafe SQL name" }

    companion object {
        const val PW_ID = "_PW_ID"
        private val SAFE_NAME = Regex("[A-Za-z0-9_]{1,64}")

        fun open(file: File): ClipDatabaseWriter {
            val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
            db.disableWriteAheadLogging()
            return ClipDatabaseWriter(db)
        }
    }
}

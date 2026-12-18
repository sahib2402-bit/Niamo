package com.niamo.nmanager.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SqliteColumnInfo(
    val cid: Int,
    val name: String,
    val type: String,
    val notNull: Boolean,
    val defaultValue: String?,
    val isPrimaryKey: Boolean
)

data class SqliteTableInfo(
    val name: String,
    val type: String, // table, view, index
    val sql: String,
    val rowCount: Long,
    val columns: List<SqliteColumnInfo>
)

data class SqliteDatabaseSummary(
    val file: File,
    val version: Int,
    val pageSize: Long,
    val fileSizeBytes: Long,
    val isReadOnly: Boolean,
    val tables: List<SqliteTableInfo>
)

data class SqliteQueryResult(
    val columns: List<String>,
    val rows: List<List<String?>>,
    val affectedRows: Int = 0,
    val message: String = ""
)

object SqliteEditorEngine {

    suspend fun inspectDatabase(file: File, readOnly: Boolean = true): Result<SqliteDatabaseSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val flags = if (readOnly || !file.canWrite()) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.OPEN_READWRITE
                SQLiteDatabase.openDatabase(file.absolutePath, null, flags).use { db ->
                    val version = db.version
                    val pageSize = db.pageSize
                    val tableItems = mutableListOf<SqliteTableInfo>()

                    db.rawQuery(
                        "SELECT name, type, sql FROM sqlite_master WHERE type IN ('table','view') AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY type DESC, name ASC",
                        null
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val name = cursor.getString(0)
                            val type = cursor.getString(1)
                            val sql = cursor.getString(2) ?: ""
                            val cols = readColumns(db, name)
                            val count = runCatching {
                                db.rawQuery("SELECT COUNT(*) FROM \"${name.replace("\"", "\"\"")}\"", null).use { c ->
                                    if (c.moveToFirst()) c.getLong(0) else 0L
                                }
                            }.getOrDefault(0L)
                            tableItems += SqliteTableInfo(name, type, sql, count, cols)
                        }
                    }

                    SqliteDatabaseSummary(
                        file = file,
                        version = version,
                        pageSize = pageSize,
                        fileSizeBytes = file.length(),
                        isReadOnly = flags == SQLiteDatabase.OPEN_READONLY,
                        tables = tableItems
                    )
                }
            }
        }

    private fun readColumns(db: SQLiteDatabase, tableName: String): List<SqliteColumnInfo> {
        val cols = mutableListOf<SqliteColumnInfo>()
        db.rawQuery("PRAGMA table_info(\"${tableName.replace("\"", "\"\"")}\")", null).use { c ->
            while (c.moveToNext()) {
                cols += SqliteColumnInfo(
                    cid = c.getInt(0),
                    name = c.getString(1),
                    type = c.getString(2) ?: "",
                    notNull = c.getInt(3) != 0,
                    defaultValue = c.getString(4),
                    isPrimaryKey = c.getInt(5) != 0
                )
            }
        }
        return cols
    }

    suspend fun queryTableRows(
        file: File,
        tableName: String,
        searchFilter: String = "",
        limit: Int = 200,
        offset: Int = 0
    ): Result<SqliteQueryResult> = withContext(Dispatchers.IO) {
        runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val escapedTable = tableName.replace("\"", "\"\"")
                val cols = readColumns(db, tableName).map { it.name }
                val sql = if (searchFilter.isBlank() || cols.isEmpty()) {
                    "SELECT rowid AS _rowid_, * FROM \"$escapedTable\" LIMIT $limit OFFSET $offset"
                } else {
                    val where = cols.joinToString(" OR ") { col ->
                        "CAST(\"${col.replace("\"", "\"\"")}\" AS TEXT) LIKE ?"
                    }
                    "SELECT rowid AS _rowid_, * FROM \"$escapedTable\" WHERE $where LIMIT $limit OFFSET $offset"
                }
                val args = if (searchFilter.isBlank() || cols.isEmpty()) null else Array(cols.size) { "%$searchFilter%" }
                executeRawSelect(db, sql, args)
            }
        }
    }

    suspend fun executeSql(
        file: File,
        sql: String,
        readOnly: Boolean
    ): Result<SqliteQueryResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = sql.trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("Empty SQL query")
            val isSelectLike = trimmed.startsWith("SELECT", ignoreCase = true) ||
                trimmed.startsWith("PRAGMA", ignoreCase = true) ||
                trimmed.startsWith("EXPLAIN", ignoreCase = true)

            if (!isSelectLike && readOnly) {
                throw SecurityException("Database is in Read-Only mode. Disable Read-Only to run write statements.")
            }

            val flags = if (readOnly) SQLiteDatabase.OPEN_READONLY else SQLiteDatabase.OPEN_READWRITE
            SQLiteDatabase.openDatabase(file.absolutePath, null, flags).use { db ->
                if (isSelectLike) {
                    executeRawSelect(db, trimmed, null)
                } else {
                    db.beginTransaction()
                    try {
                        db.execSQL(trimmed)
                        db.setTransactionSuccessful()
                        SqliteQueryResult(
                            columns = emptyList(),
                            rows = emptyList(),
                            affectedRows = 1,
                            message = "Statement committed in transaction."
                        )
                    } finally {
                        db.endTransaction()
                    }
                }
            }
        }
    }

    suspend fun insertRow(
        file: File,
        tableName: String,
        valuesMap: Map<String, String?>
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                val cv = ContentValues()
                valuesMap.forEach { (k, v) ->
                    if (v == null) cv.putNull(k) else cv.put(k, v)
                }
                db.beginTransaction()
                try {
                    val rowId = db.insertOrThrow("\"${tableName.replace("\"", "\"\"")}\"", null, cv)
                    db.setTransactionSuccessful()
                    rowId
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    suspend fun deleteRowByRowId(
        file: File,
        tableName: String,
        rowId: Long
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                db.beginTransaction()
                try {
                    val deleted = db.delete(
                        "\"${tableName.replace("\"", "\"\"")}\"",
                        "rowid = ?",
                        arrayOf(rowId.toString())
                    )
                    db.setTransactionSuccessful()
                    deleted
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    suspend fun backupDatabase(source: File, destFile: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            destFile.parentFile?.mkdirs()
            source.copyTo(destFile, overwrite = true)
            destFile
        }
    }

    fun exportToCsv(result: SqliteQueryResult): String {
        val sb = StringBuilder()
        sb.appendLine(result.columns.joinToString(",") { escapeCsv(it) })
        result.rows.forEach { row ->
            sb.appendLine(row.joinToString(",") { escapeCsv(it ?: "NULL") })
        }
        return sb.toString()
    }

    private fun escapeCsv(s: String): String {
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    private fun executeRawSelect(db: SQLiteDatabase, sql: String, args: Array<String>?): SqliteQueryResult {
        db.rawQuery(sql, args).use { cursor ->
            val cols = cursor.columnNames.toList()
            val rows = mutableListOf<List<String?>>()
            while (cursor.moveToNext()) {
                val row = List(cols.size) { idx ->
                    when (cursor.getType(idx)) {
                        android.database.Cursor.FIELD_TYPE_NULL -> null
                        android.database.Cursor.FIELD_TYPE_BLOB -> "<BLOB ${cursor.getBlob(idx).size}B>"
                        android.database.Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(idx).toString()
                        android.database.Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(idx).toString()
                        else -> cursor.getString(idx)
                    }
                }
                rows += row
            }
            return SqliteQueryResult(
                columns = cols,
                rows = rows,
                message = "${rows.size} row(s) returned"
            )
        }
    }
}

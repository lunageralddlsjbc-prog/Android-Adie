package com.adie.builder.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.adie.builder.model.BuildHistoryRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AdieDatabaseHelper(private val context: Context) :
    SQLiteOpenHelper(context, "adie_workspace.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS build_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_name TEXT NOT NULL,
                version_name TEXT NOT NULL,
                status TEXT NOT NULL,
                duration_sec INTEGER NOT NULL,
                summary TEXT NOT NULL,
                checksum TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS app_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                payload TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun insertBuildRecord(rec: BuildHistoryRecord) {
        writableDatabase.insert("build_history", null, ContentValues().apply {
            put("project_name", rec.projectName)
            put("version_name", rec.versionName)
            put("status", rec.status)
            put("duration_sec", rec.durationSec)
            put("summary", rec.summary)
            put("checksum", rec.checksum)
            put("created_at", rec.timestamp)
        })
    }

    fun getBuildHistory(): List<BuildHistoryRecord> {
        val list = mutableListOf<BuildHistoryRecord>()
        readableDatabase.rawQuery(
            "SELECT id, project_name, version_name, status, duration_sec, summary, checksum, created_at FROM build_history ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    BuildHistoryRecord(
                        id = c.getLong(0),
                        projectName = c.getString(1),
                        versionName = c.getString(2),
                        status = c.getString(3),
                        durationSec = c.getInt(4),
                        summary = c.getString(5),
                        checksum = c.getString(6),
                        timestamp = c.getLong(7)
                    )
                )
            }
        }
        return list
    }

    fun listTables(): List<String> {
        val tables = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' ORDER BY name",
            null
        ).use { c ->
            while (c.moveToNext()) tables.add(c.getString(0))
        }
        return tables
    }

    fun createUserTable(tableName: String, columnsSpec: String) {
        val safeTable = tableName.trim().replace(Regex("[^A-Za-z0-9_]"), "")
        require(safeTable.isNotEmpty()) { "Invalid table name" }
        val cols = columnsSpec.split(",")
            .map { it.trim().replace(Regex("[^A-Za-z0-9_]"), "") }
            .filter { it.isNotEmpty() && !it.equals("id", true) }
        val colSql = if (cols.isEmpty()) "value TEXT" else cols.joinToString(", ") { "$it TEXT NOT NULL DEFAULT ''" }
        writableDatabase.execSQL("CREATE TABLE IF NOT EXISTS $safeTable (id INTEGER PRIMARY KEY AUTOINCREMENT, $colSql)")
    }

    fun getTableColumns(tableName: String): List<String> {
        val safe = tableName.replace(Regex("[^A-Za-z0-9_]"), "")
        val cols = mutableListOf<String>()
        readableDatabase.rawQuery("PRAGMA table_info($safe)", null).use { c ->
            while (c.moveToNext()) cols.add(c.getString(1))
        }
        return cols
    }

    fun getTableRows(tableName: String): List<Map<String, String>> {
        val safe = tableName.replace(Regex("[^A-Za-z0-9_]"), "")
        val rows = mutableListOf<Map<String, String>>()
        readableDatabase.rawQuery("SELECT * FROM $safe ORDER BY id DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) {
                val map = linkedMapOf<String, String>()
                for (i in 0 until c.columnCount) {
                    map[c.getColumnName(i)] = c.getString(i) ?: ""
                }
                rows.add(map)
            }
        }
        return rows
    }

    fun insertRow(tableName: String, values: Map<String, String>) {
        val safe = tableName.replace(Regex("[^A-Za-z0-9_]"), "")
        val cv = ContentValues()
        values.forEach { (k, v) -> if (!k.equals("id", true)) cv.put(k, v) }
        writableDatabase.insertOrThrow(safe, null, cv)
    }

    fun deleteRow(tableName: String, rowId: String) {
        val safe = tableName.replace(Regex("[^A-Za-z0-9_]"), "")
        writableDatabase.delete(safe, "id = ?", arrayOf(rowId))
    }

    fun backupTableToJson(tableName: String): File {
        val rows = getTableRows(tableName)
        val arr = JSONArray()
        rows.forEach { r ->
            val obj = JSONObject()
            r.forEach { (k, v) -> obj.put(k, v) }
            arr.put(obj)
        }
        val outDir = File(context.filesDir, "db_backups").apply { mkdirs() }
        val file = File(outDir, "${tableName}_backup.json")
        file.writeText(arr.toString(2))
        return file
    }

    fun restoreTableFromJson(tableName: String): Int {
        val file = File(File(context.filesDir, "db_backups"), "${tableName}_backup.json")
        if (!file.exists()) return 0
        val arr = JSONArray(file.readText())
        var restored = 0
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val map = linkedMapOf<String, String>()
            obj.keys().forEach { k -> if (!k.equals("id", true)) map[k] = obj.optString(k, "") }
            if (map.isNotEmpty()) {
                insertRow(tableName, map)
                restored++
            }
        }
        return restored
    }
}

package dev.loklifay.kitsu.data.local

import android.database.sqlite.SQLiteDatabase
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A database file exactly as schema [version] exported it (tables, indices, the FTS sync triggers and
 * Room's own table), for a migration test to open with Room, which migrates and validates it.
 */
internal fun SQLiteDatabase.createSchema(version: Int) {
    val path = "schemas/dev.loklifay.kitsu.data.local.KitsuDatabase/$version.json"
    val schema = Json.parseToJsonElement(File(path).readText()).jsonObject.getValue("database").jsonObject
    for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
        val table = entity.text("tableName")
        execSQL(entity.text("createSql").replace(TABLE_NAME, table))
        entity["indices"]?.jsonArray?.forEach { index ->
            execSQL(index.jsonObject.text("createSql").replace(TABLE_NAME, table))
        }
        entity["contentSyncTriggers"]?.jsonArray?.forEach { execSQL(it.jsonPrimitive.content) }
    }
    schema.getValue("setupQueries").jsonArray.forEach { execSQL(it.jsonPrimitive.content) }
    this.version = version
}

private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

private const val TABLE_NAME = "\${TABLE_NAME}"

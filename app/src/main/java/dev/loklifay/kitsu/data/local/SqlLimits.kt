package dev.loklifay.kitsu.data.local

/**
 * How many ids one `IN (...)` may carry; SQLite's variable limit is 999 before 3.32.
 */
internal const val SQL_BIND_CHUNK = 900

/** [value] as an SQL literal, for lists longer than the variable limit. SQLite ends a statement at a NUL. */
internal fun sqlText(value: String): String = if ('\u0000' in value) {
    "CAST(x'${value.encodeToByteArray().toHexString()}' AS TEXT)"
} else {
    "'" + value.replace("'", "''") + "'"
}

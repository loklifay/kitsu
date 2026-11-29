package dev.loklifay.kitsu.data.local

/**
 * How many ids one `IN (...)` may carry; SQLite's variable limit is 999 before 3.32.
 */
internal const val SQL_BIND_CHUNK = 900

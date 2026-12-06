package dev.loklifay.kitsu.data.local

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v6: `scrobble_queue` drops `retry_count` and keeps the listen's duration in milliseconds. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(connection: SQLiteConnection) {
        // SQLite on minSdk 26 has no DROP COLUMN, so the table is rebuilt.
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `_new_scrobble_queue` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, `duration_ms` INTEGER, " +
                "`timestamp` INTEGER NOT NULL, `created_at` INTEGER NOT NULL, `recording_mbid` TEXT, " +
                "`release_mbid` TEXT, `release_group_mbid` TEXT, `track_mbid` TEXT, `artist_mbids` TEXT, " +
                "`work_mbids` TEXT)",
        )
        connection.execSQL(
            "INSERT INTO `_new_scrobble_queue` (`id`, `title`, `artist`, `album`, `duration_ms`, `timestamp`, " +
                "`created_at`, `recording_mbid`, `release_mbid`, `release_group_mbid`, `track_mbid`, " +
                "`artist_mbids`, `work_mbids`) " +
                "SELECT `id`, `title`, `artist`, `album`, `duration_seconds` * 1000, `timestamp`, `created_at`, " +
                "`recording_mbid`, `release_mbid`, `release_group_mbid`, `track_mbid`, `artist_mbids`, " +
                "`work_mbids` FROM `scrobble_queue`",
        )
        connection.execSQL("DROP TABLE `scrobble_queue`")
        connection.execSQL("ALTER TABLE `_new_scrobble_queue` RENAME TO `scrobble_queue`")
    }
}

/** Every hand-written migration, for the app's database builder and the migration tests. */
val MIGRATIONS = arrayOf(MIGRATION_5_6)

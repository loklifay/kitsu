package dev.loklifay.kitsu.data.local

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v4 marks which listens were plays (`countsAsHeard`); existing history is marked by the same rule. */
class HistoryPlaysMigration : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        connection.execSQL(
            "UPDATE playback_history SET heard = CASE " +
                "WHEN duration_played >= 240000 THEN 1 " +
                "WHEN duration_played * 2 >= (SELECT duration FROM tracks WHERE tracks.id = track_id) " +
                "AND (SELECT duration FROM tracks WHERE tracks.id = track_id) > 0 THEN 1 " +
                "ELSE 0 END",
        )
    }
}

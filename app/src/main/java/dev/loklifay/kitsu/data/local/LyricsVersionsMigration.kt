package dev.loklifay.kitsu.data.local

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v3 tells song versions apart in `lyrics_cache` by rebuilding the table; the FTS index is rebuilt after it. */
class LyricsVersionsMigration : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        connection.execSQL("INSERT INTO lyrics_fts(lyrics_fts) VALUES('rebuild')")
    }
}

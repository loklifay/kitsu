package dev.loklifay.kitsu.data.local

import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** v5 takes the year from the file when MediaStore has none (a Vorbis `DATE`): rows without one are read again. */
class FileYearMigration : AutoMigrationSpec {
    override fun onPostMigrate(connection: SQLiteConnection) {
        connection.execSQL("UPDATE tracks SET extended_tags_modified = NULL WHERE year IS NULL")
    }
}

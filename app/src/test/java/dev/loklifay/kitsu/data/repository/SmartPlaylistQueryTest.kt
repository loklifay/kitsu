package dev.loklifay.kitsu.data.repository

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleMatch
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.RuleSortField
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import dev.loklifay.kitsu.domain.model.creditedArtists
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Rules are translated into SQL, so the generated statement runs against a real SQLite file. */
class SmartPlaylistQueryTest {

    private val now = 1_700_000_000_000L

    private lateinit var dbFile: File
    private lateinit var db: SQLiteConnection

    @BeforeEach
    fun setUp() {
        dbFile = File.createTempFile("kitsu-smart", ".db").also { it.delete() }
        db = BundledSQLiteDriver().open(dbFile.absolutePath)
        db.execSQL(TRACKS_DDL)
        db.execSQL(TRACK_STATS_DDL)
        db.execSQL(ARTISTS_DDL)
        db.execSQL(TRACK_ARTISTS_DDL)
    }

    @AfterEach
    fun tearDown() {
        db.close()
        dbFile.delete()
    }

    @Suppress("LongParameterList")
    private fun insertTrack(
        id: Long,
        title: String = "Track $id",
        artist: String = "Artist",
        albumArtist: String? = null,
        album: String? = "Album",
        genre: String? = "Rock",
        year: Int? = 2021,
        durationSec: Long = 180,
        playCount: Int = 0,
        favorite: Boolean = false,
        addedDaysAgo: Long = 0,
        lastPlayedDaysAgo: Long? = null,
        bitrateKbps: Int? = 320,
        fileName: String = "song.mp3",
        hidden: Boolean = false,
    ) {
        val statement = db.prepare(
            "INSERT INTO tracks (id, title, artist, album_artist, album, genre, year, duration, file_path, " +
                "file_name, file_size, bitrate, is_favorite, date_added, date_modified, is_hidden) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, 0, ?)",
        )
        statement.use {
            it.bindLong(1, id)
            it.bindText(2, title)
            it.bindText(3, artist)
            if (albumArtist == null) it.bindNull(4) else it.bindText(4, albumArtist)
            if (album == null) it.bindNull(5) else it.bindText(5, album)
            if (genre == null) it.bindNull(6) else it.bindText(6, genre)
            if (year == null) it.bindNull(7) else it.bindLong(7, year.toLong())
            it.bindLong(8, TimeUnit.SECONDS.toMillis(durationSec))
            it.bindText(9, "/music/$id-$fileName")
            it.bindText(10, fileName)
            if (bitrateKbps == null) it.bindNull(11) else it.bindLong(11, bitrateKbps * 1000L)
            it.bindLong(12, if (favorite) 1 else 0)
            it.bindLong(13, now - TimeUnit.DAYS.toMillis(addedDaysAgo))
            it.bindLong(14, if (hidden) 1 else 0)
            it.step()
        }
        writeSortKeys(id, title, artist, album)
        linkArtists(id, artist)
        // A track nobody has played has no stats row at all, which is what the LEFT JOIN is for.
        if (playCount == 0 && lastPlayedDaysAgo == null) return
        db.prepare(
            "INSERT INTO track_stats (track_id, play_count, last_played_at, saved_position) VALUES (?, ?, ?, 0)",
        ).use {
            it.bindLong(1, id)
            it.bindLong(2, playCount.toLong())
            if (lastPlayedDaysAgo == null) {
                it.bindNull(3)
            } else {
                it.bindLong(3, now - TimeUnit.DAYS.toMillis(lastPlayedDaysAgo))
            }
            it.step()
        }
    }

    /** As the scanner links them: every artist the credit names. */
    private fun linkArtists(trackId: Long, credit: String) {
        creditedArtists(credit).forEachIndexed { position, name ->
            db.prepare("INSERT OR IGNORE INTO artists (name) VALUES (?)").use {
                it.bindText(1, name)
                it.step()
            }
            db.prepare(
                "INSERT INTO track_artists (track_id, artist_id, position) SELECT ?, id, ? FROM artists WHERE name = ?",
            ).use {
                it.bindLong(1, trackId)
                it.bindLong(2, position.toLong())
                it.bindText(3, name)
                it.step()
            }
        }
    }

    private fun matchingIds(
        group: SmartPlaylistRuleGroup,
        composers: ComposerIndex? = null,
        columns: String = "tracks.*",
    ): List<Long> {
        val query = buildSmartQuery(group, now, composers, columns)
        return db.prepare(query.sql).use { statement ->
            query.args.forEachIndexed { index, arg ->
                when (arg) {
                    is Long -> statement.bindLong(index + 1, arg)
                    else -> statement.bindText(index + 1, arg.toString())
                }
            }
            buildList {
                while (statement.step()) add(statement.getLong(0))
            }
        }
    }

    private fun groupOf(vararg rules: SmartPlaylistRule, match: RuleMatch = RuleMatch.ALL) =
        SmartPlaylistRuleGroup(root = SmartRuleGroup(match, rules.toList()))

    @Test
    fun `text rules fold case for cyrillic as well as latin`() {
        insertTrack(1, genre = "Рок")
        insertTrack(2, genre = "Synthwave")
        insertTrack(3, genre = "ROCK")

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.GENRE, RuleOperator.CONTAINS, "рОк"))),
        )
        assertEquals(
            listOf(3L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "rock"))),
        )
    }

    @Test
    fun `glob wildcards in a value are matched literally`() {
        insertTrack(1, title = "100*")
        insertTrack(2, title = "1000")

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.TITLE, RuleOperator.ENDS_WITH, "*"))),
        )
    }

    @Test
    fun `duration rules are entered in seconds`() {
        insertTrack(1, durationSec = 120)
        insertTrack(2, durationSec = 400)

        assertEquals(
            listOf(2L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.DURATION, RuleOperator.GREATER_THAN, "300"))),
        )
    }

    @Test
    fun `bitrate rules are entered in kbps`() {
        insertTrack(1, bitrateKbps = 128)
        insertTrack(2, bitrateKbps = 320)
        insertTrack(3, bitrateKbps = null)

        assertEquals(
            listOf(2L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.BITRATE, RuleOperator.GREATER_THAN, "256"))),
        )
    }

    @Test
    fun `composer and tempo rules read the extended tags`() {
        insertTrack(1)
        insertTrack(2)
        insertTrack(3)
        setExtended(1, composer = "Иоганн Себастьян Бах", bpm = 120)
        setExtended(2, composer = null, bpm = 90)

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.COMPOSER, RuleOperator.CONTAINS, "бах"))),
        )
        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.BPM, RuleOperator.BETWEEN, "100", secondValue = "130"))),
        )
    }

    @Test
    fun `a composer rule matches every spelling the sort tag ties together`() {
        insertTrack(1)
        insertTrack(2)
        insertTrack(3)
        insertTrack(4)
        setExtended(1, composer = "Bach")
        setExtended(2, composer = "J. S. Bach")
        setExtended(3, composer = "C. P. E. Bach")
        setExtended(4, composer = "Gounod")
        val composers = ComposerIndex(
            listOf(
                ComposerRow("Bach", composerSort = "Bach, Johann Sebastian", trackCount = 1),
                ComposerRow("J. S. Bach", composerSort = "Bach, Johann Sebastian", trackCount = 1),
                ComposerRow("C. P. E. Bach", composerSort = null, trackCount = 1),
                ComposerRow("Gounod", composerSort = null, trackCount = 1),
            ),
        )

        assertEquals(
            listOf(1L, 2L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.COMPOSER, RuleOperator.EQUALS, "bach")), composers),
        )
        assertEquals(
            listOf(3L, 4L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.COMPOSER, RuleOperator.NOT_EQUALS, "Bach")), composers),
        )
    }

    /** Old platforms bind 999 variables at most; wide composer rules can ask for over a thousand. */
    @Test
    fun `composer spellings do not count against the bound variables`() {
        insertTrack(1)
        setExtended(1, composer = "O'Brien 499")
        val composers = ComposerIndex(
            List(500) { ComposerRow("O'Brien $it", composerSort = "O'Brien", trackCount = 1) } +
                List(500) { ComposerRow("Bach $it", composerSort = "Bach", trackCount = 1) },
        )
        val group = groupOf(
            SmartPlaylistRule(RuleField.COMPOSER, RuleOperator.EQUALS, "o'brien 0"),
            SmartPlaylistRule(RuleField.COMPOSER, RuleOperator.EQUALS, "bach 0"),
            match = RuleMatch.ANY,
        )

        assertEquals(2, buildSmartQuery(group, now, composers).args.size)
        assertEquals(listOf(1L), matchingIds(group, composers))
    }

    @Test
    fun `sorting by tempo puts the untagged first, as a zero`() {
        insertTrack(1)
        insertTrack(2)
        insertTrack(3)
        setExtended(1, bpm = 140)
        setExtended(2, bpm = 90)

        val group = SmartPlaylistRuleGroup(sortField = RuleSortField.BPM, sortAscending = true)
        assertEquals(listOf(3L, 2L, 1L), matchingIds(group))
    }

    @Test
    fun `in the last N days filters by date added`() {
        insertTrack(1, addedDaysAgo = 3)
        insertTrack(2, addedDaysAgo = 100)

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.DATE_ADDED, RuleOperator.IN_LAST_DAYS, "30"))),
        )
        assertEquals(
            listOf(2L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.DATE_ADDED, RuleOperator.NOT_IN_LAST_DAYS, "30"))),
        )
    }

    @Test
    fun `a never played track only matches not-in-the-last-days`() {
        insertTrack(1, lastPlayedDaysAgo = 2)
        insertTrack(2, lastPlayedDaysAgo = null)

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.LAST_PLAYED, RuleOperator.IN_LAST_DAYS, "7"))),
        )
        assertEquals(
            listOf(2L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.LAST_PLAYED, RuleOperator.NOT_IN_LAST_DAYS, "7"))),
        )
    }

    @Test
    fun `between accepts bounds in any order`() {
        insertTrack(1, year = 2015)
        insertTrack(2, year = 2022)

        assertEquals(
            listOf(2L),
            matchingIds(
                groupOf(SmartPlaylistRule(RuleField.YEAR, RuleOperator.BETWEEN, "2023", secondValue = "2020")),
            ),
        )
    }

    @Test
    fun `favorite rule reads the boolean flag`() {
        insertTrack(1, favorite = true)
        insertTrack(2, favorite = false)

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.IS_FAVORITE, RuleOperator.EQUALS, "true"))),
        )
    }

    @Test
    fun `format rule reads the file extension`() {
        insertTrack(1, fileName = "song.flac")
        insertTrack(2, fileName = "song.mp3")
        insertTrack(3, fileName = "no-extension")

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.FORMAT, RuleOperator.EQUALS, "FLAC"))),
        )
        assertEquals(
            listOf(3L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.FORMAT, RuleOperator.EQUALS, ""))),
        )
    }

    @Test
    fun `album artist falls back to the track artist`() {
        insertTrack(1, artist = "Metallica", albumArtist = null)
        insertTrack(2, artist = "Nirvana", albumArtist = "Various")

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.ALBUM_ARTIST, RuleOperator.EQUALS, "Metallica"))),
        )
    }

    @Test
    fun `a missing text column is treated as an empty string`() {
        insertTrack(1, album = null)
        insertTrack(2, album = "Ride the Lightning")

        assertEquals(
            listOf(1L),
            matchingIds(groupOf(SmartPlaylistRule(RuleField.ALBUM, RuleOperator.NOT_CONTAINS, "Lightning"))),
        )
    }

    @Test
    fun `hidden tracks never match`() {
        insertTrack(1, hidden = true)
        insertTrack(2, hidden = false)

        assertEquals(listOf(2L), matchingIds(SmartPlaylistRuleGroup()))
    }

    @Test
    fun `nested groups combine with brackets`() {
        insertTrack(1, genre = "Rock", year = 2022, playCount = 1)
        insertTrack(2, genre = "Rock", year = 2001, playCount = 90)
        insertTrack(3, genre = "Rock", year = 2001, playCount = 2)
        insertTrack(4, genre = "Jazz", year = 2022, playCount = 90)

        // Rock AND (year > 2020 OR plays > 50)
        val group = SmartPlaylistRuleGroup(
            root = SmartRuleGroup(
                match = RuleMatch.ALL,
                children = listOf(
                    SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "Rock"),
                    SmartRuleGroup(
                        match = RuleMatch.ANY,
                        children = listOf(
                            SmartPlaylistRule(RuleField.YEAR, RuleOperator.GREATER_THAN, "2020"),
                            SmartPlaylistRule(RuleField.PLAY_COUNT, RuleOperator.GREATER_THAN, "50"),
                        ),
                    ),
                ),
            ),
        )

        assertEquals(listOf(1L, 2L), matchingIds(group))
    }

    @Test
    fun `an artist rule finds the tracks that artist only features on`() {
        insertTrack(1, artist = "Daft Punk")
        insertTrack(2, artist = "The Weeknd feat. Daft Punk")
        insertTrack(3, artist = "The Weeknd")

        val rule = SmartPlaylistRule(RuleField.ARTIST, RuleOperator.EQUALS, "daft punk")

        assertEquals(listOf(1L, 2L), matchingIds(groupOf(rule)))
    }

    @Test
    fun `excluding an artist excludes the tracks they feature on`() {
        insertTrack(1, artist = "Daft Punk")
        insertTrack(2, artist = "The Weeknd feat. Daft Punk")
        insertTrack(3, artist = "The Weeknd")

        val rule = SmartPlaylistRule(RuleField.ARTIST, RuleOperator.NOT_EQUALS, "Daft Punk")

        assertEquals(listOf(3L), matchingIds(groupOf(rule)))
    }

    @Test
    fun `the credit as tagged still matches as a whole`() {
        insertTrack(1, artist = "The Weeknd feat. Daft Punk")

        val rule = SmartPlaylistRule(RuleField.ARTIST, RuleOperator.CONTAINS, "weeknd feat")

        assertEquals(listOf(1L), matchingIds(groupOf(rule)))
    }

    @Test
    fun `a none group excludes everything it matches`() {
        insertTrack(1, artist = "Nickelback")
        insertTrack(2, artist = "Tool")
        insertTrack(3, artist = "Creed")

        val group = SmartPlaylistRuleGroup(
            root = SmartRuleGroup(
                match = RuleMatch.NONE,
                children = listOf(
                    SmartPlaylistRule(RuleField.ARTIST, RuleOperator.EQUALS, "Nickelback"),
                    SmartPlaylistRule(RuleField.ARTIST, RuleOperator.EQUALS, "Creed"),
                ),
            ),
        )

        assertEquals(listOf(2L), matchingIds(group))
    }

    @Test
    fun `legacy flat rules keep working`() {
        insertTrack(1, genre = "Rock")
        insertTrack(2, genre = "Jazz")
        insertTrack(3, genre = "Pop")

        val legacy = SmartPlaylistRuleGroup(
            rules = listOf(
                SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "Rock"),
                SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "Jazz"),
            ),
            combinator = dev.loklifay.kitsu.domain.model.RuleCombinator.OR,
        )

        assertEquals(listOf(1L, 2L), matchingIds(legacy))
    }

    @Test
    fun `an empty rule set matches everything`() {
        insertTrack(1)
        insertTrack(2)

        assertEquals(listOf(1L, 2L), matchingIds(SmartPlaylistRuleGroup()))
    }

    @Test
    fun `numeric sorting and the limit are applied by SQL`() {
        insertTrack(1, playCount = 5)
        insertTrack(2, playCount = 50)
        insertTrack(3, playCount = 1)

        val group = SmartPlaylistRuleGroup(sortField = RuleSortField.PLAY_COUNT, sortAscending = false, limit = 2)
        assertEquals(listOf(2L, 1L), matchingIds(group))
    }

    @Test
    fun `text sorting folds Cyrillic case and Ё, and the limit follows it`() {
        insertTrack(1, title = "яблоко")
        insertTrack(2, title = "Ёлка")
        insertTrack(3, title = "Арбуз")
        insertTrack(4, title = "дыня")
        insertTrack(5, title = "Жук")

        val group = SmartPlaylistRuleGroup(sortField = RuleSortField.TITLE, sortAscending = true, limit = 4)
        assertEquals(listOf(3L, 4L, 2L, 5L), matchingIds(group))
    }

    @Test
    fun `the ids alone come back in the same order and under the same limit as the rows`() {
        insertTrack(1, playCount = 5, genre = "Rock")
        insertTrack(2, playCount = 50, genre = "Rock")
        insertTrack(3, playCount = 1, genre = "Jazz")
        insertTrack(4, playCount = 9, genre = "Rock")

        val group = groupOf(SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "rock"))
            .copy(sortField = RuleSortField.PLAY_COUNT, sortAscending = false, limit = 2)
        assertEquals(listOf(2L, 4L), matchingIds(group, columns = "tracks.id"))
        assertEquals(matchingIds(group), matchingIds(group, columns = "tracks.id"))
    }

    private fun setExtended(id: Long, composer: String? = null, bpm: Int? = null) {
        db.prepare("UPDATE tracks SET composer = ?, bpm = ? WHERE id = ?").use {
            if (composer == null) it.bindNull(1) else it.bindText(1, composer)
            if (bpm == null) it.bindNull(2) else it.bindLong(2, bpm.toLong())
            it.bindLong(3, id)
            it.step()
        }
    }

    /** What the DAO writes beside every row; this test inserts through raw SQL. */
    private fun writeSortKeys(id: Long, title: String, artist: String, album: String?) {
        db.prepare("UPDATE tracks SET title_key = ?, artist_key = ?, album_key = ? WHERE id = ?").use {
            it.bindText(1, title.toSortKey())
            it.bindText(2, artist.toSortKey())
            if (album == null) it.bindNull(3) else it.bindText(3, album.toSortKey())
            it.bindLong(4, id)
            it.step()
        }
    }

    private companion object {
        const val TRACKS_DDL =
            "CREATE TABLE IF NOT EXISTS `tracks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album_artist` TEXT, `album` TEXT, " +
                "`album_id` INTEGER, `genre` TEXT, `year` INTEGER, `track_number` INTEGER, " +
                "`disc_number` INTEGER, `duration` INTEGER NOT NULL, `file_path` TEXT NOT NULL, " +
                "`file_name` TEXT NOT NULL, `file_size` INTEGER NOT NULL, `mime_type` TEXT, " +
                "`bitrate` INTEGER, `sample_rate` INTEGER, `bits_per_sample` INTEGER, `artwork_uri` TEXT, " +
                "`folder_id` INTEGER, `is_favorite` INTEGER NOT NULL, `date_added` INTEGER NOT NULL, " +
                "`date_modified` INTEGER NOT NULL, `silence_start_ms` INTEGER, `silence_end_ms` INTEGER, " +
                "`is_hidden` INTEGER NOT NULL DEFAULT 0, `title_key` TEXT NOT NULL DEFAULT '', " +
                "`artist_key` TEXT NOT NULL DEFAULT '', `album_key` TEXT, `composer` TEXT, `conductor` TEXT, " +
                "`work` TEXT, `bpm` INTEGER)"

        const val ARTISTS_DDL =
            "CREATE TABLE IF NOT EXISTS `artists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL UNIQUE)"
        const val TRACK_ARTISTS_DDL =
            "CREATE TABLE IF NOT EXISTS `track_artists` (`track_id` INTEGER NOT NULL, `artist_id` INTEGER NOT NULL, " +
                "`position` INTEGER NOT NULL, PRIMARY KEY(`track_id`, `artist_id`))"
        const val TRACK_STATS_DDL =
            "CREATE TABLE IF NOT EXISTS `track_stats` (`track_id` INTEGER PRIMARY KEY NOT NULL, " +
                "`play_count` INTEGER NOT NULL, `last_played_at` INTEGER, `saved_position` INTEGER NOT NULL)"
    }
}

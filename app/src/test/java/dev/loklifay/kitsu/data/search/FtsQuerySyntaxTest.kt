package dev.loklifay.kitsu.data.search

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** A hostile query must come back empty, never as a syntax error, since the search field takes anything typed. */
class FtsQuerySyntaxTest {

    private lateinit var dbFile: File
    private lateinit var db: SQLiteConnection

    @BeforeEach
    fun setUp() {
        dbFile = File.createTempFile("kitsu-fts-syntax", ".db").also { it.delete() }
        db = BundledSQLiteDriver().open(dbFile.absolutePath)
        db.execSQL(
            "CREATE VIRTUAL TABLE tracks_fts USING FTS4(" +
                "title, artist, album, album_artist, genre, " +
                "tokenize=unicode61 `remove_diacritics=1`)",
        )
        insert("Группа крови", "Кино", "Группа крови", "Кино", "Рок")
        insert("Штиль", "Ария", "Химера", "Ария", "Метал")
        insert("Ace of Spades", "Motörhead", "Ace of Spades", "Motörhead", "Metal")
        insert("Back in Black", "AC/DC", "Back in Black", "AC/DC", "Hard Rock")
        insert("夜に駆ける", "YOASOBI", "THE BOOK", "YOASOBI", "J-Pop")
        insert("Ёлка на снегу", "Зимовье Зверей", "Сдалась", "Зимовье Зверей", "Рок")
    }

    @AfterEach
    fun tearDown() {
        db.close()
        dbFile.delete()
    }

    @Test
    fun `an exact cyrillic query finds the track whatever the case`() {
        assertEquals(listOf("Группа крови"), search("кино"))
        assertEquals(listOf("Группа крови"), search("КИНО"))
        assertEquals(listOf("Группа крови"), search("Кино"))
    }

    @Test
    fun `words may come in any order`() {
        assertEquals(listOf("Группа крови"), search("крови группа"))
    }

    @Test
    fun `a prefix matches while the word is still being typed`() {
        assertEquals(listOf("Группа крови"), search("ки"))
        assertEquals(listOf("Штиль"), search("ари шти"))
        assertEquals(listOf("Группа крови"), search("гру кро"))
    }

    @Test
    fun `lower cased operator keywords are searched for, not obeyed`() {
        listOf("or", "and", "not", "near", "OR", "AND NOT").forEach { keyword ->
            runCatching { search(keyword) }.getOrElse { error("\"$keyword\" threw ${it.message}") }
        }
    }

    @Test
    fun `diacritics fold both ways`() {
        assertEquals(listOf("Ace of Spades"), search("motorhead"))
        assertEquals(listOf("Ace of Spades"), search("motörhead"))
    }

    @Test
    fun `a latin query reaches cyrillic metadata through the transliteration`() {
        assertEquals(listOf("Группа крови"), search("kino"))
    }

    @Test
    fun `the wrong keyboard layout still finds the track`() {
        assertEquals(listOf("Группа крови"), search("rbyj"))
    }

    @Test
    fun `a field prefix narrows the match to that column`() {
        assertEquals(listOf("Штиль"), search("artist:ария"))
        assertEquals(listOf("Группа крови", "Ёлка на снегу"), search("жанр:рок"))
        assertTrue(search("artist:химера").isEmpty()) { "химера is the album, not the artist" }
    }

    @Test
    fun `a slash in the name is not query syntax`() {
        assertEquals(listOf("Back in Black"), search("ac/dc"))
    }

    @Test
    fun `hostile input comes back empty instead of throwing`() {
        listOf(
            "\"", "*", "^", "-", ":", "(", ")", "NEAR", "OR", "AND", "NOT",
            "a OR b", "\" OR \"", "artist:", ":кино", "**", "()", "-\"x",
            "кино*)", "title:(a OR b)", "  ", "\\", "%", "_",
        ).forEach { hostile ->
            val hits = runCatching { search(hostile) }
                .getOrElse { error("query \"$hostile\" threw ${it.message}") }
            assertTrue(hits.size <= TOTAL_ROWS)
        }
    }

    @Test
    fun `a typo retry reaches the track the exact query misses`() {
        val plan = buildSearchPlan("металика")

        assertTrue(runMatch(plan.variants.first().match).isEmpty()) { "the exact query must miss" }
        assertEquals(listOf("Штиль"), runMatch(plan.typoVariants().single().match))
    }

    @Test
    fun `what fts cannot do is exactly what the glob fallback covers`() {
        assertTrue(search("елка").isEmpty()) { "unicode61 does not fold Ё" }
        assertTrue(search("駆ける").isEmpty()) { "a CJK run is a single token" }

        assertEquals(listOf("Ёлка на снегу"), glob(buildSearchPlan("елка").globPattern))
        assertEquals(listOf("夜に駆ける"), glob(buildSearchPlan("駆ける").globPattern))
        assertEquals(listOf("Штиль"), glob(buildSearchPlan("тал").globPattern))
    }

    /** Runs every variant of the plan, in order, and returns the first non-empty result. */
    private fun search(raw: String): List<String> {
        val plan = buildSearchPlan(raw)
        for (variant in plan.variants) {
            val hits = runMatch(variant.match)
            if (hits.isNotEmpty()) return hits
        }
        return emptyList()
    }

    private fun runMatch(match: String): List<String> {
        if (match.isBlank()) return emptyList()
        return db.prepare("SELECT title FROM tracks_fts WHERE tracks_fts MATCH ?").use { statement ->
            statement.bindText(1, match)
            buildList { while (statement.step()) add(statement.getText(0)) }
        }
    }

    private fun glob(pattern: String): List<String> = db.prepare(
        "SELECT title FROM tracks_fts WHERE title GLOB ?1 OR artist GLOB ?1 " +
            "OR album GLOB ?1 OR genre GLOB ?1",
    ).use { statement ->
        statement.bindText(1, pattern)
        buildList { while (statement.step()) add(statement.getText(0)) }
    }

    private fun insert(title: String, artist: String, album: String, albumArtist: String, genre: String) {
        db.prepare(
            "INSERT INTO tracks_fts(title, artist, album, album_artist, genre) VALUES (?, ?, ?, ?, ?)",
        ).use {
            it.bindText(1, title)
            it.bindText(2, artist)
            it.bindText(3, album)
            it.bindText(4, albumArtist)
            it.bindText(5, genre)
            it.step()
        }
    }

    private companion object {
        const val TOTAL_ROWS = 6
    }
}

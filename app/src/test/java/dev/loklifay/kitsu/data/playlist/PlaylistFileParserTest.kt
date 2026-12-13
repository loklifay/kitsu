package dev.loklifay.kitsu.data.playlist

import java.nio.charset.Charset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaylistFileParserTest {

    // ── M3U ────────────────────────────────────────────────────────────────────

    @Test
    fun `m3u keeps the path and the metadata from EXTINF`() {
        val parsed = parse(
            "mix.m3u",
            """
            #EXTM3U
            #EXTINF:245,Кино - Группа крови
            /storage/emulated/0/Music/kino.mp3
            #EXTINF:280,Ария - Штиль
            /storage/emulated/0/Music/aria.mp3
            """.trimIndent(),
        )

        assertEquals(PlaylistFileFormat.M3U, parsed.format)
        assertEquals(2, parsed.entries.size)
        assertEquals("Кино", parsed.entries[0].artist)
        assertEquals("Группа крови", parsed.entries[0].title)
        assertEquals(245_000L, parsed.entries[0].durationMs)
        assertEquals("/storage/emulated/0/Music/kino.mp3", parsed.entries[0].filePath)
    }

    @Test
    fun `m3u without EXTINF still yields the paths`() {
        val parsed = parse("mix.m3u", "a.mp3\nb.mp3\n")

        assertEquals(listOf("a.mp3", "b.mp3"), parsed.entries.map { it.filePath })
        assertNull(parsed.entries.first().title)
    }

    @Test
    fun `unknown comment lines are skipped`() {
        val parsed = parse("mix.m3u", "#EXTM3U\n#PLAYLIST:Mix\n#EXTALB:Album\nsong.mp3\n")

        assertEquals(1, parsed.entries.size)
    }

    @Test
    fun `crlf line endings are handled`() {
        val parsed = parse("mix.m3u", "#EXTM3U\r\n#EXTINF:10,A - B\r\nsong.mp3\r\n")

        assertEquals("song.mp3", parsed.entries.single().filePath)
        assertEquals("B", parsed.entries.single().title)
    }

    @Test
    fun `a windows-1251 playlist is decoded, not mangled`() {
        val bytes = "#EXTM3U\n#EXTINF:10,Кино - Звезда\nD:\\Музыка\\kino.mp3\n"
            .toByteArray(Charset.forName("windows-1251"))

        val parsed = parsePlaylistFile("список.m3u", bytes)

        assertEquals("Кино", parsed.entries.single().artist)
        assertEquals("D:\\Музыка\\kino.mp3", parsed.entries.single().filePath)
    }

    @Test
    fun `the playlist name comes from the file name`() {
        assertEquals("My Best Mix", parse("My_Best_Mix.m3u8", "a.mp3").name)
        assertEquals("mix", parse("/tmp/downloads/mix.m3u", "a.mp3").name)
    }

    // ── PLS ────────────────────────────────────────────────────────────────────

    @Test
    fun `pls groups its numbered keys back into entries`() {
        val parsed = parse(
            "mix.pls",
            """
            [playlist]
            File1=/music/a.mp3
            Title1=Кино - Группа крови
            Length1=245
            File2=/music/b.mp3
            Title2=Ария - Штиль
            Length2=280
            NumberOfEntries=2
            Version=2
            """.trimIndent(),
        )

        assertEquals(PlaylistFileFormat.PLS, parsed.format)
        assertEquals(listOf("/music/a.mp3", "/music/b.mp3"), parsed.entries.map { it.filePath })
        assertEquals("Штиль", parsed.entries[1].title)
        assertEquals(280_000L, parsed.entries[1].durationMs)
    }

    @Test
    fun `pls entries stay in numeric order, not file order`() {
        val parsed = parse("mix.pls", "[playlist]\nFile10=j.mp3\nFile2=b.mp3\nFile1=a.mp3\n")

        assertEquals(listOf("a.mp3", "b.mp3", "j.mp3"), parsed.entries.map { it.filePath })
    }

    // ── CSV ────────────────────────────────────────────────────────────────────

    private fun durations(header: String, vararg cells: String): List<Long?> =
        parse("list.csv", "Title,$header\n" + cells.joinToString("") { "Intro,$it\n" }).entries.map { it.durationMs }

    @Test
    fun `an exportify csv is read by its column names`() {
        val parsed = parse(
            "liked.csv",
            "Track URI,Track Name,Artist Name(s),Album Name,Album Artist Name(s)," +
                "Album Release Date,Disc Number,Track Number,Track Duration (ms),Added At\n" +
                "spotify:track:1,Группа крови,Кино,Группа крови,Кино,1988,1,1,285000,2024-01-01\n",
        )

        assertEquals(PlaylistFileFormat.CSV, parsed.format)
        val entry = parsed.entries.single()
        assertEquals("Группа крови", entry.title)
        assertEquals("Кино", entry.artist)
        assertEquals("Группа крови", entry.album)
        assertEquals(285_000L, entry.durationMs)
    }

    @Test
    fun `a unit the header names is taken over the one the number suggests`() {
        assertEquals(listOf(5_000L, 10_000L, 10_001L), durations("Track Duration (ms)", "5000", "10000", "10001"))
        assertEquals(listOf(5_000L), durations("duration_ms", "5000"))
        assertEquals(listOf(5_000L, 10_800_000L), durations("Length (seconds)", "5", "10800"))
        assertEquals(listOf(278_000L), durations("Duration (ms)", "4:38"))
    }

    @Test
    fun `a number with no unit named is milliseconds only when no track is that many seconds long`() {
        assertEquals(listOf(285_000L, 285_000L), durations("Duration", "285", "285000"))
    }

    @Test
    fun `the tunemymusic wording works too`() {
        val parsed = parse(
            "export.csv",
            "Track name,Artist name,Album,Playlist name,Type,ISRC,Duration\n" +
                "Штиль,Ария,Химера,Rock,track,X,4:38\n",
        )

        val entry = parsed.entries.single()
        assertEquals("Штиль", entry.title)
        assertEquals("Ария", entry.artist)
        assertEquals(278_000L, entry.durationMs)
    }

    @Test
    fun `a quoted field may contain the delimiter`() {
        val parsed = parse(
            "x.csv",
            "Track Name,Artist Name(s)\n\"Wanted Dead, or Alive\",\"Bon Jovi, Richie Sambora\"\n",
        )

        assertEquals("Wanted Dead, or Alive", parsed.entries.single().title)
        assertEquals("Bon Jovi, Richie Sambora", parsed.entries.single().artist)
    }

    @Test
    fun `a doubled quote is one literal quote`() {
        val parsed = parse("x.csv", "Track Name,Artist Name\n\"He said \"\"no\"\"\",A\n")

        assertEquals("He said \"no\"", parsed.entries.single().title)
    }

    @Test
    fun `a semicolon separated export is detected`() {
        val parsed = parse("x.csv", "Track Name;Artist Name;Album\nШтиль;Ария;Химера\n")

        assertEquals("Штиль", parsed.entries.single().title)
        assertEquals("Ария", parsed.entries.single().artist)
    }

    @Test
    fun `a byte order mark does not break the header`() {
        val bytes = "\uFEFFTrack Name,Artist Name\nШтиль,Ария\n".toByteArray()

        val parsed = parsePlaylistFile("x.csv", bytes)

        assertEquals("Штиль", parsed.entries.single().title)
    }

    @Test
    fun `csv is detected from the header even without the extension`() {
        val parsed = parse("export", "Track Name,Artist Name\nШтиль,Ария\n")

        assertEquals(PlaylistFileFormat.CSV, parsed.format)
    }

    @Test
    fun `uri and id columns are never read as metadata`() {
        val parsed = parse(
            "x.csv",
            "Track URI,Artist URI,Track Name,Artist Name(s)\nspotify:track:1,spotify:artist:2,Штиль,Ария\n",
        )

        assertEquals("Штиль", parsed.entries.single().title)
        assertEquals("Ария", parsed.entries.single().artist)
    }

    @Test
    fun `the album artist column does not shadow the artist`() {
        val parsed = parse(
            "x.csv",
            "Track Name,Album Artist Name(s),Artist Name(s)\nШтиль,Разные,Ария\n",
        )

        assertEquals("Ария", parsed.entries.single().artist)
    }

    @Test
    fun `a csv with no usable columns yields nothing rather than garbage`() {
        val parsed = parse("x.csv", "Foo,Bar\n1,2\n")

        assertTrue(parsed.entries.isEmpty())
    }

    @Test
    fun `blank rows are dropped`() {
        val parsed = parse("x.csv", "Track Name,Artist Name\nШтиль,Ария\n\n\n")

        assertEquals(1, parsed.entries.size)
    }

    // ── Shared ─────────────────────────────────────────────────────────────────

    @Test
    fun `artist and title are split on any dash the exporters use`() {
        assertEquals("Кино" to "Звезда", splitArtistTitle("Кино - Звезда"))
        assertEquals("Кино" to "Звезда", splitArtistTitle("Кино — Звезда"))
        assertEquals("Кино" to "Звезда", splitArtistTitle("Кино – Звезда"))
    }

    @Test
    fun `a label with no dash is all title`() {
        assertEquals(null to "Звезда по имени Солнце", splitArtistTitle("Звезда по имени Солнце"))
    }

    @Test
    fun `a dash inside the title does not steal the artist`() {
        assertEquals("AC/DC" to "Back in Black", splitArtistTitle("AC/DC - Back in Black"))
    }

    @Test
    fun `an empty file parses to an empty playlist`() {
        assertTrue(parse("mix.m3u", "").entries.isEmpty())
        assertTrue(parse("mix.csv", "").entries.isEmpty())
        assertTrue(parse("mix.pls", "[playlist]").entries.isEmpty())
    }

    private fun parse(fileName: String, content: String) = parsePlaylistFile(fileName, content.toByteArray())
}

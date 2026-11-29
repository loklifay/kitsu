package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.playlist.parsePlaylistFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A station list is an ordinary playlist whose entries happen to be URLs, so it goes through the
 * same parser; what is new is which of its lines become stations and what they end up called.
 */
class RadioImportTest {

    private fun stations(fileName: String, content: String) =
        parsePlaylistFile(fileName, content.toByteArray()).streamStations()

    @Test
    fun `an m3u of streams becomes stations named by their EXTINF`() {
        val stations = stations(
            "radio.m3u",
            """
            #EXTM3U
            #EXTINF:-1,Radio Record
            https://radio.example.com/record
            #EXTINF:-1,Nightwave Plaza
            http://plaza.example.com/mp3
            """.trimIndent(),
        )

        assertEquals(2, stations.size)
        assertEquals("Radio Record", stations[0].name)
        assertEquals("https://radio.example.com/record", stations[0].url)
        assertEquals("Nightwave Plaza", stations[1].name)
    }

    /** `Artist - Title` is how the parser reads a label, and a station keeps both halves. */
    @Test
    fun `a dash in the station name survives`() {
        val stations = stations(
            "radio.m3u",
            """
            #EXTINF:-1,Rock FM - Moscow
            https://rock.example.com/stream
            """.trimIndent(),
        )

        assertEquals("Rock FM - Moscow", stations.single().name)
    }

    @Test
    fun `a pls of streams is read the same way`() {
        val stations = stations(
            "radio.pls",
            """
            [playlist]
            NumberOfEntries=2
            File1=https://one.example.com/stream
            Title1=One FM
            File2=https://two.example.com/stream
            Title2=Two FM
            """.trimIndent(),
        )

        assertEquals(listOf("One FM", "Two FM"), stations.map { it.name })
        assertEquals("https://two.example.com/stream", stations[1].url)
    }

    /** A mixed file is not an error: the local tracks are simply not stations. */
    @Test
    fun `local files in the same list are left out`() {
        val stations = stations(
            "mixed.m3u",
            """
            #EXTINF:245,Кино - Группа крови
            /storage/emulated/0/Music/kino.mp3
            #EXTINF:-1,Radio Record
            https://radio.example.com/record
            C:\Music\other.mp3
            """.trimIndent(),
        )

        assertEquals(1, stations.size)
        assertEquals("Radio Record", stations.single().name)
    }

    /** A bare URL has no name of its own; the repository is the one that falls back to its host. */
    @Test
    fun `a line without a label yields an unnamed station`() {
        val stations = stations("radio.m3u", "https://radio.example.com/record")

        assertTrue(stations.single().name.isEmpty())
        assertEquals("https://radio.example.com/record", stations.single().url)
    }

    @Test
    fun `a playlist of only local files yields nothing`() {
        val stations = stations(
            "local.m3u",
            """
            /storage/emulated/0/Music/a.mp3
            /storage/emulated/0/Music/b.mp3
            """.trimIndent(),
        )

        assertTrue(stations.isEmpty())
    }
}

package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The lyrics pass takes every copy of a song along, so a copy with no text of its own is not left out. */
class LyricsPassGroupsTest {

    @Test
    fun `copies of one version go into the pass together, a live take apart`() {
        val tracks = listOf(
            track(1, "Song", duration = 200_000),
            track(2, "song", duration = 201_000),
            track(3, "Song", duration = 260_000),
            track(4, "Other", duration = 200_000),
        )

        val groups = lyricsPassGroups(tracks, answered = emptyMap())

        assertEquals(listOf(listOf(1L, 2L), listOf(3L), listOf(4L)), groups.map { copies -> copies.map { it.id } })
    }

    @Test
    fun `a version the cache has answered stays out of the pass`() {
        val tracks = listOf(track(1, "Song", duration = 200_000), track(2, "Song", duration = 260_000))

        val groups = lyricsPassGroups(tracks, answered = mapOf(("song" to "artist") to listOf(200_500L)))

        assertEquals(listOf(listOf(2L)), groups.map { copies -> copies.map { it.id } })
    }

    private fun track(id: Long, title: String, duration: Long) = Track(
        id = id,
        title = title,
        artist = "Artist",
        duration = duration,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1,
    )
}

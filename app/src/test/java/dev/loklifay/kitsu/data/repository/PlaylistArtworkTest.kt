package dev.loklifay.kitsu.data.repository

import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.PlaylistArtworkRow
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The auto mosaic needs at most four distinct artworks per playlist, in playlist order. */
class PlaylistArtworkTest {

    private val dao = mockk<PlaylistDao>()
    private val repository = PlaylistRepositoryImpl(dao, ImmediateTransactions, mockk(relaxed = true))

    @Test
    fun `artwork is grouped per playlist, deduplicated and capped at four`() = runTest {
        every { dao.observePlaylistArtwork(any()) } returns flowOf(
            listOf(
                PlaylistArtworkRow(1, "a.jpg"),
                PlaylistArtworkRow(1, "a.jpg"),
                PlaylistArtworkRow(1, "b.jpg"),
                PlaylistArtworkRow(1, "c.jpg"),
                PlaylistArtworkRow(1, "d.jpg"),
                PlaylistArtworkRow(1, "e.jpg"),
                PlaylistArtworkRow(2, "z.jpg"),
            ),
        )

        repository.observePlaylistArtwork().test {
            val artwork = awaitItem()
            assertEquals(listOf("a.jpg", "b.jpg", "c.jpg", "d.jpg"), artwork[1])
            assertEquals(listOf("z.jpg"), artwork[2])
            awaitComplete()
        }
    }

    @Test
    fun `a library without artwork yields no mosaics`() = runTest {
        every { dao.observePlaylistArtwork(any()) } returns flowOf(emptyList())

        repository.observePlaylistArtwork().test {
            assertEquals(emptyMap<Long, List<String>>(), awaitItem())
            awaitComplete()
        }
    }
}

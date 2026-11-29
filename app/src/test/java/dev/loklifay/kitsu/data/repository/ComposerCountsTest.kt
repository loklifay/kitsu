package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** SQL groups whole tags, so "Bach; Gounod" is split in Kotlin; a sort tag is taken only from single-composer tags. */
class ComposerCountsTest {

    @Test
    fun `a tag naming several composers counts for each`() {
        val counts = composerCounts(
            listOf(
                ComposerRow("Bach", composerSort = null, trackCount = 3),
                ComposerRow("Bach; Gounod", composerSort = null, trackCount = 1),
            ),
        )

        assertEquals(
            listOf(ComposerWithCount("Bach", null, 4), ComposerWithCount("Gounod", null, 1)),
            counts,
        )
    }

    @Test
    fun `spellings sharing a sort tag are one composer, named as most tracks spell it`() {
        val counts = composerCounts(
            listOf(
                ComposerRow("Bach", composerSort = "Bach, Johann Sebastian", trackCount = 2),
                ComposerRow("J. S. Bach", composerSort = "bach, johann sebastian", trackCount = 5),
                ComposerRow("Bach; Gounod", composerSort = null, trackCount = 1),
                ComposerRow("Bach; J. S. Bach", composerSort = null, trackCount = 1),
            ),
        )

        val bach = counts.single { "Bach" in it.spellings }
        assertEquals("J. S. Bach", bach.name)
        assertEquals(listOf("Bach", "J. S. Bach"), bach.spellings)
        // The last tag names him twice and still counts its track once.
        assertEquals(9, bach.trackCount)
    }

    @Test
    fun `a spelling without a sort tag stays a composer of its own`() {
        val counts = composerCounts(
            listOf(
                ComposerRow("Bach", composerSort = null, trackCount = 1),
                ComposerRow("J. S. Bach", composerSort = "Bach, Johann Sebastian", trackCount = 1),
            ),
        )

        assertEquals(listOf("Bach", "J. S. Bach"), counts.map { it.name })
    }

    @Test
    fun `the sort name comes from tags naming the composer alone, the most used one where they differ`() {
        val counts = composerCounts(
            listOf(
                ComposerRow("Johann Sebastian Bach", composerSort = "Bach, Johann Sebastian", trackCount = 5),
                ComposerRow("Johann Sebastian Bach", composerSort = "Bach, J. S.", trackCount = 1),
                ComposerRow("Johann Sebastian Bach; Gounod", composerSort = "Gounod & Bach", trackCount = 1),
            ),
        )

        assertEquals("Bach, Johann Sebastian", counts.first { it.name == "Johann Sebastian Bach" }.sortName)
        assertEquals(null, counts.first { it.name == "Gounod" }.sortName)
    }

    /** Room re-emits on every write to the tracks table, mostly with the same composer rows. */
    @Test
    fun `unchanged composer rows are not counted again`() = runTest {
        val bach = listOf(ComposerRow("Bach", composerSort = null, trackCount = 3))
        val trackDao = mockk<TrackDao> {
            every { observeComposerRows() } returns flowOf(bach, bach.toList(), bach + ComposerRow("Gounod", null, 1))
        }
        val repository = TrackRepositoryImpl(trackDao, graphWriter = mockk(), trackStatsDao = mockk())

        assertEquals(2, repository.getComposersWithCount().toList().size)
    }
}

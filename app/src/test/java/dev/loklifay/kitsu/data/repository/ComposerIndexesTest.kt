package dev.loklifay.kitsu.data.repository

import app.cash.turbine.test
import app.cash.turbine.turbineScope
import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** Every composer screen, tab and search reads one index, built once per change of the library's composer tags. */
@OptIn(ExperimentalCoroutinesApi::class)
class ComposerIndexesTest {

    private val bach = listOf(ComposerRow("Bach", composerSort = null, trackCount = 3))

    /** Room re-emits on every write to the tracks table, mostly with the same composer rows. */
    @Test
    fun `unchanged composer rows are not counted again`() = runTest {
        val rows = flowOf(bach, bach.toList(), bach + ComposerRow("Gounod", null, 1))

        composerIndexes(rows).composers().test {
            assertEquals(listOf("Bach"), awaitItem().map { it.name })
            assertEquals(listOf("Bach", "Gounod"), awaitItem().map { it.name })
            expectNoEvents()
        }
    }

    @Test
    fun `the composers tab and a composer's screen share one query`() = runTest {
        val rows = MutableStateFlow(bach)
        val trackDao = mockk<TrackDao> {
            every { observeComposerRows() } returns rows
            every { observeComposerOrder(any()) } returns flowOf(emptyList())
        }
        val indexes = composerIndexes(rows, trackDao)
        val tracks = TrackRepositoryImpl(trackDao, mockk(), mockk(), indexes)
        val orders = TrackOrderRepositoryImpl(trackDao, tracks, indexes)

        turbineScope {
            val composers = tracks.getComposersWithCount().testIn(backgroundScope)
            val order = orders.observeComposer("Bach").testIn(backgroundScope)
            composers.awaitItem()
            order.awaitItem()

            assertEquals(1, rows.subscriptionCount.value)
            composers.cancel()
            order.cancel()
        }
    }

    @Test
    fun `composers come by sort name, ordered once per change of the tags`() = runTest {
        val rows = MutableStateFlow(
            listOf(
                ComposerRow("Lennon/McCartney", composerSort = null, trackCount = 2),
                ComposerRow("Johann Sebastian Bach", composerSort = "Bach, Johann Sebastian", trackCount = 5),
                ComposerRow("Élodie", composerSort = null, trackCount = 1),
            ),
        )
        val indexes = composerIndexes(rows)

        turbineScope {
            val first = indexes.composers().testIn(backgroundScope).awaitItem()
            val second = indexes.composers().testIn(backgroundScope).awaitItem()

            assertEquals(listOf("Johann Sebastian Bach", "Élodie", "Lennon/McCartney"), first.map { it.name })
            assertSame(first, second)
        }
    }

    @Test
    fun `a subscriber after the stop timeout reads the library as it is now`() = runTest {
        val rows = MutableStateFlow(bach)
        val indexes = composerIndexes(rows)
        indexes.composers().test {
            assertEquals(listOf("Bach"), awaitItem().map { it.name })
        }

        advanceTimeBy(STOP_TIMEOUT_MS + 1)
        rows.value = listOf(ComposerRow("Gounod", composerSort = null, trackCount = 1))

        indexes.composers().test {
            assertEquals(listOf("Gounod"), awaitItem().map { it.name })
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.composerIndexes(
        rows: Flow<List<ComposerRow>>,
        trackDao: TrackDao = mockk { every { observeComposerRows() } returns rows },
    ) = ComposerIndexes(trackDao, backgroundScope, StandardTestDispatcher(testScheduler))

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

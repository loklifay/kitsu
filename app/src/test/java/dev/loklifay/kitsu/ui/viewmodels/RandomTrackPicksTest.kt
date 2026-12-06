package dev.loklifay.kitsu.ui.viewmodels

import app.cash.turbine.test
import dev.loklifay.kitsu.domain.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Home's random track is picked again once a first scan fills the library it opened on empty, or its row leaves. */
class RandomTrackPicksTest {

    @Test
    fun `the library filling picks again, growing further does not`() = runTest {
        val refreshes = MutableStateFlow(0)
        val libraryCount = MutableStateFlow(0)

        randomTrackPicks(refreshes, libraryCount).test {
            awaitItem()

            libraryCount.value = 12
            awaitItem()

            libraryCount.value = 34
            expectNoEvents()

            refreshes.value = 1
            awaitItem()
        }
    }

    @Test
    fun `the picked track stays through other writes and is replaced once hidden or gone`() = runTest {
        val first = track(1)
        val second = track(2)
        val third = track(3)
        val rows = MutableStateFlow(listOf(first, second, third).associateBy { it.id })
        val picks = ArrayDeque(listOf(first, second, third))

        keptRandomTrack({ picks.removeFirstOrNull() }, { id -> rows.map { it[id] } }).test {
            assertEquals(first, awaitItem())

            rows.value += second.id to second.copy(isFavorite = true)
            expectNoEvents()

            rows.value += first.id to first.copy(isHidden = true)
            assertEquals(second.copy(isFavorite = true), awaitItem())

            rows.value += second.id to second.copy(hiddenFromLibrary = true)
            assertEquals(third, awaitItem())

            rows.value -= third.id
            assertNull(awaitItem())
            awaitComplete()
        }
    }

    private fun track(id: Long) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1L,
    )
}

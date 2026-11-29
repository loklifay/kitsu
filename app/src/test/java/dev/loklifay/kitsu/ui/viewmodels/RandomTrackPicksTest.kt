package dev.loklifay.kitsu.ui.viewmodels

import app.cash.turbine.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

/** Home's random track is picked again once a first scan fills the library it opened on empty. */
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
}

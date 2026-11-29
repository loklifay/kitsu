package dev.loklifay.kitsu.util

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * MusicBrainz bans clients that ask more than once a second, and the artwork search and tag editor
 * share this gate. The wait is measured on the test scheduler's virtual clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MusicBrainzThrottleTest {

    private var now = START_MS

    private fun throttle() = MusicBrainzThrottle(WallClock { now })

    @Test
    fun `the first request goes straight through`() = runTest {
        val throttle = throttle()

        val startedAt = currentTime
        val answer = throttle.throttled { ANSWER }

        assertEquals(ANSWER, answer)
        assertEquals(0L, currentTime - startedAt)
    }

    @Test
    fun `a second request within the same second is held back`() = runTest {
        val throttle = throttle()
        throttle.throttled { ANSWER }

        val startedAt = currentTime
        throttle.throttled { ANSWER }

        assertTrue(currentTime - startedAt >= ONE_SECOND_MS, "the second request was not spaced out")
    }

    @Test
    fun `a request long after the previous one is not held back`() = runTest {
        val throttle = throttle()
        throttle.throttled { ANSWER }
        now += MINUTE_MS

        val startedAt = currentTime
        throttle.throttled { ANSWER }

        assertEquals(0L, currentTime - startedAt)
    }

    private companion object {
        const val START_MS = 1_700_000_000_000L
        const val ONE_SECOND_MS = 1_000L
        const val MINUTE_MS = 60_000L
        const val ANSWER = "releases"
    }
}

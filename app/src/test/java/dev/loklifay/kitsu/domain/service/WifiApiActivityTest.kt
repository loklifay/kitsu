package dev.loklifay.kitsu.domain.service

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A token's last request moves at most once a second; a batch is shown item by item and leaves when it ends. */
class WifiApiActivityTest {

    private var nowMs = 10_000L
    private val activity = WifiApiActivity { nowMs }
    private val token = ApiToken("id", "Agent", "secret", setOf(ApiScope.READ), 0L)

    @Test
    fun `a burst of requests moves the last request once a second`() {
        activity.touch(token.id)
        nowMs += 400
        activity.touch(token.id)

        assertEquals(mapOf(token.id to 10_000L), activity.lastUsed.value)

        nowMs += 600
        activity.touch(token.id)

        assertEquals(mapOf(token.id to 11_000L), activity.lastUsed.value)
    }

    @Test
    fun `a batch counts its items while it runs and leaves when done`() = runTest {
        val seen = activity.track(token, ApiWriteKind.LYRICS, total = 2) { onItem ->
            val before = activity.writes.value.single().done
            onItem()
            listOf(before, activity.writes.value.single().done)
        }

        assertEquals(listOf(0, 1), seen)
        assertEquals(emptyList<ApiWriteProgress>(), activity.writes.value)
    }

    @Test
    fun `a batch that fails leaves too`() = runTest {
        val failure = runCatching {
            activity.track(token, ApiWriteKind.TAGS, total = 3) { error("write failed") }
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)

        assertEquals(emptyList<ApiWriteProgress>(), activity.writes.value)
    }
}

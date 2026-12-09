package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The decoder limit is shared by every heavy decode, and what the user asked for jumps the background queue. */
@OptIn(ExperimentalCoroutinesApi::class)
class DecodeAdmissionTest {

    private var limit = 2
    private val admission = DecodeAdmission { limit }
    private var running = 0
    private var mostRunning = 0
    private val started = mutableListOf<String>()

    @Test
    fun `no more decodes run at once than the limit allows`() = runTest {
        val release = CompletableDeferred<Unit>()
        repeat(5) { decode("background $it", Priority.BACKGROUND, release) }
        decode("user", Priority.USER, release)
        runCurrent()

        assertEquals(2, running)
        release.complete(Unit)
        runCurrent()

        assertEquals(2, mostRunning)
        assertEquals(6, started.size)
    }

    @Test
    fun `a waiting user request is served before waiting background ones`() = runTest {
        limit = 1
        val holder = CompletableDeferred<Unit>()
        decode("holder", Priority.BACKGROUND, holder)
        runCurrent()
        decode("background", Priority.BACKGROUND, CompletableDeferred(Unit))
        runCurrent()
        decode("user", Priority.USER, CompletableDeferred(Unit))
        runCurrent()

        holder.complete(Unit)
        runCurrent()

        assertEquals(listOf("holder", "user", "background"), started)
    }

    @Test
    fun `a waiter that gives up does not take a slot`() = runTest {
        limit = 1
        val holder = CompletableDeferred<Unit>()
        decode("holder", Priority.BACKGROUND, holder)
        runCurrent()
        val quitter = decode("quitter", Priority.USER, CompletableDeferred(Unit))
        runCurrent()
        quitter.cancel()
        decode("next", Priority.BACKGROUND, CompletableDeferred(Unit))

        holder.complete(Unit)
        runCurrent()

        assertEquals(listOf("holder", "next"), started)
    }

    @Test
    fun `a cancelled holder frees its slot`() = runTest {
        limit = 1
        val holder = decode("holder", Priority.BACKGROUND, CompletableDeferred())
        runCurrent()
        val next = decode("next", Priority.BACKGROUND, CompletableDeferred(Unit))
        runCurrent()
        assertFalse(next.isCompleted)

        holder.cancel()
        runCurrent()

        assertTrue(next.isCompleted)
    }

    @Test
    fun `a lowered limit holds back the next grant and leaves the running decodes alone`() = runTest {
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        decode("first", Priority.BACKGROUND, first)
        decode("second", Priority.BACKGROUND, second)
        runCurrent()
        limit = 1
        decode("third", Priority.BACKGROUND, CompletableDeferred(Unit))
        runCurrent()
        assertEquals(2, running)

        first.complete(Unit)
        runCurrent()
        assertEquals(listOf("first", "second"), started)

        second.complete(Unit)
        runCurrent()
        assertEquals(listOf("first", "second", "third"), started)
    }

    private fun TestScope.decode(name: String, priority: Priority, release: CompletableDeferred<Unit>): Job = launch {
        admission.withSlot(priority) {
            started += name
            running++
            mostRunning = maxOf(mostRunning, running)
            try {
                release.await()
            } finally {
                running--
            }
        }
    }
}

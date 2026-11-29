package dev.loklifay.kitsu.util

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** A waiter that gives up must not drop the holder's lock, or a second decoder gets in. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeyedMutexTest {

    private val locks = KeyedMutex<String>()

    @Test
    fun `a waiter that gives up leaves the holder's lock to the next caller`() = runTest {
        val firstDone = CompletableDeferred<Unit>()
        launch { locks.withLock(KEY) { firstDone.await() } }
        runCurrent()
        val quitter = launch { locks.withLock(KEY) {} }
        runCurrent()
        quitter.cancel()
        runCurrent()

        val third = launch { locks.withLock(KEY) {} }
        runCurrent()

        assertFalse(third.isCompleted)
        firstDone.complete(Unit)
    }

    private companion object {
        const val KEY = "track.flac"
    }
}

package dev.loklifay.kitsu.ui.viewmodels

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A second tap while the first write is still running must not write a second playlist. */
@OptIn(ExperimentalCoroutinesApi::class)
class SingleSubmissionTest {

    @Test
    fun `a second submission while the first still runs is refused, and the next one after it is taken`() = runTest {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val submission = SingleSubmission()
        val write = CompletableDeferred<Unit>()
        var runs = 0

        assertTrue(
            submission.launchIn(scope) {
                runs++
                write.await()
            },
        )
        assertFalse(submission.launchIn(scope) { runs++ })
        assertTrue(submission.busy.value)

        write.complete(Unit)
        assertFalse(submission.busy.value)
        assertTrue(submission.launchIn(scope) { runs++ })
        assertEquals(2, runs)
    }

    @Test
    fun `a run that fails releases the submission`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, _ -> })
        val submission = SingleSubmission()

        submission.launchIn(scope) { error("write failed") }

        assertFalse(submission.busy.value)
    }
}

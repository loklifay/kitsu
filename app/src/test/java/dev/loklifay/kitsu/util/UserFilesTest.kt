package dev.loklifay.kitsu.util

import java.io.FileNotFoundException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** A picked document lives in another app's provider: whatever it throws is a failed file, never a crash. */
class UserFilesTest {

    @Test
    fun `a document that is gone or no longer granted is a failure, not a crash`() = runTest {
        assertNull(userFile<Unit>("test", "read") { throw FileNotFoundException("gone") })
        assertNull(userFile<Unit>("test", "read") { throw SecurityException("revoked") })
    }

    @Test
    fun `what the block gives back is the result`() = runTest {
        assertEquals(42, userFile("test", "read") { 42 })
    }

    @Test
    fun `cancellation is not swallowed`() = runTest {
        assertThrows<CancellationException> { userFile<Unit>("test", "read") { throw CancellationException("left") } }
    }
}

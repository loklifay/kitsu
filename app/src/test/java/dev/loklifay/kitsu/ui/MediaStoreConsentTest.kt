package dev.loklifay.kitsu.ui

import android.net.Uri
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** An app targeting Android 16 may put at most 2000 URIs into one MediaStore request; more throw. */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaStoreConsentTest {

    @Test
    fun `4500 files are asked for in batches of 2000, 2000 and 500`() = runTest {
        val asked = mutableListOf<Int>()

        val outcome = askInBatches((1..4500).toList()) { batch ->
            asked += batch.size
            true
        }

        assertEquals(listOf(2000, 2000, 500), asked)
        assertTrue(outcome.allGranted)
        assertEquals(4500, outcome.granted.sumOf { it.size })
    }

    @Test
    fun `a file listed twice is asked for once`() = runTest {
        val asked = mutableListOf<String>()

        askInBatches(listOf("a.flac", "b.flac", "a.flac")) { batch ->
            asked += batch
            true
        }

        assertEquals(listOf("a.flac", "b.flac"), asked)
    }

    @Test
    fun `a refused second batch stops there and reports the first as granted`() = runTest {
        var asks = 0

        val outcome = askInBatches((1..4500).toList()) { ++asks == 1 }

        assertEquals(2, asks)
        assertTrue(outcome.refused)
        assertEquals(listOf((1..2000).toList()), outcome.granted)
    }

    @Test
    fun `the next dialog is asked for only once the previous one was answered`() = runTest {
        val consent = MediaStoreConsent()
        val uris = List(MEDIA_STORE_REQUEST_LIMIT + 1) { mockk<Uri>() }

        val outcome = async { consent.ask(ConsentKind.WRITE, uris) }
        runCurrent()
        assertEquals(MEDIA_STORE_REQUEST_LIMIT, consent.request.value?.uris?.size)

        consent.answer(granted = true)
        runCurrent()
        assertEquals(uris.takeLast(1), consent.request.value?.uris)

        consent.answer(granted = false)
        runCurrent()
        assertNull(consent.request.value)
        assertFalse(outcome.await().allGranted)
        assertEquals(1, outcome.await().granted.size)
    }
}

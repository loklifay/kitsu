package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.asImage
import coil3.request.ImageResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Screens opening on the same cover share one decode instead of each quantising it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DynamicColorServiceTest {

    @Test
    fun `concurrent requests for one cover decode it once`() = runTest {
        val cover = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        cover.eraseColor(Color.RED)
        val decoded = CompletableDeferred<ImageResult>()
        val imageLoader = mockk<ImageLoader> {
            coEvery { execute(any()) } coAnswers { decoded.await() }
        }
        val service = DynamicColorService(ApplicationProvider.getApplicationContext<Context>(), imageLoader)

        val requests = List(3) { async { service.extractColors("content://covers/1") } }
        testScheduler.runCurrent()
        decoded.complete(mockk { every { image } returns cover.asImage() })

        assertEquals(1, requests.awaitAll().distinct().size)
        coVerify(exactly = 1) { imageLoader.execute(any()) }
    }

    private companion object {
        const val COVER_SIZE = 16
    }
}

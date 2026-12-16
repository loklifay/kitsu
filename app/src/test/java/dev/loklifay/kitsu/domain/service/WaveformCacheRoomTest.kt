package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import dev.loklifay.kitsu.data.datastore.PerformancePreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackSpan
import dev.loklifay.kitsu.data.scanner.missingWaveforms
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.WaveformCacheService.Companion.cacheKey
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.DecodeSpan
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WaveformCacheRoomTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val music = File(context.filesDir, "music")
    private val performance = MutableStateFlow(PerformancePreferences(waveformCacheSizeMb = 1))
    private val cache = WaveformCacheService(
        context = context,
        userPreferencesRepository = mockk<UserPreferencesRepository> {
            every { performancePreferences } returns performance
        },
        admission = DecodeAdmission { 1 },
    )

    @Before
    fun setUp() {
        music.mkdirs()
    }

    @After
    fun tearDown() {
        music.deleteRecursively()
        File(context.cacheDir, Constants.WAVEFORM_CACHE_DIR).deleteRecursively()
    }

    @Test
    fun `a second pass over an unchanged library larger than the cache decodes nothing`() = runTest {
        val library = songs(LIMIT_FILES * 2)

        assertEquals(PASS_FILES, runPass(library))

        assertEquals(0, runPass(library))
        assertTrue(library.take(PASS_FILES).all { cacheKey(File(it.filePath)) in cache.storedKeys() })
    }

    @Test
    fun `an eviction by played tracks leaves the next pass nothing to decode`() = runTest {
        val library = songs(LIMIT_FILES * 2)
        runPass(library)

        library.takeLast(LIMIT_FILES - PASS_FILES + 1).forEach { play(it) }

        assertEquals(PASS_FILES, cache.storedKeys().size)
        assertEquals(0, runPass(library))
    }

    @Test
    fun `a file that cannot be decoded is still remembered after an eviction`() = runTest {
        val broken = songs(1, prefix = "broken").single()
        cache.getWaveform(broken.filePath, DecodeSpan.WHOLE, Priority.BACKGROUND)

        songs(LIMIT_FILES + 1).forEach { play(it) }

        assertTrue(cacheKey(File(broken.filePath)) in cache.storedKeys())
    }

    @Test
    fun `room taken while the pass runs stops it before the decode`() = runTest {
        songs(PASS_FILES).forEach { play(it) }
        val next = songs(1, prefix = "next").single()

        assertFalse(cache.prepareWaveform(next.filePath, next.span))

        assertFalse(cacheKey(File(next.filePath)) in cache.storedKeys())
    }

    @Test
    fun `the usage follows writes, the limit and a cleared cache`() = runTest {
        cache.usage.test {
            awaitUntil(WaveformCacheUsage(bytes = 0, isFull = false))
            songs(PASS_FILES).forEach { play(it) }
            awaitUntil(WaveformCacheUsage(PASS_FILES * BLOCK_BYTES, isFull = true))
            performance.value = PerformancePreferences(waveformCacheSizeMb = 2)
            awaitUntil(WaveformCacheUsage(PASS_FILES * BLOCK_BYTES, isFull = false))
            cache.clearCache()
            awaitUntil(WaveformCacheUsage(bytes = 0, isFull = false))
        }
    }

    @Test
    fun `the pass takes the queue first and gives no room to absent files`() {
        val (first, second, third) = songs(3)
        val gone = TrackSpan(id = 99, filePath = File(music, "gone.mp3").path, 0, null, 0)

        val picked = missingWaveforms(
            library = listOf(gone, first, second, third),
            queued = listOf(third.id),
            stored = setOf(cacheKey(File(first.filePath))),
            room = 2,
        )

        assertEquals(listOf(third, second), picked)
    }

    /** Runs the worker's pass with stored waveforms for decodes; returns the number of decodes. */
    private suspend fun runPass(library: List<TrackSpan>): Int {
        val missing = missingWaveforms(library, emptyList(), cache.storedKeys(), cache.roomForPass())
        missing.forEach { play(it) }
        return missing.size
    }

    private suspend fun ReceiveTurbine<WaveformCacheUsage>.awaitUntil(expected: WaveformCacheUsage) {
        do {
            val usage = awaitItem()
        } while (usage != expected)
    }

    private suspend fun play(track: TrackSpan) = cache.store(track.filePath, FloatArray(Constants.WAVEFORM_BAR_COUNT))

    private fun songs(count: Int, prefix: String = "song"): List<TrackSpan> = (1L..count).map { id ->
        val file = File(music, "$prefix$id.mp3").apply { writeText("not audio") }
        TrackSpan(id, file.path, cueStartUs = 0, cueEndUs = null, cueTrack = 0)
    }

    private companion object {
        const val BLOCK_BYTES = 4096L

        /** One megabyte of blocks. */
        const val LIMIT_FILES = 256
        const val PASS_FILES = 204
    }
}

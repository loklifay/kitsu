package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.data.local.dao.LoudnessCandidate
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.DecodeAdmission
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Tags win before anything is decoded, and whatever is stored tells the playing streams. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackLoudnessMeasurerTest {

    @TempDir
    lateinit var musicDir: File

    private val dao = mockk<TrackLoudnessDao>(relaxed = true)
    private val replayGainState = mockk<ReplayGainState>(relaxed = true)
    private val analyzer = mockk<LoudnessAnalyzer>()
    private lateinit var file: File
    private lateinit var candidate: LoudnessCandidate

    @BeforeEach
    fun setUp() {
        file = File(musicDir, "1.mp3").also { it.writeText("audio") }
        candidate = candidateAt(file)
        coEvery { dao.candidate(1L) } returns candidate
        every { replayGainState.tags(1L) } returns ReplayGainValues.NONE
    }

    @Test
    fun `a file whose tags carry a gain is not decoded`() = runTest {
        every { replayGainState.tags(1L) } returns ReplayGainValues(trackGainDb = -7.5f)

        assertFalse(measurer().measurePending(candidate, LoudnessSource.TAGS))

        coVerify(exactly = 0) { analyzer.measure(any()) }
    }

    @Test
    fun `with the measurement trusted first a tagged file is decoded too`() = runTest {
        every { replayGainState.tags(1L) } returns ReplayGainValues(trackGainDb = -7.5f)
        coEvery { analyzer.measure(file.path) } returns null

        measurer().measurePending(candidate, LoudnessSource.MEASUREMENT)

        coVerify { analyzer.measure(file.path) }
    }

    /** Like the waveform cache's `.fail`: not decoded again until the file changes. */
    @Test
    fun `a file the decoder fails on is stored as measured to nothing`() = runTest {
        coEvery { analyzer.measure(file.path) } throws IOException("bad frame")

        assertFalse(measurer().measurePending(candidate, LoudnessSource.TAGS))

        coVerify { dao.save(1L, 1_000L, file.path, null, null, null) }
        verify { replayGainState.onMeasured() }
    }

    @Test
    fun `a track moved after the pass listed it is measured at its new path`() = runTest {
        val moved = File(musicDir, "renamed.mp3")
        file.renameTo(moved)
        coEvery { dao.candidate(1L) } returns candidateAt(moved)
        coEvery { analyzer.measure(moved.path) } returns null

        measurer().measurePending(candidate, LoudnessSource.TAGS)

        coVerify(exactly = 0) { analyzer.measure(file.path) }
        coVerify { dao.save(1L, 1_000L, moved.path, null, null, null) }
    }

    @Test
    fun `a track whose file is gone keeps waiting, with no marker`() = runTest {
        file.delete()

        assertFalse(measurer().measurePending(candidate, LoudnessSource.TAGS))

        coVerify(exactly = 0) { analyzer.measure(any()) }
        coVerify(exactly = 0) { dao.save(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a file moved away while it was decoded stores nothing for its track`() = runTest {
        val moved = File(musicDir, "renamed.mp3")
        coEvery { dao.candidate(1L) } returnsMany listOf(candidate, candidateAt(moved))
        coEvery { analyzer.measure(file.path) } answers {
            file.renameTo(moved)
            throw IOException("file vanished")
        }

        assertFalse(measurer().measurePending(candidate, LoudnessSource.TAGS))

        coVerify(exactly = 0) { dao.save(any(), any(), any(), any(), any(), any()) }
        verify(exactly = 0) { replayGainState.onMeasured() }
    }

    @Test
    fun `a file rewritten while it was decoded stores nothing for its track`() = runTest {
        coEvery { analyzer.measure(file.path) } answers {
            file.writeText("another recording")
            null
        }

        measurer().measurePending(candidate, LoudnessSource.TAGS)

        coVerify(exactly = 0) { dao.save(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a manual request during the pass's measurement of the same file joins it`() = runTest {
        val measurer = measurer()
        val decoding = CompletableDeferred<LoudnessMeasurement?>()
        val decodeStarted = CompletableDeferred<Unit>()
        coEvery { analyzer.measure(file.path) } coAnswers {
            decodeStarted.complete(Unit)
            decoding.await()
        }
        val pass = launch { measurer.measurePending(candidate, LoudnessSource.TAGS) }
        decodeStarted.await()
        assertEquals(setOf(1L), measurer.measuring.value)

        measurer.remeasure(1L)
        runCurrent()
        decoding.complete(null)
        pass.join()
        runCurrent()

        coVerify(exactly = 1) { analyzer.measure(any(), any()) }
        assertEquals(emptySet<Long>(), measurer.measuring.value)
    }

    @Test
    fun `a file rewritten since the running measurement began is measured again`() = runTest {
        val measurer = measurer()
        val decoding = CompletableDeferred<LoudnessMeasurement?>()
        val decodeStarted = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { analyzer.measure(file.path) } coAnswers {
            if (++calls > 1) return@coAnswers null
            decodeStarted.complete(Unit)
            decoding.await()
        }
        val pass = launch { measurer.measurePending(candidate, LoudnessSource.TAGS) }
        decodeStarted.await()

        file.writeText("another recording")
        measurer.remeasure(1L)
        runCurrent()
        decoding.complete(null)
        pass.join()
        runCurrent()

        coVerify(exactly = 2) { analyzer.measure(any(), any()) }
    }

    private fun TestScope.measurer() =
        TrackLoudnessMeasurer(dao, replayGainState, analyzer, FileMutations(), DecodeAdmission { 1 }, backgroundScope)

    private fun candidateAt(at: File) = LoudnessCandidate(trackId = 1L, filePath = at.path, dateModified = 1_000L)
}

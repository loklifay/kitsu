package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.data.local.dao.LoudnessCandidate
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.ReplayGainState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** Tags win before anything is decoded, and whatever is stored tells the playing streams. */
class TrackLoudnessMeasurerTest {

    private val dao = mockk<TrackLoudnessDao>(relaxed = true)
    private val replayGainState = mockk<ReplayGainState>(relaxed = true)
    private val analyzer = mockk<LoudnessAnalyzer>()
    private val measurer = TrackLoudnessMeasurer(dao, replayGainState, analyzer, mockk<CoroutineScope>())
    private val candidate = LoudnessCandidate(trackId = 1L, filePath = "/music/1.mp3", dateModified = 1_000L)

    @Test
    fun `a file whose tags carry a gain is not decoded`() = runTest {
        every { replayGainState.tags(1L) } returns ReplayGainValues(trackGainDb = -7.5f)

        assertFalse(measurer.measurePending(candidate, LoudnessSource.TAGS))

        coVerify(exactly = 0) { analyzer.measure(any()) }
    }

    @Test
    fun `with the measurement trusted first a tagged file is decoded too`() = runTest {
        every { replayGainState.tags(1L) } returns ReplayGainValues(trackGainDb = -7.5f)
        coEvery { analyzer.measure("/music/1.mp3") } returns null

        measurer.measurePending(candidate, LoudnessSource.MEASUREMENT)

        coVerify { analyzer.measure("/music/1.mp3") }
    }

    /** Like the waveform cache's `.fail`: not decoded again until the file changes. */
    @Test
    fun `a file the decoder fails on is stored as measured to nothing`() = runTest {
        every { replayGainState.tags(1L) } returns ReplayGainValues.NONE
        coEvery { analyzer.measure("/music/1.mp3") } throws IOException("bad frame")

        assertFalse(measurer.measurePending(candidate, LoudnessSource.TAGS))

        coVerify { dao.save(1L, 1_000L, null, null, null) }
        verify { replayGainState.onMeasured() }
    }
}

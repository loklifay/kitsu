package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.loklifay.kitsu.data.local.dao.StoredReplayGain
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.local.dao.TrackReplayGainDao
import dev.loklifay.kitsu.data.local.entity.TrackReplayGainEntity
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The gain follows the stream the sink says it is processing, not the track the listener hears:
 * the audio of the next track is processed seconds before its transition is announced.
 */
class AudioDspReplayGainTest {

    /** Track 1 is tagged −6.02 dB (half amplitude), track 2 −12.04 dB (a quarter); both on album 1. */
    private var firstTrackGainDb = HALF_DB
    private val dao = object : TrackReplayGainDao {
        override fun lookup(trackId: Long): StoredReplayGain = StoredReplayGain(
            filePath = "/music/$trackId.flac",
            albumId = 1L,
            trackDateModified = 0L,
            cueTrack = 0,
            cueSheet = null,
            stored = TrackReplayGainEntity(
                trackId = trackId,
                dateModified = 0L,
                trackGainDb = if (trackId == 1L) firstTrackGainDb else QUARTER_DB,
                trackPeak = 0.5f,
                albumGainDb = HALF_DB,
                albumPeak = 0.5f,
            ),
        )

        override fun save(
            trackId: Long,
            dateModified: Long,
            trackGainDb: Float?,
            trackPeak: Float?,
            albumGainDb: Float?,
            albumPeak: Float?,
        ) = Unit
    }

    /**
     * Not measured. Left to a relaxed answer, the first read builds a mock entity on the tag thread: about
     * 200 ms of mockk's class instrumentation inside the processor's 250 ms wait for the tags.
     */
    private val loudnessDao = mockk<TrackLoudnessDao>(relaxed = true) { every { track(any()) } returns null }
    private val replayGain = ReplayGainState(dao, loudnessDao, mockk(relaxed = true))
    private val stereo = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)

    private fun processor(queueEntry: Any? = null) =
        AudioDspProcessor(AudioDspSettings(), replayGain, queueEntry = queueEntry).apply { configure(stereo) }

    private fun AudioDspProcessor.startStream(mediaId: String, entry: Any = mediaId) {
        val item = MediaItem.Builder().setMediaId(mediaId).build()
        val timeline = QueueEntryTimeline(SinglePeriodTimeline(C.TIME_UNSET, true, false, false, null, item), entry)
        flush(
            AudioProcessor.StreamMetadata.Builder()
                .setTimeline(timeline)
                .setPeriodUid(timeline.getUidOfPeriod(0))
                .build(),
        )
    }

    /**
     * In and out as float, the way the sink hands it over, counted here in 16-bit steps; the limiter's
     * look-ahead is drained, as the sink does before the next stream.
     */
    private fun AudioDspProcessor.process(samples: ShortArray): ShortArray {
        queueInput(
            ByteBuffer.allocateDirect(samples.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).apply {
                samples.forEach { putFloat(it / STEP) }
                flip()
            },
        )
        val live = readOutput()
        queueEndOfStream()
        return live + readOutput()
    }

    private fun AudioDspProcessor.readOutput(): ShortArray {
        val output = output
        return ShortArray(output.remaining() / Float.SIZE_BYTES) { (output.float * STEP).roundToInt().toShort() }
    }

    @Test
    fun `off passes the audio through untouched`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.OFF)
        val processor = processor().apply { startStream("1") }

        assertArrayEquals(shortArrayOf(8_000, -8_000), processor.process(shortArrayOf(8_000, -8_000)))
    }

    @Test
    fun `each stream takes its own track's gain from its first sample`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.TRACK)
        val processor = processor()

        processor.startStream("1")
        assertClose(shortArrayOf(4_000, -4_000), processor.process(shortArrayOf(8_000, -8_000)))

        processor.startStream("2")
        assertClose(shortArrayOf(2_000, -2_000), processor.process(shortArrayOf(8_000, -8_000)))
    }

    @Test
    fun `auto takes the album gain for a track beside its album`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.AUTO)
        replayGain.albumContext = setOf("2")
        val processor = processor().apply { startStream("2") }

        assertClose(shortArrayOf(4_000, -4_000), processor.process(shortArrayOf(8_000, -8_000)))
    }

    @Test
    fun `auto tells two places of one track apart`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.AUTO)
        replayGain.albumContext = setOf("beside its album")
        val processor = processor()

        processor.startStream("2", entry = "beside its album")
        assertClose(shortArrayOf(4_000, -4_000), processor.process(shortArrayOf(8_000, -8_000)))

        processor.startStream("2", entry = "on its own")
        assertClose(shortArrayOf(2_000, -2_000), processor.process(shortArrayOf(8_000, -8_000)))
    }

    @Test
    fun `a track fading in takes the gain of its place in the queue`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.AUTO)
        replayGain.albumContext = setOf("beside its album")
        val processor = processor(queueEntry = "beside its album").apply { startStream("2", entry = "own window") }

        assertClose(shortArrayOf(4_000, -4_000), processor.process(shortArrayOf(8_000, -8_000)))
    }

    /** A step in gain mid-stream is a click; tags that arrive while a track plays glide in instead. */
    @Test
    fun `a gain changed mid-stream is ramped, not stepped`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.OFF)
        val processor = processor().apply { startStream("1") }
        processor.process(ShortArray(2) { 8_000 })

        replayGain.settings = ReplayGainSettings(ReplayGainMode.TRACK)
        processor.process(ShortArray(2) { 8_000 })
        replayGain.request("1", null).get()
        val output = processor.process(ShortArray(RAMP_FRAMES * 2 * 2) { 8_000 })

        assertEquals(8_000, output[0].toInt(), 20)
        assertEquals(4_000, output.last().toInt(), 1)
    }

    /** The library pass measured the playing track, or the rest of its album: the stream follows at once. */
    @Test
    fun `a gain stored while a stream plays reaches that stream`() {
        replayGain.settings = ReplayGainSettings(ReplayGainMode.TRACK)
        val processor = processor().apply { startStream("1") }
        assertClose(shortArrayOf(4_000, -4_000), processor.process(shortArrayOf(8_000, -8_000)))

        firstTrackGainDb = QUARTER_DB
        replayGain.onMeasured()
        processor.process(ShortArray(2) { 8_000 })
        replayGain.request("1", null).get()
        val output = processor.process(ShortArray(RAMP_FRAMES * 2 * 2) { 8_000 })

        assertEquals(2_000, output.last().toInt(), 1)
    }

    private fun assertEquals(expected: Int, actual: Int, tolerance: Int) =
        assertEquals(expected.toDouble(), actual.toDouble(), tolerance.toDouble())

    /** A gain of −6.02 dB is not exactly one half. */
    private fun assertClose(expected: ShortArray, actual: ShortArray) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals(expected[it].toInt(), actual[it].toInt(), 1) }
    }

    private class QueueEntryTimeline(timeline: Timeline, private val entry: Any) : ForwardingTimeline(timeline) {
        override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window =
            super.getWindow(windowIndex, window, defaultPositionProjectionUs).also { it.uid = entry }
    }

    private companion object {
        const val HALF_DB = -6.0206f
        const val QUARTER_DB = -12.0412f
        const val STEP = 32_768f

        /** 50 ms at 48 kHz. */
        const val RAMP_FRAMES = 2_400
    }
}

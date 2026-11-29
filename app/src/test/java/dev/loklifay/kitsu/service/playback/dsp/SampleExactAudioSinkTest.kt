package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.playback.endingAt
import io.mockk.every
import io.mockk.mockk
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Media3 clips by whole FLAC frames; the sink cuts on the exact sample, also after a reset. Fixture:
 * 44.1 kHz stereo float, 4 096-sample frames, each sample holding its own index.
 */
@RunWith(RobolectricTestRunner::class)
class SampleExactAudioSinkTest {

    private val inner = mockk<AudioSink>(relaxed = true)
    private val sink = SampleExactAudioSink(inner)

    /** What reached the inner sink: the first sample's index, the frame count, and the stamp. */
    private val handed = mutableListOf<Handed>()
    private var takes: (ByteBuffer) -> Boolean = { true }

    private data class Handed(val firstSample: Long, val frames: Int, val timeUs: Long)

    @Before
    fun setUp() {
        every { inner.handleBuffer(any(), any(), any()) } answers {
            val buffer = firstArg<ByteBuffer>()
            val first = buffer.duplicate().order(ByteOrder.nativeOrder()).getFloat(buffer.position()).toLong()
            handed += Handed(first, buffer.remaining() / FRAME_BYTES, secondArg())
            takes(buffer)
        }
        sink.setOutputStreamOffsetUs(OFFSET_US)
    }

    @Test
    fun `a cue track starts on the sheet's sample, inside the frame that holds it`() {
        sink.configure(stream(cueTrack(SECOND_START_US, SECOND_END_US)))

        assertTrue(sink.handleBuffer(frame(20), stamp(20), 1))
        assertTrue(sink.handleBuffer(frame(21), stamp(21), 1))
        assertTrue(sink.handleBuffer(frame(22), stamp(22), 1))

        assertEquals(
            listOf(
                Handed(SECOND_START_SAMPLE, (22 * FRAME - SECOND_START_SAMPLE).toInt(), OFFSET_US + SECOND_START_US),
                Handed(22L * FRAME, FRAME, stamp(22)),
            ),
            handed,
        )
    }

    @Test
    fun `a cue track ends on the sample before the next one starts`() {
        sink.configure(stream(cueTrack(0L, SECOND_START_US)))

        assertTrue(sink.handleBuffer(frame(21), stamp(21), 1))
        assertTrue(sink.handleBuffer(frame(22), stamp(22), 1))

        assertEquals(listOf(Handed(21L * FRAME, (SECOND_START_SAMPLE - 21 * FRAME).toInt(), stamp(21))), handed)
    }

    /** Media3 hands the frame holding the boundary to both tracks; between them it plays exactly once. */
    @Test
    fun `consecutive tracks of one image share the boundary frame without a gap or a repeat`() {
        sink.configure(stream(cueTrack(0L, SECOND_START_US)))
        sink.handleBuffer(frame(21), stamp(21), 1)
        sink.configure(stream(cueTrack(SECOND_START_US, SECOND_END_US)))
        sink.handleBuffer(frame(21), stamp(21), 1)
        sink.handleBuffer(frame(22), stamp(22), 1)

        val samples = handed.flatMap { it.firstSample until it.firstSample + it.frames }
        assertEquals((21L * FRAME until 23L * FRAME).toList(), samples)
    }

    @Test
    fun `a track that is the whole file plays untouched`() {
        sink.configure(stream(MediaItem.Builder().setMediaId("3").build()))

        sink.handleBuffer(frame(21), stamp(21), 1)

        assertEquals(listOf(Handed(21L * FRAME, FRAME, stamp(21))), handed)
    }

    @Test
    fun `after a reset the stream starts on the sample it was sent to`() {
        sink.configure(stream(MediaItem.Builder().setMediaId("3").build()))
        sink.flush()
        sink.startAt(OFFSET_US + SECOND_START_US)

        sink.handleBuffer(frame(20), stamp(20), 1)
        sink.handleBuffer(frame(21), stamp(21), 1)
        sink.handleBuffer(frame(22), stamp(22), 1)

        assertEquals(SECOND_START_SAMPLE, handed.first().firstSample)
        assertEquals(OFFSET_US + SECOND_START_US, handed.first().timeUs)
        assertEquals(Handed(22L * FRAME, FRAME, stamp(22)), handed.last())
    }

    /** The renderer offers a partly taken buffer again; it must not be cut a second time. */
    @Test
    fun `a buffer the inner sink took only part of is offered on at the same stamp`() {
        sink.configure(stream(cueTrack(SECOND_START_US, SECOND_END_US)))
        takes = { buffer ->
            buffer.position(buffer.position() + 100 * FRAME_BYTES)
            false
        }
        val buffer = frame(21)

        assertFalse(sink.handleBuffer(buffer, stamp(21), 1))
        takes = { true }
        assertTrue(sink.handleBuffer(buffer, stamp(21), 1))

        assertEquals(SECOND_START_SAMPLE + 100, handed.last().firstSample)
        assertEquals(OFFSET_US + SECOND_START_US, handed.last().timeUs)
    }

    @Test
    fun `an end skip-silence moves while the track plays is cut on its sample`() {
        val track = MediaItem.Builder().setMediaId("3").build()
        sink.configure(stream(track))

        sink.setTimeline(clippedTimeline(track.endingAt(TRIMMED_END_MS), windowEndUs = TRIMMED_END_MS * 1_000L))
        sink.handleBuffer(frame(32), stamp(32), 1)
        sink.handleBuffer(frame(33), stamp(33), 1)

        assertEquals(listOf(Handed(32L * FRAME, (TRIMMED_END_SAMPLE - 32 * FRAME).toInt(), stamp(32))), handed)
    }

    /** An item ahead of its period would cut audio the period still plays; until they agree, nothing is cut. */
    @Test
    fun `an end the window does not show yet is not cut`() {
        val track = MediaItem.Builder().setMediaId("3").build()
        sink.configure(stream(track))

        sink.setTimeline(clippedTimeline(track.endingAt(TRIMMED_END_MS), windowEndUs = 10_000_000L))
        sink.handleBuffer(frame(32), stamp(32), 1)

        assertEquals(listOf(Handed(32L * FRAME, FRAME, stamp(32))), handed)
    }

    @Test
    fun `compressed audio cannot be cut and passes as it came`() {
        val config = stream(cueTrack(SECOND_START_US, SECOND_END_US))
        sink.configure(
            AudioSink.AudioSinkConfig.Builder(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_FLAC).build())
                .setTimeline(config.timeline)
                .setMediaPeriodId(config.mediaPeriodId)
                .build(),
        )

        sink.handleBuffer(frame(20), stamp(20), 1)

        assertEquals(listOf(Handed(20L * FRAME, FRAME, stamp(20))), handed)
    }

    private fun cueTrack(startUs: Long, endUs: Long?) = Track(
        id = 8,
        title = "Закрой за мной дверь",
        artist = "Кино",
        duration = 0L,
        filePath = "/music/image.flac",
        fileName = "image.flac",
        fileSize = 1L,
        cue = TrackCue(2, startUs, endUs, "/music/image.cue"),
    ).toMediaItem(unknownArtist = "")

    private fun stream(item: MediaItem): AudioSink.AudioSinkConfig {
        val timeline = SinglePeriodTimeline(C.TIME_UNSET, true, false, false, null, item)
        return AudioSink.AudioSinkConfig.Builder(
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .setChannelCount(2)
                .setSampleRate(RATE)
                .build(),
        )
            .setTimeline(timeline)
            .setMediaPeriodId(MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)))
            .build()
    }

    /** What a `ClippingTimeline` shows for [item]: a window from the period's start to [windowEndUs]. */
    private fun clippedTimeline(item: MediaItem, windowEndUs: Long) =
        SinglePeriodTimeline(C.TIME_UNSET, windowEndUs, 0L, 0L, true, false, false, null, item)

    /** Frame [index] of the image, stamped the way the extractor stamps it: its time, truncated. */
    private fun frame(index: Int): ByteBuffer =
        ByteBuffer.allocateDirect(FRAME * FRAME_BYTES).order(ByteOrder.nativeOrder()).apply {
            repeat(FRAME) {
                val sample = (index.toLong() * FRAME + it).toFloat()
                putFloat(sample)
                putFloat(sample)
            }
            flip()
        }

    private fun stamp(index: Int): Long = OFFSET_US + index.toLong() * FRAME * 1_000_000L / RATE

    private companion object {
        const val RATE = 44_100
        const val FRAME = 4_096
        const val FRAME_BYTES = 2 * Float.SIZE_BYTES

        /** ExoPlayer's first renderer offset. */
        const val OFFSET_US = 1_000_000_000_000L

        /** `INDEX 01 00:02:01`: 2 s and one 1/75 s CD frame, sample 88 788, inside FLAC frame 21. */
        const val SECOND_START_US = 2_013_333L
        const val SECOND_START_SAMPLE = 88_788L
        const val SECOND_END_US = 4_000_000L

        /** Where skip-silence ends a track: sample 132 300, inside FLAC frame 32. */
        const val TRIMMED_END_MS = 3_000L
        const val TRIMMED_END_SAMPLE = 132_300L
    }
}

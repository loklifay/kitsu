package dev.loklifay.kitsu.service.playback

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import dev.loklifay.kitsu.util.Constants
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The fade follows playback order rather than "index + 1" and hands over without a skip of its own,
 * which would skip a second track once the outgoing one had run out.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CrossfadeServiceTest {

    private val scope = TestScope(StandardTestDispatcher())
    private val primary = mockk<ExoPlayer>(relaxed = true)
    private val secondary = mockk<ExoPlayer>(relaxed = true)
    private val timeline = mockk<Timeline>(relaxed = true)
    private val silenceBoundaries = mockk<SilenceBoundaries>()
    private val listener = slot<Player.Listener>()
    private val playing = MediaItem.Builder().setMediaId("3").build()
    private val shuffledNext = MediaItem.Builder().setMediaId("7").build()
    private val baseline = MutableStateFlow<PlaybackParameters?>(null)
    private val trackParameters = mockk<TrackPlaybackParameters> {
        every { effectiveFor(any(), any()) } answers { secondArg() }
        every { baseline } returns this@CrossfadeServiceTest.baseline
    }
    private lateinit var crossfade: CrossfadeService

    @BeforeEach
    fun setUp() {
        every { silenceBoundaries.contentStartMs(any()) } returns 0L
        every { silenceBoundaries.soundStartMs(any()) } returns 0L
        every { primary.mediaItemCount } returns 10
        every { primary.addListener(capture(listener)) } returns Unit
        every { primary.isPlaying } returns true
        every { primary.duration } returns 200_000L
        every { primary.currentPosition } returns 195_000L
        every { primary.playbackParameters } returns PlaybackParameters.DEFAULT
        every { primary.volume } returns 1f
        every { primary.currentTimeline } returns timeline
        every { primary.currentMediaItemIndex } returns 2
        every { primary.repeatMode } returns Player.REPEAT_MODE_OFF
        every { primary.shuffleModeEnabled } returns true
        every { primary.getMediaItemAt(2) } returns playing
        every { primary.getMediaItemAt(7) } returns shuffledNext
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_OFF, true) } returns 7
        every { timeline.getWindow(any(), any()) } returns Timeline.Window()
        every { secondary.playbackState } returns Player.STATE_READY
        every { secondary.playerError } returns null
    }

    private fun startNearTheEnd(mode: CrossfadeMode = CrossfadeMode.ALWAYS, keepsSeamlessJoints: Boolean = false) {
        val volume = PlaybackVolume().apply { bind(primary) }
        crossfade = CrossfadeService(
            context = mockk(relaxed = true),
            dspSettings = mockk(relaxed = true),
            replayGainState = mockk(relaxed = true),
            spectrumFrames = SpectrumFrames(),
            outputMode = OutputModeSettings(),
            silenceBoundaries = silenceBoundaries,
            volume = volume,
            trackParameters = trackParameters,
            scope = scope,
        )
        crossfade.secondaryPlayerFactory = { secondary }
        crossfade.configure(
            CrossfadeSettings(
                durationMs = 8_000L,
                curve = FadeCurve.EQUAL_POWER,
                mode = mode,
                keepsSeamlessJoints = keepsSeamlessJoints,
            ),
            primary,
        )
        scope.testScheduler.runCurrent()
    }

    private fun position(index: Int) = Player.PositionInfo(
        null,
        index,
        null,
        null,
        index,
        0L,
        0L,
        C.INDEX_UNSET,
        C.INDEX_UNSET,
    )

    @Test
    fun `the track faded in is the one playback order leads to`() {
        startNearTheEnd()

        verify(exactly = 1) { secondary.setMediaItem(shuffledNext, 0L) }
    }

    /** Fading into the silence at the head of a track would spend the whole fade on nothing. */
    @Test
    fun `the track faded in starts where its sound does`() {
        every { silenceBoundaries.contentStartMs(shuffledNext) } returns 1_800L

        startNearTheEnd()

        verify(exactly = 1) { secondary.setMediaItem(shuffledNext, 1_800L) }
    }

    /** The handover applies the incoming track's own speed; starting it at the outgoing one's changes it mid-note. */
    @Test
    fun `the track faded in plays at its own speed from the start`() {
        val own = PlaybackParameters(1.25f, 1f)
        every { trackParameters.effectiveFor(shuffledNext, any()) } returns own

        startNearTheEnd()

        verify(exactly = 1) { secondary.playbackParameters = own }
    }

    /** The pitch dialog does not pause playback, and the handover would otherwise jump to the new pitch. */
    @Test
    fun `a pitch set during the fade reaches the track fading in`() {
        startNearTheEnd()
        val raised = PlaybackParameters(1f, 1.2f)
        every { primary.playbackParameters } returns raised

        listener.captured.onPlaybackParametersChanged(raised)

        verify(exactly = 1) { secondary.playbackParameters = raised }
    }

    @Test
    fun `a track fading in with its own pair keeps it through a speed change`() {
        val own = PlaybackParameters(0.8f, 1f)
        every { trackParameters.effectiveFor(shuffledNext, any()) } returns own
        startNearTheEnd()
        every { primary.playbackParameters } returns PlaybackParameters(1.5f, 1f)

        listener.captured.onPlaybackParametersChanged(PlaybackParameters(1.5f, 1f))

        verify(exactly = 0) { secondary.playbackParameters = match { it != own } }
    }

    /** An output's speed on a kept track moves only the base, which no player event reports. */
    @Test
    fun `a new base speed during the fade reaches the track fading in`() {
        startNearTheEnd()
        val base = PlaybackParameters(1.5f, 1f)
        every { trackParameters.effectiveFor(shuffledNext, any()) } returns base

        baseline.value = base
        scope.testScheduler.runCurrent()

        verify(exactly = 1) { secondary.playbackParameters = base }
    }

    @Test
    fun `a track sped up during the fade is faded out by the time it ends`() {
        var position = 195_000L
        every { primary.currentPosition } answers { position }
        startNearTheEnd()
        every { primary.playbackParameters } returns PlaybackParameters(2f, 1f)
        listener.captured.onPlaybackParametersChanged(PlaybackParameters(2f, 1f))

        repeat(50) {
            position += 100L
            scope.testScheduler.advanceTimeBy(50L)
        }
        scope.testScheduler.advanceTimeBy(100L)

        verify { primary.volume = match { it < 0.01f } }
    }

    @Test
    fun `the track faded in joins the outgoing track's audio session and its effects`() {
        every { primary.audioSessionId } returns 42

        startNearTheEnd()

        verify(exactly = 1) { secondary.setAudioSessionId(42) }
    }

    @Test
    fun `the outgoing track does not fade while the incoming one is still silent`() {
        every { secondary.playbackState } returns Player.STATE_BUFFERING

        startNearTheEnd()
        scope.testScheduler.advanceTimeBy(1_000L)

        verify(exactly = 0) { primary.volume = match { it < 1f } }
    }

    @Test
    fun `an incoming track not ready in time is dropped and the outgoing one plays out`() {
        every { secondary.playbackState } returns Player.STATE_BUFFERING

        startNearTheEnd()
        scope.testScheduler.advanceTimeBy(8_000L)

        verify(exactly = 1) { secondary.release() }
        verify(exactly = 0) { primary.volume = match { it < 1f } }
    }

    @Test
    fun `nothing is faded in at the end of the queue`() {
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_OFF, true) } returns C.INDEX_UNSET

        startNearTheEnd()

        verify(exactly = 0) { secondary.prepare() }
    }

    @Test
    fun `a pause during the fade silences the incoming track`() {
        startNearTheEnd()

        listener.captured.onIsPlayingChanged(false)

        verify(exactly = 1) { secondary.release() }
        verify { primary.volume = 1f }
    }

    @Test
    fun `the outgoing track advancing hands over at the incoming track's position`() {
        startNearTheEnd()
        every { secondary.currentPosition } returns 4_800L

        listener.captured.onPositionDiscontinuity(position(2), position(7), Player.DISCONTINUITY_REASON_AUTO_TRANSITION)

        verify(exactly = 1) { primary.seekTo(4_800L) }
        verify(exactly = 0) { primary.seekTo(any<Int>(), any<Long>()) }
        verify(exactly = 1) { secondary.release() }
    }

    @Test
    fun `a skip during the fade cancels it`() {
        startNearTheEnd()

        listener.captured.onPositionDiscontinuity(position(2), position(9), Player.DISCONTINUITY_REASON_SEEK)

        verify(exactly = 1) { secondary.release() }
        verify(exactly = 0) { primary.seekTo(any<Long>()) }
    }

    /** Skip-silence moves an item's end in place, and so does the heart: neither touches the queue. */
    @Test
    fun `an item updated where it stands leaves the fade running`() {
        startNearTheEnd()

        listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)

        verify(exactly = 0) { secondary.release() }
    }

    @Test
    fun `a queue change that moves the incoming track cancels the fade`() {
        startNearTheEnd()
        every { primary.getMediaItemAt(7) } returns MediaItem.Builder().setMediaId("11").build()

        listener.captured.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)

        verify(exactly = 1) { secondary.release() }
    }

    @Test
    fun `turning on repeat-one during the fade fades into the repeat instead`() {
        startNearTheEnd()
        every { primary.repeatMode } returns Player.REPEAT_MODE_ONE
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_ONE, true) } returns 2

        listener.captured.onRepeatModeChanged(Player.REPEAT_MODE_ONE)
        scope.testScheduler.runCurrent()

        verify(exactly = 1) { secondary.release() }
        verify(exactly = 1) { secondary.setMediaItem(playing, 0L) }
    }

    @Test
    fun `turning shuffle off during the fade fades into the track next in queue order`() {
        val inOrder = MediaItem.Builder().setMediaId("4").build()
        startNearTheEnd()
        every { primary.shuffleModeEnabled } returns false
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_OFF, false) } returns 3
        every { primary.getMediaItemAt(3) } returns inOrder

        listener.captured.onShuffleModeEnabledChanged(false)
        scope.testScheduler.runCurrent()

        verify(exactly = 1) { secondary.release() }
        verify(exactly = 1) { secondary.setMediaItem(inOrder, 0L) }
    }

    @Test
    fun `a mode change that keeps the incoming track leaves the fade running`() {
        startNearTheEnd()
        every { primary.repeatMode } returns Player.REPEAT_MODE_ALL
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_ALL, true) } returns 7

        listener.captured.onRepeatModeChanged(Player.REPEAT_MODE_ALL)
        scope.testScheduler.runCurrent()

        verify(exactly = 0) { secondary.release() }
        verify(exactly = 1) { secondary.prepare() }
    }

    @Test
    fun `an album playing in order is not faded in the album-aware modes`() {
        playAlbumInOrder()

        startNearTheEnd(CrossfadeMode.SMART)

        verify(exactly = 0) { secondary.prepare() }
    }

    @Test
    fun `a queue in its own order is not faded in the shuffle mode`() {
        every { primary.shuffleModeEnabled } returns false
        every { timeline.getNextWindowIndex(2, Player.REPEAT_MODE_OFF, false) } returns 3
        every { primary.getMediaItemAt(3) } returns shuffledNext

        startNearTheEnd(CrossfadeMode.SHUFFLE_ONLY)

        verify(exactly = 0) { secondary.prepare() }
    }

    /** Skip-silence may be off; the smart fade still does not spend itself on the incoming track's silence. */
    @Test
    fun `the smart mode fades in from where the sound starts`() {
        every { silenceBoundaries.soundStartMs(shuffledNext) } returns 1_800L

        startNearTheEnd(CrossfadeMode.SMART)

        verify(exactly = 1) { secondary.setMediaItem(shuffledNext, 1_800L) }
    }

    /** A skip cancels the fade, so the preview runs the track up to it instead. */
    @Test
    fun `a preview seeks to where the fade begins`() {
        every { primary.currentPosition } returns 100_000L
        startNearTheEnd()

        crossfade.preview()
        scope.testScheduler.runCurrent()

        verify(exactly = 1) { primary.seekTo(192_000L) }
    }

    @Test
    fun `a preview fades even the transition the mode keeps gapless`() {
        playAlbumInOrder()
        startNearTheEnd(CrossfadeMode.SMART)

        crossfade.preview()
        scope.testScheduler.runCurrent()

        verify(exactly = 1) { secondary.prepare() }
    }

    @Test
    fun `a seamless joint is not faded when seamless joints are kept`() {
        every { primary.getMediaItemAt(2) } returns folderTrack()
        every { primary.getMediaItemAt(7) } returns folderTrack()
        every { silenceBoundaries.gapMs(any(), any()) } returns 200L

        startNearTheEnd(CrossfadeMode.EXCEPT_ALBUM, keepsSeamlessJoints = true)

        verify(exactly = 0) { secondary.prepare() }
    }

    private fun folderTrack(): MediaItem {
        val extras = mockk<Bundle> {
            every { getLong(Constants.EXTRA_ALBUM_ID) } returns 0L
            every { getLong(Constants.EXTRA_FOLDER_ID) } returns 9L
        }
        return MediaItem.Builder().setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build()).build()
    }

    private fun playAlbumInOrder() {
        every { primary.getMediaItemAt(2) } returns albumTrack(number = 3)
        every { primary.getMediaItemAt(7) } returns albumTrack(number = 4)
    }

    /** The album id travels in the extras, and a JVM test has no real [Bundle]. */
    private fun albumTrack(number: Int): MediaItem {
        val extras = mockk<Bundle> { every { getLong(Constants.EXTRA_ALBUM_ID) } returns 5L }
        return MediaItem.Builder()
            .setMediaId(number.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTrackNumber(number).setExtras(extras).build())
            .build()
    }
}

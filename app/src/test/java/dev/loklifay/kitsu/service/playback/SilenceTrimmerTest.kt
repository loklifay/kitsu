package dev.loklifay.kitsu.service.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.StoredSilence
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.domain.service.SilenceDetectorService
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Skip-silence as the player sees it: the start is a seek, the end is the item's clipping. Analysis
 * takes seconds, so its result must not be applied to whatever plays by then (a quick skip).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SilenceTrimmerTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val trackSilenceDao = mockk<TrackSilenceDao>(relaxed = true)
    private val detector = mockk<SilenceDetectorService>(relaxed = true)
    private val sessionPlayer = mockk<Player>(relaxed = true)
    private val crossfadeService = mockk<CrossfadeService>()
    private val castCoordinator = mockk<CastCoordinator>()
    private val playbackPreferences =
        MutableStateFlow(PlaybackPreferences(skipSilence = "both", silenceThreshold = THRESHOLD_DB))
    private val crossfadeSettings = MutableStateFlow(CrossfadeSettings.OFF)
    private val fadedOutOf = mutableSetOf<Int>()
    private val listener = slot<Player.Listener>()

    private val queue = mutableListOf(item(1), item(2))

    /** Unset until a test starts a track, so attaching to an idle player seeks nowhere. */
    private var currentIndex = C.INDEX_UNSET
    private var positionMs = 0L

    @BeforeEach
    fun setUp() {
        every { crossfadeService.isCrossfading } returns false
        every { crossfadeService.settings } returns crossfadeSettings
        every { crossfadeService.fadesOutOf(any(), any()) } answers { secondArg<Int>() in fadedOutOf }
        every { castCoordinator.isCasting } returns false

        every { sessionPlayer.addListener(capture(listener)) } returns Unit
        every { sessionPlayer.mediaItemCount } answers { queue.size }
        every { sessionPlayer.getMediaItemAt(any()) } answers { queue[firstArg()] }
        every { sessionPlayer.currentMediaItemIndex } answers { currentIndex }
        every { sessionPlayer.currentMediaItem } answers { queue.getOrNull(currentIndex) }
        every { sessionPlayer.nextMediaItemIndex } answers {
            (currentIndex + 1).takeIf { it in queue.indices } ?: C.INDEX_UNSET
        }
        every { sessionPlayer.currentPosition } answers { positionMs }
        every { sessionPlayer.seekTo(any<Long>()) } answers { positionMs = firstArg() }
        every { sessionPlayer.replaceMediaItems(any(), any(), any()) } answers {
            val from = firstArg<Int>()
            val replacements = thirdArg<List<MediaItem>>()
            repeat(secondArg<Int>() - from) { queue.removeAt(from) }
            queue.addAll(from, replacements)
        }

        coEvery { trackDao.getTrackById(any()) } answers { track(firstArg()) }
        coEvery { trackSilenceDao.getByTrackId(any()) } answers { silence(firstArg()) }
        coEvery { trackSilenceDao.getWithDurations(any()) } answers {
            firstArg<List<Long>>().map { id -> StoredSilence(silence(id), TRACK_DURATION_MS) }
        }
    }

    private fun attach(): SilenceTrimmer {
        val preferences = mockk<UserPreferencesRepository> {
            every { playbackPreferences } returns this@SilenceTrimmerTest.playbackPreferences
        }
        val boundaries = SilenceBoundaries(
            trackDao = trackDao,
            trackSilenceDao = trackSilenceDao,
            silenceDetectorService = detector,
            userPreferencesRepository = preferences,
            ioDispatcher = dispatcher,
            scope = scope,
        )
        return SilenceTrimmer(boundaries, crossfadeService, castCoordinator, scope).also {
            it.attach(
                PlaybackHost(
                    exoPlayer = mockk<ExoPlayer>(relaxed = true),
                    endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                    sessionPlayer = sessionPlayer,
                    session = mockk<MediaLibrarySession>(relaxed = true),
                ),
            )
            scope.testScheduler.advanceUntilIdle()
        }
    }

    private fun startTrack(index: Int) {
        currentIndex = index
        positionMs = 0L
        listener.captured.onMediaItemTransition(queue[index], Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
    }

    private fun queueChanged() {
        listener.captured.onTimelineChanged(
            mockk<Timeline>(relaxed = true),
            Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED,
        )
    }

    private fun endOf(index: Int): Long = queue[index].clippingConfiguration.endPositionMs

    @Test
    fun `the leading silence of the track that is playing is skipped`() {
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        verify(exactly = 1) { sessionPlayer.seekTo(2_000L) }
    }

    @Test
    fun `the end of a track is the player's to reach, not a skip to the next one`() {
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        assertEquals(CONTENT_END_MS, endOf(0))
        verify(exactly = 0) { sessionPlayer.seekToNextMediaItem() }
    }

    /** The queue is analysed one track ahead, so the next track is already clipped when it starts. */
    @Test
    fun `the track after the one playing is clipped before it starts`() {
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        assertEquals(CONTENT_END_MS, endOf(1))
    }

    @Test
    fun `a track appended to the queue is clipped as it arrives`() {
        attach()
        queue += item(3)

        queueChanged()
        scope.testScheduler.advanceUntilIdle()

        assertEquals(CONTENT_END_MS, endOf(2))
    }

    @Test
    fun `boundaries that arrive after a skip are not applied to the next track`() {
        val leadingSilence = slot<(Long) -> Unit>()
        coEvery { trackSilenceDao.getByTrackId(1) } returns null
        coEvery { trackSilenceDao.getWithDurations(any()) } returns emptyList()
        coEvery { detector.analyzeAndSave(1, any(), any(), any(), capture(leadingSilence)) } coAnswers {
            delay(ANALYSIS_MS)
            null
        }
        attach()
        startTrack(0)
        scope.testScheduler.runCurrent()

        startTrack(1)
        scope.testScheduler.advanceUntilIdle()
        // What the analysis of the track left behind reports, once the next one is already playing.
        leadingSilence.captured.invoke(5_000L)
        scope.testScheduler.advanceUntilIdle()

        verify(exactly = 0) { sessionPlayer.seekTo(5_000L) }
    }

    @Test
    fun `a new silence threshold finds the boundaries again instead of reusing the old ones`() {
        coEvery { detector.analyzeAndSave(1, any(), -40, any(), any()) } returns
            TrackSilenceEntity(1, 3_000L, CONTENT_END_MS, -40)
        attach()
        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        playbackPreferences.value = playbackPreferences.value.copy(silenceThreshold = -40)
        scope.testScheduler.advanceUntilIdle()

        verify(exactly = 1) { sessionPlayer.seekTo(3_000L) }
    }

    /** Moving the end past what the renderers have already read would cut the sound mid-word. */
    @Test
    fun `an end about to pass is not moved under the playing track`() {
        currentIndex = 0
        positionMs = CONTENT_END_MS - 500L

        attach()

        assertEquals(C.TIME_END_OF_SOURCE, endOf(0))
        assertEquals(CONTENT_END_MS, endOf(1))
    }

    /** A Cast queue replaces an item by removing and adding it, which would restart the track. */
    @Test
    fun `the track playing on a Cast device is left alone`() {
        every { castCoordinator.isCasting } returns true
        currentIndex = 0

        attach()

        assertEquals(C.TIME_END_OF_SOURCE, endOf(0))
        assertEquals(CONTENT_END_MS, endOf(1))
    }

    @Test
    fun `switching the skip off gives every track its own end back`() {
        attach()
        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        playbackPreferences.value = playbackPreferences.value.copy(skipSilence = "off")
        scope.testScheduler.advanceUntilIdle()

        assertEquals(C.TIME_END_OF_SOURCE, endOf(0))
        assertEquals(C.TIME_END_OF_SOURCE, endOf(1))
    }

    @Test
    fun `only the start is skipped in the mode that asks for it`() {
        playbackPreferences.value = playbackPreferences.value.copy(skipSilence = "start")
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        verify(exactly = 1) { sessionPlayer.seekTo(2_000L) }
        assertEquals(C.TIME_END_OF_SOURCE, endOf(0))
    }

    @Test
    fun `the smart crossfade ends the track it fades out of where its sound does`() {
        playbackPreferences.value = playbackPreferences.value.copy(skipSilence = "off")
        crossfadeSettings.value = CrossfadeSettings(6_000L, FadeCurve.EQUAL_POWER, CrossfadeMode.SMART)
        fadedOutOf += 0
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        assertEquals(CONTENT_END_MS, endOf(0))
        verify(exactly = 0) { sessionPlayer.seekTo(any<Long>()) }
    }

    /** An album playing in order is gapless: the pause between its tracks is the album's own. */
    @Test
    fun `the smart crossfade leaves the end of a gapless transition alone`() {
        playbackPreferences.value = playbackPreferences.value.copy(skipSilence = "off")
        crossfadeSettings.value = CrossfadeSettings(6_000L, FadeCurve.EQUAL_POWER, CrossfadeMode.SMART)
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        assertEquals(C.TIME_END_OF_SOURCE, endOf(0))
        assertEquals(C.TIME_END_OF_SOURCE, endOf(1))
    }

    /** Whether a joint is seamless can only be known once both of its tracks are measured. */
    @Test
    fun `keeping seamless joints measures the tracks with skip-silence off`() {
        playbackPreferences.value = playbackPreferences.value.copy(skipSilence = "off")
        crossfadeSettings.value =
            CrossfadeSettings(6_000L, FadeCurve.EQUAL_POWER, CrossfadeMode.EXCEPT_ALBUM, keepsSeamlessJoints = true)
        attach()

        startTrack(0)
        scope.testScheduler.advanceUntilIdle()

        coVerify { trackSilenceDao.getByTrackId(1) }
        coVerify { trackSilenceDao.getByTrackId(2) }
        verify(exactly = 0) { sessionPlayer.seekTo(any<Long>()) }
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = TRACK_DURATION_MS,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 0,
    )

    private fun silence(id: Long) = TrackSilenceEntity(id, 2_000L, CONTENT_END_MS, THRESHOLD_DB)

    private companion object {
        const val TRACK_DURATION_MS = 240_000L
        const val CONTENT_END_MS = 235_000L
        const val THRESHOLD_DB = -50
        const val ANALYSIS_MS = 3_000L

        fun item(id: Long) = MediaItem.Builder()
            .setMediaId(id.toString())
            .setMediaMetadata(MediaMetadata.Builder().setDurationMs(TRACK_DURATION_MS).build())
            .build()
    }
}

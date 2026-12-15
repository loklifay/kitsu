package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.PrivacyPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.util.ElapsedClock
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * History is written for the track that was leaving: `onMediaItemTransition` fires after the player
 * advanced, so id and time played come from the [ListeningTimer]. The clock is injected.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackTelemetryTest {

    private var now = 1_000_000L

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val trackStatsDao = mockk<TrackStatsDao>(relaxed = true)
    private val historyDao = mockk<PlaybackHistoryDao>(relaxed = true)
    private val player = mockk<Player>(relaxed = true)

    private var privacy = PrivacyPreferences(privateMode = false, saveHistory = true, saveStatistics = true)
    private var privacyChanges: Flow<PrivacyPreferences>? = null
    private var playback = PlaybackPreferences(rememberPosition = 0)

    /** Both components listen, and the timer is attached first, exactly as the service does it. */
    private val listeners = mutableListOf<Player.Listener>()

    @Before
    fun setUp() {
        every { player.addListener(capture(listeners)) } returns Unit
        every { player.playbackState } returns Player.STATE_READY
        every { player.isPlaying } returns true
        every { player.playbackParameters } returns PlaybackParameters.DEFAULT
    }

    private lateinit var serviceScope: TestScope

    private fun attachTelemetry(writeDispatcher: TestDispatcher = UnconfinedTestDispatcher()): PlaybackTelemetry {
        serviceScope = TestScope(UnconfinedTestDispatcher(writeDispatcher.scheduler))
        val preferences = mockk<UserPreferencesRepository> {
            every { privacyPreferences } returns (privacyChanges ?: flowOf(privacy))
            every { playbackPreferences } returns flowOf(playback)
        }
        val timer = ListeningTimer(clock = WallClock { now }, elapsed = ElapsedClock { now })
        val telemetry = PlaybackTelemetry(
            trackDao = trackDao,
            trackStatsDao = trackStatsDao,
            playbackHistoryDao = historyDao,
            userPreferencesRepository = preferences,
            listeningTimer = timer,
            ioDispatcher = writeDispatcher,
            scope = serviceScope,
            writeScope = TestScope(writeDispatcher),
        )
        val host = PlaybackHost(
            exoPlayer = mockk<ExoPlayer>(relaxed = true),
            endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
            sessionPlayer = player,
            session = mockk<MediaLibrarySession>(relaxed = true),
        )
        timer.attach(host)
        telemetry.attach(host)
        return telemetry
    }

    private fun item(id: Long, durationMs: Long = 0L) = MediaItem.Builder()
        .setMediaId(id.toString())
        .setMediaMetadata(MediaMetadata.Builder().setDurationMs(durationMs).build())
        .build()

    private fun dispatch(event: Player.Listener.() -> Unit) = listeners.toList().forEach(event)

    private fun startTrack(id: Long, durationMs: Long = 0L) {
        val started = item(id, durationMs)
        every { player.currentMediaItem } returns started
        dispatch { onMediaItemTransition(started, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) }
    }

    private fun pause() = dispatch {
        onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
    }

    private fun storedTrack(id: Long, savedPosition: Long) {
        coEvery { trackDao.getTrackById(id) } returns TrackEntity(
            id = id,
            title = "Track",
            artist = "Artist",
            duration = 300_000L,
            filePath = "/music/$id.mp3",
            fileName = "$id.mp3",
            fileSize = 0,
        )
        coEvery { trackStatsDao.getByTrackId(id) } returns TrackStatsEntity(trackId = id, savedPosition = savedPosition)
    }

    @Test
    fun `history is attributed to the track that was leaving`() {
        attachTelemetry()

        startTrack(1)
        now += 6_000
        startTrack(2)

        coVerify(exactly = 1) {
            historyDao.insert(match { it.trackId == 1L && it.durationPlayed == 6_000L })
        }
    }

    @Test
    fun `a track that barely played is not written down`() {
        attachTelemetry()

        startTrack(1)
        now += 3_000
        startTrack(2)

        coVerify(exactly = 0) { historyDao.insert(any()) }
    }

    /** Wall-clock timing would put the whole pause in the history; only what was heard belongs there. */
    @Test
    fun `time spent on pause is not listening time`() {
        attachTelemetry()

        startTrack(1)
        now += 10_000
        dispatch { onIsPlayingChanged(false) }
        now += 3_600_000
        dispatch { onIsPlayingChanged(true) }
        now += 5_000
        startTrack(2)

        coVerify(exactly = 1) {
            historyDao.insert(match { it.trackId == 1L && it.durationPlayed == 15_000L })
        }
    }

    @Test
    fun `reaching the end of a track marks the play as completed`() {
        attachTelemetry()

        startTrack(1)
        now += 200_000
        every { player.playbackState } returns Player.STATE_ENDED
        dispatch { onPlaybackStateChanged(Player.STATE_ENDED) }

        coVerify(exactly = 1) { historyDao.insert(match { it.trackId == 1L && it.completedPlayback }) }
    }

    /** The timer is cleared on the first record, so a repeated end event cannot double-count. */
    @Test
    fun `the end of a track is recorded once`() {
        attachTelemetry()

        startTrack(1)
        now += 200_000
        every { player.playbackState } returns Player.STATE_ENDED
        dispatch { onPlaybackStateChanged(Player.STATE_ENDED) }
        dispatch { onPlaybackStateChanged(Player.STATE_ENDED) }

        coVerify(exactly = 1) { historyDao.insert(any()) }
    }

    /** No player event closes the listen of a service dying mid-track, so detaching has to. */
    @Test
    fun `the listen in progress is written down when the service goes away`() {
        val telemetry = attachTelemetry()

        startTrack(1)
        now += 30_000
        telemetry.detach()

        coVerify(exactly = 1) {
            historyDao.insert(match { it.trackId == 1L && it.durationPlayed == 30_000L })
        }
    }

    /** The service scope is cancelled straight after the components detach. */
    @Test
    fun `the last listen outlives the service scope`() {
        val writes = StandardTestDispatcher()
        val telemetry = attachTelemetry(writeDispatcher = writes)

        startTrack(1)
        now += 30_000
        telemetry.detach()
        serviceScope.cancel()
        writes.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { historyDao.insert(match { it.trackId == 1L }) }
    }

    /** An externally opened file plays under a negative id with no row, and a foreign key would refuse it. */
    @Test
    fun `pausing an external file stores no resume point`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(-1)
        every { player.currentPosition } returns 42_000L
        every { player.duration } returns 300_000L

        pause()

        coVerify(exactly = 0) { trackStatsDao.updateSavedPosition(any(), any()) }
    }

    @Test
    fun `private mode writes neither history nor play counts`() {
        privacy = PrivacyPreferences(privateMode = true, saveHistory = true, saveStatistics = true)
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        startTrack(2)

        coVerify(exactly = 0) { historyDao.insert(any()) }
        coVerify(exactly = 0) { trackStatsDao.incrementPlayCount(any(), any()) }
    }

    @Test
    fun `statistics can be off while history keeps recording`() {
        privacy = PrivacyPreferences(privateMode = false, saveHistory = true, saveStatistics = false)
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        startTrack(2)

        coVerify(exactly = 1) { historyDao.insert(match { it.inHistory && !it.inStatistics }) }
        coVerify(exactly = 0) { trackStatsDao.incrementPlayCount(any(), any()) }
    }

    /** The statistics screen reads the same rows the history does; without history they are kept for it alone. */
    @Test
    fun `history can be off while statistics keep counting`() {
        privacy = PrivacyPreferences(privateMode = false, saveHistory = false, saveStatistics = true)
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        startTrack(2)

        coVerify(exactly = 1) { historyDao.insert(match { !it.inHistory && it.inStatistics && it.heard }) }
        coVerify(exactly = 1) { trackStatsDao.incrementPlayCount(1L, any()) }
    }

    @Test
    fun `with both off nothing is written`() {
        privacy = PrivacyPreferences(privateMode = false, saveHistory = false, saveStatistics = false)
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        startTrack(2)

        coVerify(exactly = 0) { historyDao.insert(any()) }
    }

    @Test
    fun `a track partly heard in private mode leaves nothing behind once the mode is off`() {
        val settings = MutableStateFlow(privacy.copy(privateMode = true))
        privacyChanges = settings
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        settings.value = privacy
        now += 40_000
        startTrack(2, durationMs = 100_000L)
        now += 60_000
        startTrack(3)

        coVerify(exactly = 0) { historyDao.insert(match { it.trackId == 1L }) }
        coVerify(exactly = 0) { trackStatsDao.incrementPlayCount(1L, any()) }
        coVerify(exactly = 1) { historyDao.insert(match { it.trackId == 2L && it.inHistory && it.inStatistics }) }
    }

    @Test
    fun `a setting off for part of a track keeps the track out of that setting alone`() {
        val settings = MutableStateFlow(privacy)
        privacyChanges = settings
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 30_000
        settings.value = privacy.copy(saveHistory = false)
        now += 10_000
        settings.value = privacy
        now += 60_000
        startTrack(2)

        coVerify(exactly = 1) { historyDao.insert(match { !it.inHistory && it.inStatistics }) }
        coVerify(exactly = 1) { trackStatsDao.incrementPlayCount(1L, any()) }
    }

    @Test
    fun `private mode tried during a pause takes nothing from the track`() {
        val settings = MutableStateFlow(privacy)
        privacyChanges = settings
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 30_000
        dispatch { onIsPlayingChanged(false) }
        settings.value = privacy.copy(privateMode = true)
        settings.value = privacy
        dispatch { onIsPlayingChanged(true) }
        now += 30_000
        startTrack(2)

        coVerify(exactly = 1) { historyDao.insert(match { it.durationPlayed == 60_000L && it.inHistory }) }
    }

    @Test
    fun `a listen is not written before the settings are read, and obeys them once they are`() {
        val settings = MutableSharedFlow<PrivacyPreferences>()
        privacyChanges = settings
        attachTelemetry()

        startTrack(1, durationMs = 100_000L)
        now += 60_000
        startTrack(2, durationMs = 100_000L)
        now += 30_000
        dispatch { onIsPlayingChanged(false) }
        serviceScope.launch { settings.emit(privacy.copy(privateMode = true)) }
        serviceScope.launch { settings.emit(privacy) }
        dispatch { onIsPlayingChanged(true) }
        now += 60_000
        startTrack(3, durationMs = 100_000L)
        now += 60_000
        startTrack(4)

        coVerify(exactly = 1) { historyDao.insert(any()) }
        coVerify(exactly = 1) { historyDao.insert(match { it.trackId == 3L }) }
    }

    @Test
    fun `a short track heard through is written down`() {
        attachTelemetry()

        startTrack(1, durationMs = 4_000L)
        now += 4_000
        startTrack(2)

        coVerify(exactly = 1) {
            historyDao.insert(match { it.durationPlayed == 4_000L && it.heard && it.inHistory && it.inStatistics })
        }
        coVerify(exactly = 1) { trackStatsDao.incrementPlayCount(1L, any()) }
    }

    @Test
    fun `a skip is written with its time but not as a play`() {
        attachTelemetry()

        startTrack(1, durationMs = 300_000L)
        now += 6_000
        startTrack(2)

        coVerify(exactly = 1) { historyDao.insert(match { it.durationPlayed == 6_000L && !it.heard }) }
    }

    @Test
    fun `pausing stores the resume point`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(9)
        every { player.currentPosition } returns 42_000L
        every { player.duration } returns 300_000L

        pause()

        coVerify(exactly = 1) { trackStatsDao.updateSavedPosition(9L, 42_000L) }
    }

    /** The end of the queue pauses at `duration`; storing that would make the track replay-and-end forever. */
    @Test
    fun `a track that ran out keeps no resume point`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(9)
        every { player.currentPosition } returns 300_000L
        every { player.duration } returns 300_000L
        every { player.playbackState } returns Player.STATE_ENDED

        pause()

        coVerify(exactly = 0) { trackStatsDao.updateSavedPosition(any(), any()) }
    }

    @Test
    fun `a track shorter than the threshold keeps no resume point`() {
        playback = PlaybackPreferences(rememberPosition = 10)
        attachTelemetry()
        every { player.currentMediaItem } returns item(9)
        every { player.currentPosition } returns 42_000L
        every { player.duration } returns 300_000L

        pause()

        coVerify(exactly = 0) { trackStatsDao.updateSavedPosition(any(), any()) }
    }

    @Test
    fun `a stored resume point is seeked to once and then cleared`() {
        attachTelemetry()
        storedTrack(3, savedPosition = 120_000L)

        startTrack(3)

        verify(exactly = 1) { player.seekTo(120_000L) }
        coVerify(exactly = 1) { trackStatsDao.clearSavedPosition(3L) }
    }

    /** A skip while the resume point was being read: it belongs to the track left behind, which keeps it. */
    @Test
    fun `a resume point read late is not applied to the next track`() {
        val reads = StandardTestDispatcher()
        attachTelemetry(writeDispatcher = reads)
        storedTrack(3, savedPosition = 120_000L)

        startTrack(3)
        every { player.currentMediaItem } returns item(4)
        dispatch { onMediaItemTransition(item(4), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }
        reads.scheduler.advanceUntilIdle()

        verify(exactly = 0) { player.seekTo(any<Long>()) }
        coVerify(exactly = 0) { trackStatsDao.clearSavedPosition(3L) }
    }

    /** The queue comes back with its own position, which is the fresher of the two. */
    @Test
    fun `a queue restored past its resume point is left where it stands`() {
        attachTelemetry()
        storedTrack(3, savedPosition = 30_000L)
        every { player.currentPosition } returns 120_000L

        startTrack(3)

        verify(exactly = 0) { player.seekTo(any<Long>()) }
        coVerify(exactly = 1) { trackStatsDao.clearSavedPosition(3L) }
    }

    @Test
    fun `a queue loaded at its own place stays there behind the track's point`() {
        attachTelemetry()
        storedTrack(3, savedPosition = 120_000L)
        every { player.currentPosition } returns 30_000L
        every { player.currentMediaItem } returns item(3)

        dispatch { onMediaItemTransition(item(3), Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) }

        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    @Test
    fun `a queue loaded at the start of a track goes on from the track's point`() {
        attachTelemetry()
        storedTrack(3, savedPosition = 120_000L)
        every { player.currentPosition } returns 0L
        every { player.currentMediaItem } returns item(3)

        dispatch { onMediaItemTransition(item(3), Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) }

        verify(exactly = 1) { player.seekTo(120_000L) }
    }

    @Test
    fun `seeking while paused moves the resume point, and seeking to the start drops it`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(9)
        every { player.duration } returns 300_000L
        every { player.currentPosition } returns 120_000L
        pause()

        seekTo(30_000L)
        coVerify(exactly = 1) { trackStatsDao.updateSavedPosition(9L, 30_000L) }

        seekTo(0L)
        coVerify(exactly = 1) { trackStatsDao.clearSavedPosition(9L) }
    }

    @Test
    fun `a seek in a track that was not paused in leaves no resume point`() {
        attachTelemetry()
        every { player.duration } returns 300_000L
        every { player.currentMediaItem } returns item(3)
        pause()
        every { player.currentMediaItem } returns item(4)
        dispatch { onMediaItemTransition(item(4), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }

        seekTo(1_500L)

        coVerify(exactly = 0) { trackStatsDao.updateSavedPosition(4L, any()) }
    }

    @Test
    fun `seeking to the start of a track skipped to while paused drops its resume point`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(4)
        dispatch { onMediaItemTransition(item(4), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }

        seekTo(0L)

        coVerify(exactly = 1) { trackStatsDao.clearSavedPosition(4L) }
    }

    private fun seekTo(positionMs: Long) {
        every { player.currentPosition } returns positionMs
        val position = Player.PositionInfo(null, 0, null, null, 0, positionMs, positionMs, -1, -1)
        dispatch { onPositionDiscontinuity(position, position, Player.DISCONTINUITY_REASON_SEEK) }
    }

    /** The buffering after a skip must not write a resume point a few milliseconds into the new track. */
    @Test
    fun `a buffering stall leaves no resume point`() {
        attachTelemetry()
        every { player.currentMediaItem } returns item(9)
        every { player.currentPosition } returns 40L
        every { player.duration } returns 300_000L

        dispatch { onIsPlayingChanged(false) }

        coVerify(exactly = 0) { trackStatsDao.updateSavedPosition(any(), any()) }
    }

    /** A pause on the way must not keep the track in "Continue" after it has been heard through. */
    @Test
    fun `a track heard to its end drops its resume point`() {
        attachTelemetry()

        startTrack(1)
        now += 30_000
        startTrack(2)

        coVerify(exactly = 1) { trackStatsDao.clearSavedPosition(1L) }
    }

    @Test
    fun `a skipped track keeps its resume point`() {
        attachTelemetry()

        startTrack(1)
        now += 30_000
        dispatch { onMediaItemTransition(item(2), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }

        coVerify(exactly = 0) { trackStatsDao.clearSavedPosition(1L) }
    }

    /** Repeat-one must not jump back to wherever the track was once paused. */
    @Test
    fun `a repeated track starts from the beginning`() {
        attachTelemetry()
        storedTrack(3, savedPosition = 120_000L)

        dispatch { onMediaItemTransition(item(3), Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) }

        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    /** A seek inside the current track re-fires the transition; restoring there would fight the user. */
    @Test
    fun `seeking within a track restores nothing`() {
        attachTelemetry()

        dispatch { onMediaItemTransition(item(3), Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) }

        coVerify(exactly = 0) { trackDao.getTrackById(any()) }
    }

    /** A counter that grew on every start would put a list of skips on top of "most played". */
    @Test
    fun `a skipped track is not counted as a play`() {
        attachTelemetry()

        startTrack(7, durationMs = 300_000L)
        now += 20_000
        startTrack(8)

        coVerify(exactly = 0) { trackStatsDao.incrementPlayCount(any(), any()) }
    }

    @Test
    fun `the play count is credited once half the track has been heard`() {
        attachTelemetry()
        val startedAt = now

        startTrack(7, durationMs = 300_000L)
        now += 150_000
        startTrack(8)

        coVerify(exactly = 1) { trackStatsDao.incrementPlayCount(7L, startedAt) }
    }
}

package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.os.PowerManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.Lazy
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.domain.model.RepeatMode
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.ScrobblerService
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.showsPause
import dev.loklifay.kitsu.widget.WidgetPublisher
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tells everything outside the session what is playing: the widgets and the scrobbler. */
@UnstableApi
@ServiceScoped
class NowPlayingPublisher @Inject constructor(
    service: Service,
    private val lyricsResolver: Lazy<TrackLyricsResolver>,
    private val lyricsParser: LyricsParserService,
    private val lyricsOffsets: LyricsOffsetDao,
    private val userLyrics: UserLyrics,
    private val preferences: UserPreferencesRepository,
    private val scrobblerService: Lazy<ScrobblerService>,
    private val listeningTimer: ListeningTimer,
    private val nowPlayingFavorite: NowPlayingFavorite,
    private val widgetPublisher: WidgetPublisher,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    @param:ApplicationScope private val writeScope: CoroutineScope,
) : PlaybackComponent {

    private val powerManager = service.applicationContext.getSystemService(PowerManager::class.java)

    private var host: PlaybackHost? = null

    private var positionTicker: Job? = null

    private var publishJob: Job? = null

    private var lyricsJob: Job? = null

    private val shownTrack = MutableStateFlow<Track?>(null)

    /** [ListeningTimer.listensOpened] at the last announcement to the scrobbler. */
    private var announcedListens = 0

    @Volatile
    private var lyrics = WidgetLyrics()

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            scrobbleIfHeard(listeningTimer.lastListen)
            if (mediaItem != null) showLyricsOf(mediaItem)
            announceNewListen(mediaItem)
            publish()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // The last track of a queue ends without a transition, so it is scrobbled here.
            if (playbackState == Player.STATE_ENDED) scrobbleIfHeard(listeningTimer.lastListen)
            publish()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            announceNewListen(host?.sessionPlayer?.currentMediaItem)
            publish()
            retimePositionTicker()
        }

        // The button follows the intent, which a press during buffering changes without moving isPlaying.
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = publish()

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = publish()

        override fun onRepeatModeChanged(repeatMode: Int) = publish()
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        retimePositionTicker()
        lyricsJob = scope.launch { followWidgetLyrics() }
        // Both pull in Retrofit, Moshi and OkHttp; built lazily here they stay off the main thread.
        scope.launch(ioDispatcher) {
            scrobblerService.get()
            lyricsResolver.get()
        }
    }

    override fun detach() {
        positionTicker?.cancel()
        positionTicker = null
        lyricsJob?.cancel()
        lyricsJob = null
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
        scrobbleIfHeard(listeningTimer.current())
        scrobblerService.get().onPlaybackStopped()
    }

    /** The bar a listen has to clear lives in [ListeningTimer.Listen]; the scrobbler only obeys. */
    private fun scrobbleIfHeard(listen: ListeningTimer.Listen?) {
        if (listen?.heard == true) scrobblerService.get().onTrackHeard(listen.startedAtMs)
    }

    fun publish() {
        val player = host?.sessionPlayer ?: return
        val item = player.currentMediaItem
        val track = item?.toTrack(
            durationMs = player.duration.coerceAtLeast(0),
            favoriteOverride = nowPlayingFavorite.of(item),
        )
        val positionMs = player.currentPosition.coerceAtLeast(0)

        val state = PlaybackState(
            playbackStatus = if (player.showsPause()) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
            currentTrack = track,
            positionMs = positionMs,
            durationMs = player.duration.coerceAtLeast(0),
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = RepeatMode.fromMedia3RepeatMode(player.repeatMode),
        )
        val (line, nextLine) = lyricWindow(positionMs)
        // A track change arrives as three callbacks, so only the last is written. The stop button
        // publishes right before the service goes away, hence the process-wide scope.
        publishJob?.cancel()
        publishJob = writeScope.launch { widgetPublisher.publish(state, line, nextLine) }
    }

    /**
     * The widgets have no clock of their own (`updatePeriodMillis` bottoms out at half an hour). Ticks
     * run only while visible, because each one is a recomposition and an IPC.
     */
    private fun retimePositionTicker() {
        positionTicker?.cancel()
        positionTicker = null
        val player = host?.sessionPlayer?.takeIf { it.isPlaying } ?: return
        positionTicker = scope.launch {
            while (isActive) {
                // Aligned to the second the widget prints, so its clock never skips one.
                delay(POSITION_TICK_MS - player.currentPosition.coerceAtLeast(0) % POSITION_TICK_MS)
                if (powerManager.isInteractive && widgetPublisher.hasProgressWidgets()) {
                    val positionMs = player.currentPosition.coerceAtLeast(0)
                    val (line, nextLine) = lyricWindow(positionMs)
                    widgetPublisher.publishProgress(positionMs, line, nextLine)
                }
            }
        }
    }

    /**
     * The current line and the next one (or the current line's translation, when shown). Before the
     * first timestamp the current line is empty and the next one is the opening line.
     */
    private fun lyricWindow(positionMs: Long): Pair<String, String> {
        val (lines, offsetMs, showTranslation) = lyrics
        if (lines.isEmpty()) return "" to ""
        val index = if (lines.isTimed()) lyricsParser.findCurrentLineIndex(lines, positionMs + offsetMs) else 0
        val line = lines.getOrNull(index)
        val translation = line?.translation?.takeIf { showTranslation }?.replace("\n", " / ")
        return line?.text.orEmpty() to (translation ?: lines.getOrNull(index + 1)?.text.orEmpty())
    }

    /** Announced on the first sound: a track chosen while paused is not playing yet. */
    private fun announceNewListen(mediaItem: MediaItem?) {
        val opened = listeningTimer.listensOpened
        if (opened == announcedListens) return
        announcedListens = opened
        val startedAtMs = listeningTimer.current()?.startedAtMs ?: return
        if (mediaItem != null) scrobblerService.get().onTrackStarted(mediaItem.toPlayingTrack(), startedAtMs)
    }

    private fun MediaItem.toPlayingTrack(): Track =
        toTrack(durationMs = host?.sessionPlayer?.duration?.coerceAtLeast(0) ?: 0L)

    private fun showLyricsOf(mediaItem: MediaItem) {
        val track = mediaItem.toPlayingTrack()
        // A repeated track keeps its lyrics: the flow below emits only for a different one.
        if (track == shownTrack.value) return
        lyrics = WidgetLyrics()
        shownTrack.value = track
    }

    /** Read only while a 4×4 widget, the one that prints them, is placed; placing one loads them at once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followWidgetLyrics() {
        combine(shownTrack, widgetPublisher.lyricsWidgetPlaced) { track, placed -> track.takeIf { placed } }
            .flatMapLatest { track -> track?.let(::widgetLyricsOf) ?: flowOf(WidgetLyrics()) }
            .collect {
                if (it == lyrics) return@collect
                lyrics = it
                publish()
            }
    }

    /**
     * The lyrics the app would show, without a network request. Followed continuously, so an edit,
     * offset or prefetched answer reaches the widget.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun widgetLyricsOf(track: Track): Flow<WidgetLyrics> {
        val resolver = lyricsResolver.get()
        val lines = merge(
            flowOf(track.id),
            userLyrics.changes.filter { it.trackId == track.id },
            resolver.cachedAnswerChanges(track),
        )
            .mapLatest { withContext(ioDispatcher) { resolver.resolveOffline(track)?.lines.orEmpty() } }
        return combine(
            lines,
            lyricsOffsets.observe(track.id),
            preferences.preferenceFlow(PreferenceKeys.WIDGET_LYRICS_TRANSLATION, false),
        ) { current, offsetMs, translation -> WidgetLyrics(current, offsetMs ?: 0L, translation) }
    }
}

private data class WidgetLyrics(
    val lines: List<LyricsLine> = emptyList(),
    val offsetMs: Long = 0L,
    val showTranslation: Boolean = false,
)

/** The widget prints whole seconds, so a faster tick would only cost writes. */
private const val POSITION_TICK_MS = 1_000L

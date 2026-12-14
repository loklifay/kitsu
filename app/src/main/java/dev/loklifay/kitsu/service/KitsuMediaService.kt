package dev.loklifay.kitsu.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import coil3.ImageLoader
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import dev.loklifay.kitsu.MainActivity
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.DspMeter
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.SpectrumFrames
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.playback.AbLoopEnforcer
import dev.loklifay.kitsu.service.playback.AudioFocusController
import dev.loklifay.kitsu.service.playback.AudioOutputController
import dev.loklifay.kitsu.service.playback.BufferingStallWatch
import dev.loklifay.kitsu.service.playback.CastNetworkLock
import dev.loklifay.kitsu.service.playback.DeletedTracksRemoval
import dev.loklifay.kitsu.service.playback.ExternalEqualizerSession
import dev.loklifay.kitsu.service.playback.ListeningTimer
import dev.loklifay.kitsu.service.playback.LyricsPrefetcher
import dev.loklifay.kitsu.service.playback.MotionGestureController
import dev.loklifay.kitsu.service.playback.NowPlayingFavorite
import dev.loklifay.kitsu.service.playback.NowPlayingPublisher
import dev.loklifay.kitsu.service.playback.OutputModeController
import dev.loklifay.kitsu.service.playback.PlaybackErrorRecovery
import dev.loklifay.kitsu.service.playback.PlaybackModePersistence
import dev.loklifay.kitsu.service.playback.PlaybackSettingsBinder
import dev.loklifay.kitsu.service.playback.PlaybackTelemetry
import dev.loklifay.kitsu.service.playback.PlaybackVolume
import dev.loklifay.kitsu.service.playback.PlayerReactionRecorder
import dev.loklifay.kitsu.service.playback.QueueContinuation
import dev.loklifay.kitsu.service.playback.QueuePersistence
import dev.loklifay.kitsu.service.playback.QueueSourceFeeder
import dev.loklifay.kitsu.service.playback.QueueUndo
import dev.loklifay.kitsu.service.playback.ReplacedFileReload
import dev.loklifay.kitsu.service.playback.ReplayGainController
import dev.loklifay.kitsu.service.playback.SignalPathMonitor
import dev.loklifay.kitsu.service.playback.SilenceTrimmer
import dev.loklifay.kitsu.service.playback.TrackPlaybackParameters
import dev.loklifay.kitsu.service.playback.TrimmableMediaSourceFactory
import dev.loklifay.kitsu.service.playback.VolumeGestureController
import dev.loklifay.kitsu.service.playback.dsp.AudioSinkProbe
import dev.loklifay.kitsu.service.playback.dsp.KitsuRenderersFactory
import dev.loklifay.kitsu.service.playback.dsp.kitsuLoadControl
import dev.loklifay.kitsu.service.session.KitsuLibraryCallback
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import dev.loklifay.kitsu.util.AppLanguage
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Owns the player, the session and the notification; playback behaviour lives in [PlaybackComponent]s from Hilt's
 * `ServiceComponent`, new per instance, which is why the player must never be a process-wide singleton.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class KitsuMediaService : MediaLibraryService() {

    // Built in onCreate, released in onDestroy: a released singleton would be re-injected into the
    // next service instance and crash.
    private lateinit var exoPlayer: ExoPlayer

    // What the session and every "next" action go through, so endless shuffle can take over when
    // a shuffled queue runs out. See EndlessShufflePlayer.
    private lateinit var endlessPlayer: EndlessShufflePlayer

    /**
     * What the session plays through: `CastPlayer` swaps its delegate as Cast sessions come and go, so everything
     * above keeps working while remote. The outermost `ReceiverClippingPlayer` keeps a cue track's time on the
     * receiver.
     */
    private lateinit var sessionPlayer: Player

    @Inject lateinit var imageLoader: ImageLoader

    @Inject lateinit var castCoordinator: CastCoordinator

    @Inject lateinit var libraryCallback: KitsuLibraryCallback

    @Inject lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject lateinit var serviceScope: CoroutineScope

    @Inject lateinit var dspSettings: AudioDspSettings

    @Inject lateinit var replayGainState: ReplayGainState

    @Inject lateinit var spectrumFrames: SpectrumFrames

    @Inject lateinit var outputModeSettings: OutputModeSettings

    @Inject lateinit var dspMeter: DspMeter

    @Inject lateinit var sinkProbe: AudioSinkProbe

    @Inject lateinit var replayGain: ReplayGainController

    @Inject lateinit var listeningTimer: ListeningTimer

    @Inject lateinit var telemetry: PlaybackTelemetry

    @Inject lateinit var sessionCommands: SessionCommandCoordinator

    @Inject lateinit var playbackVolume: PlaybackVolume

    @Inject lateinit var audioFocus: AudioFocusController

    @Inject lateinit var audioOutput: AudioOutputController

    @Inject lateinit var outputMode: OutputModeController

    @Inject lateinit var signalPath: SignalPathMonitor

    @Inject lateinit var settingsBinder: PlaybackSettingsBinder

    @Inject lateinit var silenceTrimmer: SilenceTrimmer

    @Inject lateinit var queueContinuation: QueueContinuation

    @Inject lateinit var queueSourceFeeder: QueueSourceFeeder

    @Inject lateinit var errorRecovery: PlaybackErrorRecovery

    @Inject lateinit var nowPlaying: NowPlayingPublisher

    @Inject lateinit var nowPlayingFavorite: NowPlayingFavorite

    @Inject lateinit var motionGestures: MotionGestureController

    @Inject lateinit var playbackModes: PlaybackModePersistence

    @Inject lateinit var queuePersistence: QueuePersistence

    @Inject lateinit var playerReactions: PlayerReactionRecorder

    @Inject lateinit var volumeGestures: VolumeGestureController

    @Inject lateinit var castNetworkLock: CastNetworkLock

    @Inject lateinit var replacedFileReload: ReplacedFileReload

    @Inject lateinit var deletedTracksRemoval: DeletedTracksRemoval

    @Inject lateinit var queueUndo: QueueUndo

    @Inject lateinit var lyricsPrefetcher: LyricsPrefetcher

    @Inject lateinit var bufferingStallWatch: BufferingStallWatch

    @Inject lateinit var externalEqualizer: ExternalEqualizerSession

    @Inject lateinit var trackParameters: TrackPlaybackParameters

    @Inject lateinit var abLoop: AbLoopEnforcer

    @Inject lateinit var inputEvents: InputEventLog

    @Inject lateinit var clock: WallClock

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var notificationProvider: KitsuNotificationProvider? = null
    private var components: List<PlaybackComponent> = emptyList()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()

        // Media3 only reports the refusal and lets the player run on. Unprotected playback is frozen
        // with the process as soon as the screen goes off, so it is stopped here, where it is visible.
        setListener(
            object : Listener {
                override fun onForegroundServiceStartNotAllowedException() {
                    val cause = inputEvents.lastCause()?.let {
                        val secondsAgo = (clock.nowMs() - it.atMs) / MS_PER_SECOND
                        "; last input $secondsAgo s earlier: ${it.source} ${it.name} ${it.detail}"
                    }.orEmpty()
                    KitsuLog.w(
                        TAG,
                        "The system refused to start the playback service from the background$cause".trimEnd(),
                        category = ErrorCategory.PLAYBACK,
                    )
                    if (::sessionPlayer.isInitialized) sessionPlayer.pause()
                }
            },
        )

        exoPlayer = buildExoPlayer()
        endlessPlayer = EndlessShufflePlayer(exoPlayer)
        sessionPlayer = castCoordinator.wrap(endlessPlayer)

        val session = MediaLibrarySession.Builder(this, sessionPlayer, libraryCallback)
            .setSessionActivity(sessionActivityIntent())
            .setId(Constants.MEDIA_SESSION_TAG)
            .build()
        mediaLibrarySession = session

        setUpNotifications()

        // Order matters: the timer closes a listen before telemetry and the publisher read it, and telemetry
        // records history while the player still reports STATE_ENDED, which the continuation's reshuffle clears.
        components = listOf(
            listeningTimer,
            telemetry,
            sessionCommands,
            playbackVolume,
            audioFocus,
            audioOutput,
            outputMode,
            signalPath,
            settingsBinder,
            replayGain,
            silenceTrimmer,
            queueContinuation,
            queueSourceFeeder,
            errorRecovery,
            nowPlaying,
            motionGestures,
            playbackModes,
            queuePersistence,
            queueUndo,
            playerReactions,
            volumeGestures,
            castNetworkLock,
            replacedFileReload,
            deletedTracksRemoval,
            lyricsPrefetcher,
            bufferingStallWatch,
            externalEqualizer,
            trackParameters,
            abLoop,
        )
        val host = PlaybackHost(exoPlayer, endlessPlayer, sessionPlayer, session)
        components.forEach { it.attach(host) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaLibrarySession

    /**
     * Media3 lets the service leave the foreground ten minutes into a pause, and a resume after a
     * longer call would then come from the background, where Android 12+ refuses it.
     */
    override fun onUpdateNotificationAsync(
        session: MediaSession,
        startInForegroundRequired: Boolean,
    ): ListenableFuture<Void?> =
        super.onUpdateNotificationAsync(session, startInForegroundRequired || audioFocus.resumesAfterInterruption)

    override fun onDestroy() {
        clearListener()
        components.asReversed().forEach { it.detach() }
        components = emptyList()

        notificationProvider?.release()
        notificationProvider = null

        // Release order per Media3: session first (it detaches from the player), then the player.
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        castCoordinator.release()
        if (::exoPlayer.isInitialized) {
            exoPlayer.release()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun sessionActivityIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun setUpNotifications() {
        getSystemService(NotificationManager::class.java)
            .deleteNotificationChannel(Constants.NOTIFICATION_CHANNEL_ID)

        val provider = KitsuNotificationProvider(this, imageLoader, nowPlayingFavorite)
        notificationProvider = provider
        setMediaNotificationProvider(provider)

        // Media3 keeps the notification alive for an idle player by default, so the stop button
        // would clear playback and leave its own notification standing.
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)

        serviceScope.launch {
            userPreferencesRepository.notificationPreferences.collect { provider.updatePreferences(it) }
        }
        serviceScope.launch {
            audioFocus.pausedByFocusLoss.drop(1).collect { triggerNotificationUpdate() }
        }
    }

    private fun buildExoPlayer(): ExoPlayer = ExoPlayer.Builder(this)
        // The parametric equalizer, the mono downmix and the balance live in the sink's processor
        // chain; the platform effects the graphic equalizer uses attach to the audio session.
        .setRenderersFactory(
            KitsuRenderersFactory(
                this,
                dspSettings,
                replayGainState,
                spectrumFrames,
                outputModeSettings,
                dspMeter,
                sinkProbe,
            ),
        )
        .setLoadControl(kitsuLoadControl())
        // Skip-silence moves a track's end while it plays, which only a clipping source accepts.
        .setMediaSourceFactory(TrimmableMediaSourceFactory(this))
        // handleAudioFocus = false: AudioFocusController applies the per-interruption preferences.
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            false,
        )
        // WAKE_MODE_NETWORK holds the CPU and a WifiLock, so streams do not stall in Doze with the screen off.
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()

    private companion object {
        const val TAG = "KitsuMediaService"
        const val MS_PER_SECOND = 1000
    }
}

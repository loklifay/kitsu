package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.ErrorCategory.PLAYBACK
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Holds audio focus for the local player and applies the per-interruption preferences. ExoPlayer's
 * own focus handling is off (`handleAudioFocus = false`) so a call and a notification can be told apart.
 */
@UnstableApi
@ServiceScoped
class AudioFocusController @Inject constructor(
    private val service: Service,
    private val castCoordinator: CastCoordinator,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val volume: PlaybackVolume,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var exoPlayer: ExoPlayer? = null
    private var behaviorPrefs = BehaviorPreferences()

    private var focusRequest: AudioFocusRequest? = null

    // False during a transient loss too: a play request then has to ask the system again, which
    // refuses it for as long as a phone call holds the focus.
    private var hasFocus = false

    // Set only for a pause caused by focus loss, so a user pause is not resumed and the request is kept.
    private val _pausedByFocusLoss = MutableStateFlow(false)
    val pausedByFocusLoss: StateFlow<Boolean> = _pausedByFocusLoss.asStateFlow()

    /**
     * Whether playback is going to resume by itself once the interruption ends. The resume arrives
     * from the background, where Android 12+ refuses a service that already left the foreground.
     */
    val resumesAfterInterruption: Boolean
        get() = _pausedByFocusLoss.value && behaviorPrefs.resumeAfterInterruption

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch { onFocusChanged(focusChange) }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Nothing plays locally while casting, and failing to get focus must not pause the Cast device.
            if (castCoordinator.isCasting) return
            if (playWhenReady) {
                if (requestFocus()) {
                    _pausedByFocusLoss.value = false
                } else {
                    // Surfaces the refusal; a silent one leaves a frozen mini player.
                    KitsuLog.w(TAG, "The system refused audio focus, so playback stays paused", category = PLAYBACK)
                    exoPlayer?.pause()
                }
            } else if (!_pausedByFocusLoss.value) {
                abandonFocus()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // A stopped player is the user's decision; the end of the call must not undo it.
            if (playbackState != Player.STATE_IDLE || exoPlayer?.playWhenReady != false) return
            _pausedByFocusLoss.value = false
            abandonFocus()
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        exoPlayer = host.exoPlayer
        host.sessionPlayer.addListener(playerListener)

        scope.launch {
            userPreferencesRepository.behaviorPreferences.collect { behaviorPrefs = it }
        }
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
        _pausedByFocusLoss.value = false
        abandonFocus()
        focusRequest = null
        exoPlayer = null
    }

    private fun onFocusChanged(focusChange: Int) {
        val player = exoPlayer ?: return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                volume.duck(false)
                if (!_pausedByFocusLoss.value) return
                _pausedByFocusLoss.value = false
                if (behaviorPrefs.resumeAfterInterruption) player.play() else abandonFocus()
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                // Permanent loss (another player took over): stop and let go of the focus.
                hasFocus = false
                _pausedByFocusLoss.value = false
                volume.duck(false)
                player.pause()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                hasFocus = false
                interruptionFor(focusChange, behaviorPrefs)?.let { applyInterruption(player, it) }
            }
        }
    }

    private fun applyInterruption(player: ExoPlayer, action: String) {
        when (action) {
            // playWhenReady, not isPlaying: a call during buffering must not be followed by playback under it.
            INTERRUPTION_PAUSE -> if (player.playWhenReady) {
                _pausedByFocusLoss.value = true
                player.pause()
            }

            INTERRUPTION_DUCK -> volume.duck(true)
            // "nothing": keep playing
        }
    }

    /**
     * Takes audio focus when the player is about to play, not at service start, so an idle service
     * does not silence other apps.
     */
    private fun requestFocus(): Boolean {
        if (hasFocus) return true
        val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            // Keep CAN_DUCK as CAN_DUCK so calls and notifications stay distinguishable.
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }

        hasFocus = audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        // Granted outright, the focus is ours whole: nothing is ducking us any more.
        if (hasFocus) volume.duck(false)
        return hasFocus
    }

    /**
     * A duck lasts only while the focus is held: once it is abandoned, no GAIN will come to lift it.
     */
    private fun abandonFocus() {
        volume.duck(false)
        val request = focusRequest ?: return
        val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.abandonAudioFocusRequest(request)
        hasFocus = false
    }

    internal companion object {
        private const val TAG = "AudioFocusController"
        private const val INTERRUPTION_PAUSE = "pause"
        private const val INTERRUPTION_DUCK = "duck"

        /**
         * A phone call takes exclusive transient focus, a duckable notification arrives as `CAN_DUCK`.
         * The default "duck notifications" setting must not apply to a call.
         */
        fun interruptionFor(focusChange: Int, prefs: BehaviorPreferences): String? = when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> prefs.onPhoneCall
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> prefs.onNotification
            else -> null
        }
    }
}

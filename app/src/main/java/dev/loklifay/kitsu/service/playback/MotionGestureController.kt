package dev.loklifay.kitsu.service.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.service.FlipDetectorService
import dev.loklifay.kitsu.domain.service.ShakeDetectorService
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Shake and flip gestures. The detectors are reference-counted singletons shared with the sleep timer, so each
 * `startListening` needs one `stopListening` ([shakeListening], [flipListening]). The flip sensor stays on
 * while the gesture has an action: registered only on play, a phone already face down would read as a flip.
 */
@UnstableApi
@ServiceScoped
class MotionGestureController @Inject constructor(
    private val shakeDetectorService: ShakeDetectorService,
    private val flipDetectorService: FlipDetectorService,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val sessionCommands: SessionCommandCoordinator,
    private val inputEvents: InputEventLog,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var player: Player? = null
    private var behaviorPrefs = BehaviorPreferences()

    private var shakeListening = false
    private var flipListening = false

    /** Only a pause the flip made is undone by turning the phone back over. */
    private var pausedByFlip = false

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) pausedByFlip = false
            syncShakeListening()
        }
    }

    override fun attach(host: PlaybackHost) {
        player = host.sessionPlayer
        host.sessionPlayer.addListener(playerListener)

        scope.launch {
            userPreferencesRepository.behaviorPreferences.collect { prefs ->
                behaviorPrefs = prefs
                syncShakeListening()
                val flipWanted = prefs.flipAction != GestureAction.NONE
                if (flipWanted != flipListening) {
                    if (flipWanted) flipDetectorService.startListening() else flipDetectorService.stopListening()
                    flipListening = flipWanted
                }
            }
        }

        scope.launch {
            shakeDetectorService.shakeEvents.collect {
                val player = player ?: return@collect
                if (!player.isPlaying) return@collect
                inputEvents.record(InputSource.SENSOR, "SHAKE", behaviorPrefs.shakeAction.name)
                sessionCommands.perform(behaviorPrefs.shakeAction)
            }
        }

        scope.launch {
            flipDetectorService.flipEvents.collect { isFaceDown -> onFlip(isFaceDown) }
        }
    }

    override fun detach() {
        player?.removeListener(playerListener)
        if (shakeListening) {
            shakeDetectorService.stopListening()
            shakeListening = false
        }
        if (flipListening) {
            flipDetectorService.stopListening()
            flipListening = false
        }
        pausedByFlip = false
        player = null
    }

    private fun onFlip(isFaceDown: Boolean) {
        val player = player ?: return
        if (behaviorPrefs.flipAction != GestureAction.NONE) {
            val name = if (isFaceDown) "FACE_DOWN" else "FACE_UP"
            inputEvents.record(InputSource.SENSOR, name, behaviorPrefs.flipAction.name)
        }
        when (behaviorPrefs.flipAction) {
            GestureAction.NONE -> Unit

            GestureAction.PAUSE -> if (isFaceDown && player.playWhenReady) {
                player.pause()
                pausedByFlip = true
            } else if (!isFaceDown && pausedByFlip) {
                pausedByFlip = false
                player.play()
            }

            else -> if (isFaceDown && player.isPlaying) sessionCommands.perform(behaviorPrefs.flipAction)
        }
    }

    /** A shake acts only on what is playing, so the accelerometer is not held through a pause. */
    private fun syncShakeListening() {
        val wanted = behaviorPrefs.shakeAction != GestureAction.NONE && player?.playWhenReady == true
        if (wanted == shakeListening) return
        if (wanted) shakeDetectorService.startListening() else shakeDetectorService.stopListening()
        shakeListening = wanted
    }
}

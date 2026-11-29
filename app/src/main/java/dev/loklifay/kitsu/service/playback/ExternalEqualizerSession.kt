package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Hands the audio session to an external equalizer through the `OPEN`/`CLOSE_AUDIO_EFFECT_CONTROL_SESSION`
 * broadcasts, with own effects off. Android 8 limits implicit broadcasts, so receivers are addressed by package.
 */
@UnstableApi
@ServiceScoped
class ExternalEqualizerSession @Inject constructor(
    private val service: Service,
    private val audioEffectsService: AudioEffectsService,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val outputPolicy: ActiveOutputPolicy,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var player: ExoPlayer? = null
    private var settingsJob: Job? = null
    private var enabled = false

    /** The session an equalizer was told about, so exactly that one is closed again. */
    private var openSession = C.AUDIO_SESSION_ID_UNSET

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) = sync()
    }

    override fun attach(host: PlaybackHost) {
        player = host.exoPlayer
        host.exoPlayer.addListener(listener)
        settingsJob = scope.launch {
            combine(
                userPreferencesRepository.playbackPreferences.map { it.externalEqualizer },
                outputPolicy.policy.map { it.mode.processes },
            ) { wanted, processes -> wanted && processes }
                .distinctUntilChanged()
                .collect {
                    enabled = it
                    audioEffectsService.setExternalControl(it)
                    sync()
                }
        }
    }

    override fun detach() {
        settingsJob?.cancel()
        player?.removeListener(listener)
        player = null
        close()
    }

    private fun sync() {
        val session = player?.audioSessionId?.takeIf { enabled } ?: C.AUDIO_SESSION_ID_UNSET
        if (session == openSession) return
        close()
        if (session == C.AUDIO_SESSION_ID_UNSET) return
        send(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, session)
        openSession = session
    }

    private fun close() {
        if (openSession == C.AUDIO_SESSION_ID_UNSET) return
        send(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, openSession)
        openSession = C.AUDIO_SESSION_ID_UNSET
    }

    private fun send(action: String, session: Int) {
        val intent = Intent(action)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, service.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        service.sendBroadcast(intent)
        service.packageManager.queryBroadcastReceivers(intent, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .forEach { packageName -> service.sendBroadcast(Intent(intent).setPackage(packageName)) }
    }
}

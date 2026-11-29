package dev.loklifay.kitsu.service.playback

import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.OutputModeSettings
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Puts the active output's mode into effect on the running player: the sinks follow [OutputModeSettings]
 * at their next buffer, and offload is a track-selection preference that Media3 re-evaluates by itself.
 */
@UnstableApi
@ServiceScoped
class OutputModeController @Inject constructor(
    private val policy: ActiveOutputPolicy,
    private val settings: OutputModeSettings,
    private val audioEffectsService: AudioEffectsService,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var job: Job? = null

    override fun attach(host: PlaybackHost) {
        job = scope.launch {
            policy.policy.map { it.mode }.distinctUntilChanged().collect { apply(host.exoPlayer, it) }
        }
    }

    override fun detach() {
        job?.cancel()
        job = null
    }

    private fun apply(player: ExoPlayer, mode: OutputMode) {
        settings.mode = mode
        audioEffectsService.setProcessingAllowed(mode.processes)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(offloadPreferences(mode))
            .build()
    }

    internal companion object {
        /** Gapless is required: a device that cannot offload gaplessly plays the ordinary way. */
        fun offloadPreferences(mode: OutputMode): AudioOffloadPreferences = if (mode == OutputMode.BATTERY) {
            AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                .setIsGaplessSupportRequired(true)
                .build()
        } else {
            AudioOffloadPreferences.DEFAULT
        }
    }
}

package dev.loklifay.kitsu.service.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioDspSettings
import dev.loklifay.kitsu.domain.service.EnergySavingManager
import dev.loklifay.kitsu.domain.service.SleepTimerService
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the player and the effects chain in step with the playback settings, with the active output
 * overriding crossfade and the processing outputs.
 */
@UnstableApi
@ServiceScoped
class PlaybackSettingsBinder @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val crossfadeService: CrossfadeService,
    private val energySavingManager: EnergySavingManager,
    private val outputPolicy: ActiveOutputPolicy,
    private val dspSettings: AudioDspSettings,
    private val sleepTimer: SleepTimerService,
    private val abLoop: AbLoop,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    override fun attach(host: PlaybackHost) {
        scope.launch {
            userPreferencesRepository.playbackPreferences.collect { prefs ->
                host.endlessPlayer.endlessEnabled = prefs.shuffleEndless
                host.endlessPlayer.seekBackIncrementMs = prefs.rewindInterval * MILLIS_PER_SECOND
                host.endlessPlayer.seekForwardIncrementMs = prefs.forwardInterval * MILLIS_PER_SECOND
                host.exoPlayer.pauseAtEndOfMediaItems = prefs.pauseAfterEachTrack
            }
        }

        scope.launch {
            combine(
                userPreferencesRepository.playbackPreferences.map { it.processingOutput },
                outputPolicy.policy,
            ) { setting, policy -> policy.processingOutput(setting) }
                .distinctUntilChanged()
                .collect { dspSettings.output = it }
        }

        scope.launch {
            combine(
                userPreferencesRepository.playbackPreferences,
                combine(outputPolicy.policy, sleepTimer.state, abLoop.state) { policy, timer, loop ->
                    // No next track follows a timer's last track or an active loop.
                    policy.crossfades && !timer.endsWithTrack && !loop.isActive
                }.distinctUntilChanged(),
                CrossfadeSettings::of,
            ).distinctUntilChanged().collect { crossfadeService.configure(it, host.exoPlayer) }
        }

        scope.launch {
            energySavingManager.effectivePerformancePreferences.collect { effectivePrefs ->
                applyPreload(host.exoPlayer, effectivePrefs.preloadTracks)
            }
        }
    }

    override fun detach() {
        crossfadeService.release()
    }

    /** How many upcoming tracks ExoPlayer prepares: 0 leaves the default, 1–3 scale the window. */
    private fun applyPreload(exoPlayer: ExoPlayer, preloadTracks: Int) {
        exoPlayer.preloadConfiguration = if (preloadTracks > 0) {
            ExoPlayer.PreloadConfiguration(preloadTracks.coerceIn(1, MAX_PRELOAD_TRACKS) * PRELOAD_WINDOW_US)
        } else {
            ExoPlayer.PreloadConfiguration.DEFAULT
        }
    }

    internal companion object {
        /** Preload window per upcoming track: the setting is 1..3 tracks × 10 s. */
        private const val MAX_PRELOAD_TRACKS = 3
        private const val PRELOAD_WINDOW_US = 10_000_000L

        private const val MILLIS_PER_SECOND = 1000L
    }
}

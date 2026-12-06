package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * What the playing output asks of playback: its active profile, or the settings' output mode without one.
 * Shared by the sinks, the crossfade and ReplayGain.
 */
@Singleton
class ActiveOutputPolicy @Inject constructor(
    audioEffectsService: AudioEffectsService,
    userPreferencesRepository: UserPreferencesRepository,
    @ApplicationScope scope: CoroutineScope,
) {
    val policy: StateFlow<OutputPolicy> = combine(
        audioEffectsService.activeOutput,
        userPreferencesRepository.playbackPreferences.map { it.outputMode }.distinctUntilChanged(),
    ) { active, mode -> outputPolicyOf(active.profile, mode) }.stateIn(scope, SharingStarted.Eagerly, OutputPolicy())
}

/** A profile that is switched off asks for nothing, like its effects. */
fun outputPolicyOf(profile: DeviceProfileEntity?, defaultMode: OutputMode): OutputPolicy {
    if (profile == null || !profile.isActive) return OutputPolicy(mode = defaultMode)
    return OutputPolicy(
        mode = OutputMode.fromKey(profile.outputMode),
        replayGainMode = OutputPolicy.replayGainOverride(profile.replayGainMode),
        allowsCrossfade = profile.allowsCrossfade,
        processingOutput = OutputPolicy.processingOutputOverride(profile.processingOutput),
    )
}

/**
 * The output mode every audio sink follows. Read on the audio threads; written only by
 * `OutputModeController`, which also rebuilds the player's codec and sink.
 */
@Singleton
class OutputModeSettings @Inject constructor() {

    @Volatile
    var mode: OutputMode = OutputMode.PROCESSING
}

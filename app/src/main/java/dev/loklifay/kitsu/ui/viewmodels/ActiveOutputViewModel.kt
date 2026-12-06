package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.service.ActiveOutputPolicy
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The output that is playing and what it asks of playback. */
data class ActiveOutput(
    val policy: OutputPolicy = OutputPolicy(),
    val address: String = AudioEffectsService.SPEAKER_ADDRESS,
    val profile: DeviceProfileEntity? = null,
)

/** Why levelling on the playing output is not what the settings card shows. */
sealed interface ReplayGainNote {
    data class Override(val mode: ReplayGainMode) : ReplayGainNote
    data object Pure : ReplayGainNote
    data object Volume : ReplayGainNote
}

/** Null when the playing output levels exactly as [settings] say. */
fun ActiveOutput.replayGainNote(settings: ReplayGainSettings): ReplayGainNote? {
    val levels = policy.replayGain(settings).mode != ReplayGainMode.OFF
    val override = policy.replayGainMode?.takeIf { it != settings.mode }
    return when {
        policy.mode == OutputMode.PURE && levels -> ReplayGainNote.Pure
        policy.mode == OutputMode.BATTERY && levels -> ReplayGainNote.Volume
        override != null -> ReplayGainNote.Override(override)
        else -> null
    }
}

/** The processing output the playing output asks for instead of [setting]; null when it is the same or unused. */
fun ActiveOutput.processingOutputNote(setting: ProcessingOutput): ProcessingOutput? =
    policy.processingOutput?.takeIf { it != setting && policy.mode != OutputMode.PURE }

/** Why the playing output does not crossfade although the settings card says it does. */
enum class CrossfadeNote { BATTERY, OUTPUT_OFF }

/** Null when the settings do not crossfade either, or the playing output lets them. */
fun ActiveOutput.crossfadeNote(settingsCrossfade: Boolean): CrossfadeNote? = when {
    !settingsCrossfade || policy.crossfades -> null
    policy.mode == OutputMode.BATTERY -> CrossfadeNote.BATTERY
    else -> CrossfadeNote.OUTPUT_OFF
}

@HiltViewModel
class ActiveOutputViewModel @Inject constructor(
    outputPolicy: ActiveOutputPolicy,
    audioEffectsService: AudioEffectsService,
) : ViewModel() {

    val output: StateFlow<ActiveOutput> = combine(
        outputPolicy.policy,
        audioEffectsService.activeOutput,
    ) { policy, active ->
        ActiveOutput(policy, active.address, active.profile)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_MS), ActiveOutput())

    private companion object {
        const val SUBSCRIPTION_MS = 5_000L
    }
}

package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.domain.service.SleepTimerAction
import dev.loklifay.kitsu.domain.service.SleepTimerMode
import dev.loklifay.kitsu.domain.service.SleepTimerService
import dev.loklifay.kitsu.domain.service.SleepTimerState
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What a screen shows of a running timer without a clock of its own: it changes once a minute or a track. */
sealed interface TimerBadge {
    data class Minutes(val minutes: Int) : TimerBadge

    data class Tracks(val count: Int) : TimerBadge
}

/** Rounded up, so the last seconds read "1", not "0". */
fun timerBadgeOf(state: SleepTimerState): TimerBadge? = when {
    !state.isActive -> null
    state.mode == SleepTimerMode.AFTER_TRACKS -> TimerBadge.Tracks(state.tracksRemaining)
    else -> TimerBadge.Minutes(((state.remainingMs + MILLIS_PER_MINUTE - 1) / MILLIS_PER_MINUTE).toInt())
}

/** What the timer sheet was last started with; the next opening starts from it. */
data class SleepTimerSetup(
    val mode: String = SleepTimerSetupMode.TIME,
    val minutes: Int = DEFAULT_MINUTES,
    val tracks: Int = DEFAULT_TRACKS,
    /** 0 is a pause without fading. */
    val fadeSec: Int = 0,
)

object SleepTimerSetupMode {
    const val TIME = "time"
    const val TRACKS = "tracks"
    const val END_OF_TRACK = "end_of_track"
}

@HiltViewModel
class SleepTimerViewModel @Inject constructor(
    private val sleepTimerService: SleepTimerService,
    private val hapticService: HapticService,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    /** Changes every second while a countdown runs: collect it only in the timer sheet itself. */
    val timerState: StateFlow<SleepTimerState> = sleepTimerService.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SleepTimerState())

    /** Null while no timer runs; safe to collect at the root of a screen. */
    val badge: StateFlow<TimerBadge?> = sleepTimerService.state
        .map(::timerBadgeOf)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val lastSetup: StateFlow<SleepTimerSetup> = combine(
        preferences.preferenceFlow(PreferenceKeys.SLEEP_TIMER_MODE, SleepTimerSetupMode.TIME),
        preferences.preferenceFlow(PreferenceKeys.SLEEP_TIMER_MINUTES, DEFAULT_MINUTES),
        preferences.preferenceFlow(PreferenceKeys.SLEEP_TIMER_TRACKS, DEFAULT_TRACKS),
        preferences.preferenceFlow(PreferenceKeys.SLEEP_TIMER_FADE_SEC, 0),
    ) { mode, minutes, tracks, fadeSec -> SleepTimerSetup(mode, minutes, tracks, fadeSec) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SleepTimerSetup())

    fun start(setup: SleepTimerSetup) {
        val action = if (setup.fadeSec > 0) SleepTimerAction.FADE_OUT_PAUSE else SleepTimerAction.PAUSE
        when (setup.mode) {
            SleepTimerSetupMode.TRACKS -> sleepTimerService.startAfterTracks(setup.tracks, action, setup.fadeSec)
            SleepTimerSetupMode.END_OF_TRACK -> sleepTimerService.startEndOfTrack(action, setup.fadeSec)
            else -> sleepTimerService.startTimer(setup.minutes, action, setup.fadeSec)
        }
        viewModelScope.launch {
            preferences.updatePreference(PreferenceKeys.SLEEP_TIMER_MODE, setup.mode)
            preferences.updatePreference(PreferenceKeys.SLEEP_TIMER_MINUTES, setup.minutes)
            preferences.updatePreference(PreferenceKeys.SLEEP_TIMER_TRACKS, setup.tracks)
            preferences.updatePreference(PreferenceKeys.SLEEP_TIMER_FADE_SEC, setup.fadeSec)
        }
    }

    fun extend(minutes: Int = DEFAULT_EXTEND_MINUTES) {
        sleepTimerService.extend(minutes)
    }

    fun extendByTracks(tracks: Int = DEFAULT_EXTEND_TRACKS) {
        sleepTimerService.extendByTracks(tracks)
    }

    /** Wheel-picker detent tick; goes through [HapticService] so the haptics setting still applies. */
    fun tick() {
        hapticService.selection()
    }

    fun cancel() {
        sleepTimerService.cancel()
    }

    companion object {
        private const val DEFAULT_EXTEND_MINUTES = 5
        private const val DEFAULT_EXTEND_TRACKS = 1
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val DEFAULT_MINUTES = 30
private const val DEFAULT_TRACKS = 3

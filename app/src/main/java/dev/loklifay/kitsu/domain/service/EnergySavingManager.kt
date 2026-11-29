package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Whether energy saving is on (always, or below the threshold in "auto") and what it changes. */
@Singleton
class EnergySavingManager @Inject constructor(
    private val batteryService: BatteryService,
    private val preferencesRepository: UserPreferencesRepository,
) {
    /**
     * The battery is observed only in the "auto" mode; the service collects this throughout playback.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val isEnergySavingActive: Flow<Boolean> = preferencesRepository.performancePreferences
        .map { it.energySavingMode to it.energySavingThreshold }
        .distinctUntilChanged()
        .flatMapLatest { (mode, threshold) ->
            when (mode) {
                "always" -> flowOf(true)
                "auto" -> batteryService.observeBattery().map { !it.isCharging && it.level <= threshold }
                else -> flowOf(false)
            }
        }
        .distinctUntilChanged()

    val effectivePerformancePreferences: Flow<EffectivePerformanceState> = combine(
        preferencesRepository.performancePreferences,
        isEnergySavingActive,
    ) { prefs, energySaving ->
        if (energySaving) {
            EffectivePerformanceState(
                coverCacheMode = "ram",
                preloadTracks = 0,
                blurQuality = "low",
                isEnergySaving = true,
            )
        } else {
            EffectivePerformanceState(
                coverCacheMode = prefs.coverCacheMode,
                preloadTracks = prefs.preloadTracks,
                blurQuality = prefs.blurQuality,
                isEnergySaving = false,
            )
        }
    }.distinctUntilChanged()
}

data class EffectivePerformanceState(
    val coverCacheMode: String = "disk",
    val preloadTracks: Int = 1,
    val blurQuality: String = "medium",
    val isEnergySaving: Boolean = false,
)

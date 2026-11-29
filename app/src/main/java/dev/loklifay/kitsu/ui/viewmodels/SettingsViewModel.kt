package dev.loklifay.kitsu.ui.viewmodels

import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.AccessibilityPreferences
import dev.loklifay.kitsu.data.datastore.AdvancedPreferences
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.HomePreferences
import dev.loklifay.kitsu.data.datastore.LanguagePreferences
import dev.loklifay.kitsu.data.datastore.NotificationPreferences
import dev.loklifay.kitsu.data.datastore.PerformancePreferences
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.PlaylistPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.PrivacyPreferences
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.EffectivePerformanceState
import dev.loklifay.kitsu.domain.service.EnergySavingManager
import dev.loklifay.kitsu.domain.service.HapticService
import dev.loklifay.kitsu.ui.theme.AccentColor
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Preferences only; anything acting on the library or stored data lives in a narrower ViewModel beside it. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val energySavingManager: EnergySavingManager,
    private val hapticService: HapticService,
) : ViewModel() {

    val themePreferences: StateFlow<ThemePreferences> =
        preferencesRepository.themePreferences.asState(ThemePreferences())

    val appearancePreferences: StateFlow<AppearancePreferences> =
        preferencesRepository.appearancePreferences.asState(AppearancePreferences())

    val playbackPreferences: StateFlow<PlaybackPreferences> =
        preferencesRepository.playbackPreferences.asState(PlaybackPreferences())

    val scannerPreferences: StateFlow<ScannerPreferences> =
        preferencesRepository.scannerPreferences.asState(ScannerPreferences())

    val bluetoothPreferences: StateFlow<BluetoothPreferences> =
        preferencesRepository.bluetoothPreferences.asState(BluetoothPreferences())

    val notificationPreferences: StateFlow<NotificationPreferences> =
        preferencesRepository.notificationPreferences.asState(NotificationPreferences())

    val privacyPreferences: StateFlow<PrivacyPreferences> =
        preferencesRepository.privacyPreferences.asState(PrivacyPreferences())

    val behaviorPreferences: StateFlow<BehaviorPreferences> =
        preferencesRepository.behaviorPreferences.asState(BehaviorPreferences())

    val performancePreferences: StateFlow<PerformancePreferences> =
        preferencesRepository.performancePreferences.asState(PerformancePreferences())

    val accessibilityPreferences: StateFlow<AccessibilityPreferences> =
        preferencesRepository.accessibilityPreferences.asState(AccessibilityPreferences())

    val playlistPreferences: StateFlow<PlaylistPreferences> =
        preferencesRepository.playlistPreferences.asState(PlaylistPreferences())

    val homePreferences: StateFlow<HomePreferences> =
        preferencesRepository.homePreferences.asState(HomePreferences())

    val advancedPreferences: StateFlow<AdvancedPreferences> =
        preferencesRepository.advancedPreferences.asState(AdvancedPreferences())

    val languagePreferences: StateFlow<LanguagePreferences> =
        preferencesRepository.languagePreferences.asState(LanguagePreferences())

    /** Effective performance state: user prefs adjusted by energy saving. */
    val effectivePerformance: StateFlow<EffectivePerformanceState> =
        energySavingManager.effectivePerformancePreferences.asState(EffectivePerformanceState())

    fun <T> updatePreference(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(key, value)
        }
    }

    fun setAccent(color: AccentColor) = updatePreference(PreferenceKeys.ACCENT_COLOR, color.key)

    fun setCustomAccent(hue: Int, contrast: Int) {
        updatePreference(PreferenceKeys.CUSTOM_ACCENT_HUE, hue)
        updatePreference(PreferenceKeys.CUSTOM_ACCENT_CONTRAST, contrast)
    }

    /** One key on its own, for state a screen remembers for itself. */
    fun <T> preference(key: Preferences.Key<T>, defaultValue: T): Flow<T> =
        preferencesRepository.preferenceFlow(key, defaultValue)

    suspend fun readLastUsedScreen(): String =
        preferencesRepository.readPreference(PreferenceKeys.LAST_USED_SCREEN, "home")

    /** What is stored, for decisions the collected state's first-frame defaults would break. */
    suspend fun storedBehaviorPreferences(): BehaviorPreferences = preferencesRepository.behaviorPreferences.first()

    suspend fun storedAppearancePreferences(): AppearancePreferences =
        preferencesRepository.appearancePreferences.first()

    /** Wheel-picker detent tick; goes through [HapticService] so the haptics setting still applies. */
    fun tick() {
        hapticService.selection()
    }

    private fun <T> Flow<T>.asState(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), initial)

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5000L
    }
}

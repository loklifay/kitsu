package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.StringRes
import dev.loklifay.kitsu.R

enum class SettingsTarget(@param:StringRes val titleRes: Int) {
    APPEARANCE(R.string.settings_appearance),
    PLAYBACK(R.string.settings_playback),
    LIBRARY(R.string.settings_library),
    BLUETOOTH(R.string.settings_bluetooth),
    NOTIFICATIONS(R.string.settings_notifications),
    INTEGRATIONS(R.string.settings_integrations),
    PERFORMANCE(R.string.settings_performance),
    PRIVACY(R.string.settings_privacy),
    ACCESSIBILITY(R.string.settings_accessibility),
    BEHAVIOR(R.string.settings_behavior),
    ADVANCED(R.string.settings_advanced),
    ABOUT(R.string.settings_about),
}

/**
 * One searchable setting. [titleRes] is also the anchor the target screen scrolls to, so it must be rendered there.
 * [parentRes] is the setting it is drawn under; the hit falls back to it while that one hides this.
 */
data class SettingEntry(
    @param:StringRes val titleRes: Int,
    val aliases: String,
    val target: SettingsTarget,
    @param:StringRes val parentRes: Int? = null,
)

/**
 * Declares a screen's searchable settings as `titleRes to aliases`, and in [under] those drawn under another one.
 * Each screen builds its list beside its tiles, so the index cannot drift from what is shown.
 */
fun settingsIndex(
    target: SettingsTarget,
    vararg entries: Pair<Int, String>,
    under: Map<Int, Int> = emptyMap(),
): List<SettingEntry> = entries.map { (titleRes, aliases) -> SettingEntry(titleRes, aliases, target, under[titleRes]) }

/**
 * Every setting reachable from the settings search. An object of its own: a file-class aggregate would be read
 * half-built when a screen composes before this list, as a restored back stack does.
 */
object SettingsSearchIndex {
    val entries: List<SettingEntry> =
        APPEARANCE_SETTINGS +
            PLAYBACK_SETTINGS +
            LIBRARY_SETTINGS +
            BLUETOOTH_SETTINGS +
            NOTIFICATION_SETTINGS +
            INTEGRATION_SETTINGS +
            PERFORMANCE_SETTINGS +
            PRIVACY_SETTINGS +
            ACCESSIBILITY_SETTINGS +
            BEHAVIOR_SETTINGS +
            ADVANCED_SETTINGS +
            ABOUT_SETTINGS
}

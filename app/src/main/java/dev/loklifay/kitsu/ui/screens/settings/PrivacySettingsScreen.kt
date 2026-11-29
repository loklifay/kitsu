package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel

val PRIVACY_SETTINGS = settingsIndex(
    SettingsTarget.PRIVACY,
    R.string.privacy_private_mode to "private mode incognito",
    R.string.privacy_save_history to "save history",
    R.string.privacy_save_stats to "save statistics stats play count",
    R.string.privacy_screenshot to "secure mode screenshot flag recording",
    R.string.privacy_recent_apps to "hide recent apps",
    R.string.privacy_auto_clear to "auto clear history keep week month",
)

/** [onNavigateToPrivacyPolicy] is null where the policy screen is not reachable; the link row is left out. */
@Composable
fun PrivacySettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateToPrivacyPolicy: (() -> Unit)? = null,
) {
    val privacy by viewModel.privacyPreferences.collectAsStateWithLifecycle()

    SettingsScaffold(
        title = stringResource(R.string.settings_privacy),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.PRIVACY,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.privacy_mode)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.privacy_private_mode),
                    icon = lucide(Lucide.drawable.lucide_ic_eye_off),
                    subtitle = stringResource(
                        if (privacy.privateMode) R.string.privacy_private_desc else R.string.privacy_private_desc_off,
                    ),
                    checked = privacy.privateMode,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.PRIVATE_MODE, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.privacy_data)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.privacy_save_history),
                    subtitle = stringResource(
                        if (privacy.saveHistory) {
                            R.string.privacy_save_history_desc
                        } else {
                            R.string.privacy_save_history_desc_off
                        },
                    ),
                    icon = lucide(Lucide.drawable.lucide_ic_history),
                    checked = privacy.saveHistory,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SAVE_HISTORY, it)
                    },
                    enabled = !privacy.privateMode,
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.privacy_save_stats),
                    icon = lucide(Lucide.drawable.lucide_ic_chart_line),
                    subtitle = stringResource(
                        if (privacy.saveStatistics) {
                            R.string.privacy_save_stats_desc
                        } else {
                            R.string.privacy_save_stats_desc_off
                        },
                    ),
                    checked = privacy.saveStatistics,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SAVE_STATISTICS, it)
                    },
                    enabled = !privacy.privateMode,
                )

                // Stays live in private mode: the listens stored before it still age out.
                SegmentedSettingsTile(
                    title = stringResource(R.string.privacy_auto_clear),
                    icon = lucide(Lucide.drawable.lucide_ic_calendar_clock),
                    subtitle = stringResource(
                        if (privacy.autoClearHistory == AUTO_CLEAR_NEVER) {
                            R.string.privacy_auto_clear_desc_never
                        } else {
                            R.string.privacy_auto_clear_desc
                        },
                    ),
                    selectedKey = privacy.autoClearHistory,
                    options = listOf(
                        AUTO_CLEAR_NEVER to stringResource(R.string.privacy_never),
                        "weekly" to stringResource(R.string.privacy_weekly),
                        "monthly" to stringResource(R.string.privacy_monthly),
                    ),
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.AUTO_CLEAR_HISTORY, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.privacy_security)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.privacy_screenshot),
                    icon = lucide(Lucide.drawable.lucide_ic_camera_off),
                    subtitle = stringResource(
                        if (privacy.secureMode) {
                            R.string.privacy_screenshot_desc
                        } else {
                            R.string.privacy_screenshot_desc_off
                        },
                    ),
                    checked = privacy.secureMode,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SECURE_MODE, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.privacy_recent_apps),
                    icon = lucide(Lucide.drawable.lucide_ic_gallery_vertical_end),
                    subtitle = stringResource(
                        if (privacy.hideFromRecents) {
                            R.string.privacy_recent_apps_desc
                        } else {
                            R.string.privacy_recent_apps_desc_off
                        },
                    ),
                    checked = privacy.hideFromRecents,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.HIDE_FROM_RECENTS, it)
                    },
                )

                if (onNavigateToPrivacyPolicy != null) {
                    SettingsTile(
                        title = stringResource(R.string.about_privacy_policy),
                        subtitle = stringResource(R.string.privacy_policy_link_desc),
                        icon = lucide(Lucide.drawable.lucide_ic_shield),
                        onClick = onNavigateToPrivacyPolicy,
                    )
                }
            }
        }
    }
}

private const val AUTO_CLEAR_NEVER = "never"

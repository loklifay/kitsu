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
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import kotlin.math.roundToInt

val ACCESSIBILITY_SETTINGS = settingsIndex(
    SettingsTarget.ACCESSIBILITY,
    R.string.a11y_large_controls to "large controls big buttons",
    R.string.a11y_high_contrast to "high contrast",
    R.string.a11y_text_size to "text size scale font",
    R.string.a11y_bold_text to "bold text font weight",
    R.string.a11y_reduce_motion to "reduce motion animation",
)

/** What the reduce-motion switch writes to the animations level, or null to leave it, so "minimal" survives. */
internal fun animationsLevelAfterReduceMotion(reduceMotion: Boolean, currentLevel: String): String? = when {
    reduceMotion -> ANIMATIONS_OFF
    currentLevel == ANIMATIONS_OFF -> ANIMATIONS_FULL
    else -> null
}

private const val ANIMATIONS_OFF = "off"
private const val ANIMATIONS_FULL = "full"

@Composable
fun AccessibilitySettingsScreen(onNavigateBack: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val accessibility by viewModel.accessibilityPreferences.collectAsStateWithLifecycle()
    val appearance by viewModel.appearancePreferences.collectAsStateWithLifecycle()

    SettingsScaffold(
        title = stringResource(R.string.settings_accessibility),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.ACCESSIBILITY,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.a11y_controls)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.a11y_large_controls),
                    icon = lucide(Lucide.drawable.lucide_ic_hand),
                    subtitle = stringResource(R.string.a11y_large_desc),
                    checked = accessibility.largeControls,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.LARGE_CONTROLS, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.a11y_high_contrast),
                    icon = lucide(Lucide.drawable.lucide_ic_contrast),
                    checked = accessibility.highContrast,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.HIGH_CONTRAST, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.a11y_text)) {
                SliderSettingsTile(
                    title = stringResource(R.string.a11y_text_size),
                    icon = lucide(Lucide.drawable.lucide_ic_a_large_small),
                    value = accessibility.textScale.toFloat(),
                    onValueChange = {
                        viewModel.updatePreference(PreferenceKeys.TEXT_SCALE, it.roundToInt())
                    },
                    valueRange = 80f..150f,
                    steps = 6,
                    valueLabel = { "${it.roundToInt()}%" },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.a11y_bold_text),
                    icon = lucide(Lucide.drawable.lucide_ic_bold),
                    checked = accessibility.boldText,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.BOLD_TEXT, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.a11y_motion)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.a11y_reduce_motion),
                    icon = lucide(Lucide.drawable.lucide_ic_wind),
                    subtitle = if (accessibility.reduceMotion) {
                        stringResource(R.string.a11y_reduce_active)
                    } else {
                        stringResource(R.string.a11y_reduce_desc)
                    },
                    checked = accessibility.reduceMotion,
                    onCheckedChange = { reduce ->
                        viewModel.updatePreference(PreferenceKeys.REDUCE_MOTION, reduce)
                        animationsLevelAfterReduceMotion(reduce, appearance.animationsLevel)?.let { level ->
                            viewModel.updatePreference(PreferenceKeys.ANIMATIONS_LEVEL, level)
                        }
                    },
                )
            }
        }
    }
}

package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.domain.model.Gesture
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.model.KeepScreenOnCondition
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.getOrderedNavItems
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableChoicesTile
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.RulerSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SingleChoiceSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel

val BEHAVIOR_SETTINGS = settingsIndex(
    SettingsTarget.BEHAVIOR,
    R.string.behavior_start_screen to "startup screen home library player",
    R.string.behavior_autoplay to "auto play startup resume",
    R.string.behavior_on_call to "phone call pause duck",
    R.string.behavior_on_notification to "notification interrupt duck",
    R.string.behavior_haptic to "haptic feedback vibration",
    R.string.gesture_shake to "shake skip next gesture",
    R.string.gesture_flip to "flip face down pause gesture",
    R.string.gesture_swipe_left to "swipe left cover gesture next",
    R.string.gesture_swipe_right to "swipe right cover gesture previous",
    R.string.gesture_double_tap_left to "double tap left rewind gesture",
    R.string.gesture_double_tap_right to "double tap right forward gesture",
    R.string.behavior_start_delay to "startup delay auto play seconds",
    R.string.behavior_resume_after to "resume after interruption call notification",
    R.string.behavior_keep_screen_on to "keep screen on awake display player playing lyrics",
    R.string.behavior_pip to "picture in picture pip",
    R.string.behavior_toasts_shown to "toast messages popup confirmation undo info notice silence quiet",
    under = mapOf(R.string.behavior_start_delay to R.string.behavior_autoplay),
)

@Composable
fun BehaviorSettingsScreen(onNavigateBack: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val behavior by viewModel.behaviorPreferences.collectAsStateWithLifecycle()
    val appearance by viewModel.appearancePreferences.collectAsStateWithLifecycle()

    val tabs = getOrderedNavItems(appearance.navTabOrder)
    val startupOptions = tabs.map { it.id to stringResource(it.labelResId) } + listOf(
        STARTUP_PLAYER to stringResource(R.string.behavior_player),
        STARTUP_LAST_USED to stringResource(R.string.behavior_last_used),
    )
    val startupIcons = remember(tabs) {
        tabs.associate { it.id to it.iconRes } + mapOf(
            STARTUP_PLAYER to Lucide.drawable.lucide_ic_square_play,
            STARTUP_LAST_USED to Lucide.drawable.lucide_ic_history,
        )
    }
    val resources = LocalContext.current.resources
    val startDelayNone = stringResource(R.string.behavior_start_delay_none)

    SettingsScaffold(
        title = stringResource(R.string.settings_behavior),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.BEHAVIOR,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.behavior_startup)) {
                SingleChoiceSettingsTile(
                    title = stringResource(R.string.behavior_start_screen),
                    icon = lucide(startupIcons[behavior.startupScreen] ?: Lucide.drawable.lucide_ic_house),
                    selectedKey = behavior.startupScreen,
                    options = startupOptions,
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.STARTUP_SCREEN, it)
                    },
                    optionIcon = { key -> startupIcons[key]?.let { OptionIcon(it) } },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.behavior_autoplay),
                    icon = lucide(Lucide.drawable.lucide_ic_circle_play),
                    subtitle = stringResource(
                        if (behavior.autoPlayOnStartup) {
                            R.string.behavior_autoplay_desc
                        } else {
                            R.string.behavior_autoplay_desc_off
                        },
                    ),
                    checked = behavior.autoPlayOnStartup,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.AUTO_PLAY_ON_STARTUP, it)
                    },
                )

                NestedSettings(visible = behavior.autoPlayOnStartup) {
                    RulerSettingsTile(
                        title = stringResource(R.string.behavior_start_delay),
                        icon = lucide(Lucide.drawable.lucide_ic_timer),
                        range = START_DELAY_RANGE,
                        value = behavior.startupDelay,
                        onValueChange = { viewModel.updatePreference(PreferenceKeys.STARTUP_DELAY, it) },
                        valueText = { seconds ->
                            if (seconds == 0) {
                                startDelayNone
                            } else {
                                resources.getString(R.string.unit_seconds_value, seconds)
                            }
                        },
                        onTick = viewModel::tick,
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.behavior_interruptions)) {
                InterruptionTile(
                    title = stringResource(R.string.behavior_on_call),
                    icon = Lucide.drawable.lucide_ic_phone_call,
                    selectedKey = behavior.onPhoneCall,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.ON_PHONE_CALL, it) },
                )

                InterruptionTile(
                    title = stringResource(R.string.behavior_on_notification),
                    icon = Lucide.drawable.lucide_ic_bell,
                    selectedKey = behavior.onNotification,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.ON_NOTIFICATION, it) },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.behavior_resume_after),
                    subtitle = stringResource(
                        if (behavior.resumeAfterInterruption) {
                            R.string.behavior_resume_after_desc
                        } else {
                            R.string.behavior_resume_after_desc_off
                        },
                    ),
                    icon = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                    checked = behavior.resumeAfterInterruption,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.RESUME_AFTER_INTERRUPTION, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.behavior_screen)) {
                val keepScreenOn = remember(behavior.keepScreenOn) {
                    KeepScreenOnCondition.decode(behavior.keepScreenOn).mapTo(mutableSetOf()) { it.key }
                }
                ExpandableChoicesTile(
                    title = stringResource(R.string.behavior_keep_screen_on),
                    icon = lucide(Lucide.drawable.lucide_ic_sun),
                    options = listOf(
                        KeepScreenOnCondition.PLAYER_OPEN.key to stringResource(R.string.behavior_keep_screen_player),
                        KeepScreenOnCondition.PLAYING.key to stringResource(R.string.behavior_keep_screen_playing),
                        KeepScreenOnCondition.LYRICS_OPEN.key to stringResource(R.string.behavior_keep_screen_lyrics),
                    ),
                    selectedKeys = keepScreenOn,
                    onSelectionChange = { keys ->
                        val conditions = KeepScreenOnCondition.entries.filterTo(mutableSetOf()) { it.key in keys }
                        viewModel.updatePreference(
                            PreferenceKeys.KEEP_SCREEN_ON,
                            KeepScreenOnCondition.encode(conditions),
                        )
                    },
                    emptySummary = stringResource(R.string.behavior_keep_screen_none),
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.behavior_pip),
                    icon = lucide(Lucide.drawable.lucide_ic_picture_in_picture_2),
                    subtitle = stringResource(
                        if (behavior.pipModeEnabled) R.string.behavior_pip_desc else R.string.behavior_pip_desc_off,
                    ),
                    checked = behavior.pipModeEnabled,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.PIP_MODE_ENABLED, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.behavior_messages)) {
                val shownToasts = remember(behavior.mutedToasts) {
                    val muted = ToastCategory.decode(behavior.mutedToasts)
                    ToastCategory.silenceable.filterNot { it in muted }.mapNotNullTo(mutableSetOf()) { it.key }
                }
                ExpandableChoicesTile(
                    title = stringResource(R.string.behavior_toasts_shown),
                    icon = lucide(Lucide.drawable.lucide_ic_message_square),
                    options = ToastCategory.silenceable.mapNotNull { category ->
                        category.key?.let { key -> key to stringResource(toastCategoryLabel(category)) }
                    },
                    selectedKeys = shownToasts,
                    onSelectionChange = { keys ->
                        val muted = ToastCategory.silenceable.filterTo(mutableSetOf()) { it.key !in keys }
                        viewModel.updatePreference(PreferenceKeys.MUTED_TOASTS, ToastCategory.encode(muted))
                    },
                    emptySummary = stringResource(R.string.behavior_toasts_errors_only),
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.behavior_gestures)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.behavior_haptic),
                    icon = lucide(Lucide.drawable.lucide_ic_vibrate),
                    subtitle = stringResource(
                        if (behavior.hapticFeedback) {
                            R.string.behavior_haptic_desc
                        } else {
                            R.string.behavior_haptic_desc_off
                        },
                    ),
                    checked = behavior.hapticFeedback,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.HAPTIC_FEEDBACK, it)
                    },
                )

                GestureTile(
                    title = stringResource(R.string.gesture_shake),
                    icon = Lucide.drawable.lucide_ic_waves,
                    gesture = Gesture.SHAKE,
                    selected = behavior.shakeAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.SHAKE_ACTION, it.key) },
                )

                GestureTile(
                    title = stringResource(R.string.gesture_flip),
                    icon = Lucide.drawable.lucide_ic_flip_vertical_2,
                    gesture = Gesture.FLIP,
                    selected = behavior.flipAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.FLIP_ACTION, it.key) },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.behavior_player_gestures)) {
                GestureTile(
                    title = stringResource(R.string.gesture_swipe_left),
                    icon = Lucide.drawable.lucide_ic_move_left,
                    gesture = Gesture.SWIPE_LEFT,
                    selected = behavior.swipeLeftAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.SWIPE_LEFT_ACTION, it.key) },
                )

                GestureTile(
                    title = stringResource(R.string.gesture_swipe_right),
                    icon = Lucide.drawable.lucide_ic_move_right,
                    gesture = Gesture.SWIPE_RIGHT,
                    selected = behavior.swipeRightAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.SWIPE_RIGHT_ACTION, it.key) },
                )

                GestureTile(
                    title = stringResource(R.string.gesture_double_tap_left),
                    icon = Lucide.drawable.lucide_ic_chevrons_left,
                    gesture = Gesture.DOUBLE_TAP_LEFT,
                    selected = behavior.doubleTapLeftAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.DOUBLE_TAP_LEFT_ACTION, it.key) },
                )

                GestureTile(
                    title = stringResource(R.string.gesture_double_tap_right),
                    icon = Lucide.drawable.lucide_ic_chevrons_right,
                    gesture = Gesture.DOUBLE_TAP_RIGHT,
                    selected = behavior.doubleTapRightAction,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.DOUBLE_TAP_RIGHT_ACTION, it.key) },
                )
            }
        }
    }
}

@StringRes
private fun toastCategoryLabel(category: ToastCategory): Int = when (category) {
    ToastCategory.CONFIRMATION -> R.string.toast_category_confirmation
    ToastCategory.UNDO -> R.string.toast_category_undo
    ToastCategory.INFO -> R.string.toast_category_info
    ToastCategory.ALERT -> R.string.behavior_toasts_errors_only
}

@Composable
private fun OptionIcon(@DrawableRes icon: Int) {
    Icon(imageVector = lucide(icon), contentDescription = null, modifier = Modifier.size(22.dp))
}

@Composable
private fun InterruptionTile(title: String, @DrawableRes icon: Int, selectedKey: String, onSelect: (String) -> Unit) {
    SingleChoiceSettingsTile(
        title = title,
        icon = lucide(icon),
        selectedKey = selectedKey,
        options = listOf(
            "pause" to stringResource(R.string.behavior_pause),
            "duck" to stringResource(R.string.behavior_duck),
            "nothing" to stringResource(R.string.bt_nothing),
        ),
        onSelect = onSelect,
        optionIcon = { key ->
            OptionIcon(
                when (key) {
                    "pause" -> Lucide.drawable.lucide_ic_pause
                    "duck" -> Lucide.drawable.lucide_ic_volume_1
                    else -> Lucide.drawable.lucide_ic_ban
                },
            )
        },
    )
}

@Composable
private fun GestureTile(
    title: String,
    @DrawableRes icon: Int,
    gesture: Gesture,
    selected: GestureAction,
    onSelect: (GestureAction) -> Unit,
) {
    SingleChoiceSettingsTile(
        title = title,
        icon = lucide(icon),
        selectedKey = selected.key,
        options = gesture.choices.map { it.key to gestureActionLabel(gesture, it) },
        onSelect = { key -> onSelect(gesture.actionFor(key)) },
        optionIcon = { key -> OptionIcon(gestureActionIcon(gesture.actionFor(key))) },
    )
}

@Composable
private fun gestureActionLabel(gesture: Gesture, action: GestureAction): String = stringResource(
    when (action) {
        GestureAction.NONE -> R.string.gesture_action_none

        GestureAction.NEXT -> R.string.gesture_action_next

        GestureAction.PREVIOUS -> R.string.gesture_action_previous

        GestureAction.PLAY_PAUSE -> R.string.gesture_action_play_pause

        GestureAction.PAUSE ->
            if (gesture == Gesture.FLIP) R.string.gesture_action_pause_flip else R.string.gesture_action_pause

        GestureAction.SEEK_BACK -> R.string.gesture_action_seek_back

        GestureAction.SEEK_FORWARD -> R.string.gesture_action_seek_forward

        GestureAction.FAVORITE -> R.string.gesture_action_favorite

        GestureAction.SHUFFLE -> R.string.gesture_action_shuffle
    },
)

@DrawableRes
private fun gestureActionIcon(action: GestureAction): Int = when (action) {
    GestureAction.NONE -> Lucide.drawable.lucide_ic_ban
    GestureAction.NEXT -> Lucide.drawable.lucide_ic_skip_forward
    GestureAction.PREVIOUS -> Lucide.drawable.lucide_ic_skip_back
    GestureAction.PLAY_PAUSE -> Lucide.drawable.lucide_ic_play
    GestureAction.PAUSE -> Lucide.drawable.lucide_ic_pause
    GestureAction.SEEK_BACK -> Lucide.drawable.lucide_ic_rewind
    GestureAction.SEEK_FORWARD -> Lucide.drawable.lucide_ic_fast_forward
    GestureAction.FAVORITE -> Lucide.drawable.lucide_ic_heart
    GestureAction.SHUFFLE -> Lucide.drawable.lucide_ic_shuffle
}

private const val STARTUP_PLAYER = "player"
private const val STARTUP_LAST_USED = "last_used"
private val START_DELAY_RANGE = 0..10

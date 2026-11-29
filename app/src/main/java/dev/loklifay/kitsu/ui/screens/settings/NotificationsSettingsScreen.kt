package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.settingsSearchTarget
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel

val NOTIFICATION_SETTINGS = settingsIndex(
    SettingsTarget.NOTIFICATIONS,
    R.string.notif_style_label to "notification style compact expanded collapsed",
    R.string.notif_bg_color to "notification background color colorized artwork",
    R.string.notif_priority to "notification priority silent low standard",
    R.string.notif_btn_previous to "notification button previous track",
    R.string.notif_btn_play_pause to "notification button play pause",
    R.string.notif_btn_next to "notification button next track",
    R.string.notif_btn_favorite to "notification button favorite heart",
    R.string.notif_btn_stop to "notification button stop dismiss",
)

private const val STYLE_COMPACT = "compact"
private const val STYLE_EXPANDED = "expanded"
private const val BG_ARTWORK = "album_art"
private const val BG_NONE = "none"
private const val BUTTON_PREVIOUS = "previous"
private const val BUTTON_PLAY_PAUSE = "play_pause"
private const val BUTTON_NEXT = "next"
private const val BUTTON_FAVORITE = "favorite"
private const val BUTTON_STOP = "stop"

/** The order `KitsuNotificationProvider` adds the actions in, which is also the stored order. */
private val BUTTON_ORDER = listOf(BUTTON_PREVIOUS, BUTTON_PLAY_PAUSE, BUTTON_NEXT, BUTTON_FAVORITE, BUTTON_STOP)

/** What Palette picks as the dominant colour of `preview_cover`, the colour a colorized notification takes. */
private val STAND_IN_ARTWORK_COLOR = Color(0xFF7A2462)

private const val HIDDEN_BUTTON_ALPHA = 0.3f
private const val SHOWN_BUTTON_BACKGROUND_ALPHA = 0.14f
private const val PROGRESS_TRACK_ALPHA = 0.25f
private const val PROGRESS_SHARE = 0.4f
private val MOCK_SHAPE = RoundedCornerShape(KitsuRadius.XXL)

@Immutable
private data class NotificationButtonSlot(val key: String, @param:DrawableRes val icon: Int, val label: String)

@Composable
fun NotificationsSettingsScreen(onNavigateBack: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val notification by viewModel.notificationPreferences.collectAsStateWithLifecycle()
    // Values of options that were dropped as duplicates read as the option they looked like.
    val style = notification.notificationStyle.takeUnless { it == "big_picture" } ?: STYLE_EXPANDED
    val bgColor = notification.bgColor.takeUnless { it == "system" } ?: BG_NONE
    val enabledButtons = notification.notificationButtons
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

    val slots = listOf(
        NotificationButtonSlot(
            BUTTON_PREVIOUS,
            Lucide.drawable.lucide_ic_skip_back,
            stringResource(R.string.notif_btn_previous),
        ),
        NotificationButtonSlot(
            BUTTON_PLAY_PAUSE,
            Lucide.drawable.lucide_ic_play,
            stringResource(R.string.notif_btn_play_pause),
        ),
        NotificationButtonSlot(
            BUTTON_NEXT,
            Lucide.drawable.lucide_ic_skip_forward,
            stringResource(R.string.notif_btn_next),
        ),
        NotificationButtonSlot(
            BUTTON_FAVORITE,
            Lucide.drawable.lucide_ic_heart,
            stringResource(R.string.notif_btn_favorite),
        ),
        NotificationButtonSlot(
            BUTTON_STOP,
            Lucide.drawable.lucide_ic_square,
            stringResource(R.string.notif_btn_stop),
        ),
    )

    SettingsScaffold(
        title = stringResource(R.string.settings_notifications),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.NOTIFICATIONS,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.notif_buttons_section)) {
                NotificationPreview(
                    slots = slots,
                    enabledButtons = enabledButtons,
                    compact = style == STYLE_COMPACT,
                    colorized = bgColor == BG_ARTWORK,
                    onToggle = { key, shown ->
                        viewModel.updatePreference(
                            PreferenceKeys.NOTIFICATION_BUTTONS,
                            toggleButton(enabledButtons, key, shown),
                        )
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Text(
                    text = stringResource(R.string.notif_buttons_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.notif_style)) {
                SegmentedSettingsTile(
                    title = stringResource(R.string.notif_style_label),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_template),
                    subtitle = stringResource(R.string.notif_style_desc),
                    selectedKey = style,
                    options = listOf(
                        STYLE_COMPACT to stringResource(R.string.notif_compact),
                        STYLE_EXPANDED to stringResource(R.string.notif_expanded),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.NOTIFICATION_STYLE, it) },
                )
                SegmentedSettingsTile(
                    title = stringResource(R.string.notif_bg_color),
                    icon = lucide(Lucide.drawable.lucide_ic_paint_bucket),
                    selectedKey = bgColor,
                    options = listOf(
                        BG_ARTWORK to stringResource(R.string.notif_from_artwork),
                        BG_NONE to stringResource(R.string.notif_none),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.NOTIFICATION_BG_COLOR, it) },
                )
                SegmentedSettingsTile(
                    title = stringResource(R.string.notif_priority),
                    icon = lucide(
                        if (notification.priority == "low") {
                            Lucide.drawable.lucide_ic_bell_off
                        } else {
                            Lucide.drawable.lucide_ic_bell_ring
                        },
                    ),
                    subtitle = stringResource(R.string.notif_priority_desc),
                    selectedKey = notification.priority,
                    options = listOf(
                        "low" to stringResource(R.string.notif_low),
                        "standard" to stringResource(R.string.notif_standard),
                    ),
                    onSelect = { viewModel.updatePreference(PreferenceKeys.NOTIFICATION_PRIORITY, it) },
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(KitsuRadius.XL),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_info),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = stringResource(R.string.notif_oem_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The notification drawn collapsed and expanded; the expanded buttons are the editor, except play/pause. */
@Composable
private fun NotificationPreview(
    slots: List<NotificationButtonSlot>,
    enabledButtons: Set<String>,
    compact: Boolean,
    colorized: Boolean,
    onToggle: (key: String, shown: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (colorized) STAND_IN_ARTWORK_COLOR else scheme.surfaceContainerHighest,
        label = "notification_container",
    )
    val content by animateColorAsState(
        if (colorized) Color.White else scheme.onSurface,
        label = "notification_content",
    )
    // The collapsed view keeps the transport buttons only, as KitsuNotificationProvider lays it out.
    val collapsedKeys = if (compact) {
        setOf(BUTTON_PLAY_PAUSE)
    } else {
        setOf(BUTTON_PREVIOUS, BUTTON_PLAY_PAUSE, BUTTON_NEXT).filterTo(mutableSetOf()) {
            it == BUTTON_PLAY_PAUSE || it in enabledButtons
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GroupLabel(stringResource(R.string.state_collapsed))
        Surface(shape = MOCK_SHAPE, color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PreviewCover(size = 40.dp)
                Spacer(modifier = Modifier.width(12.dp))
                TrackLines(tint = content, modifier = Modifier.weight(1f))
                slots.filter { it.key in collapsedKeys }.forEach { slot ->
                    Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = lucide(slot.icon),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        GroupLabel(stringResource(R.string.state_expanded))
        Surface(shape = MOCK_SHAPE, color = container, contentColor = content, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_music),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.8f),
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    TrackLines(tint = content, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(12.dp))
                    PreviewCover(size = 56.dp)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(content.copy(alpha = PROGRESS_TRACK_ALPHA)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(PROGRESS_SHARE)
                            .height(3.dp)
                            .background(content),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    slots.forEach { slot ->
                        ButtonToggle(
                            slot = slot,
                            shown = slot.key == BUTTON_PLAY_PAUSE || slot.key in enabledButtons,
                            tint = content,
                            onToggle = { shown -> onToggle(slot.key, shown) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ButtonToggle(
    slot: NotificationButtonSlot,
    shown: Boolean,
    tint: Color,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fixed = slot.key == BUTTON_PLAY_PAUSE
    val iconAlpha by animateFloatAsState(if (shown) 1f else HIDDEN_BUTTON_ALPHA, label = "button_alpha")
    val background by animateColorAsState(
        if (shown) tint.copy(alpha = SHOWN_BUTTON_BACKGROUND_ALPHA) else Color.Transparent,
        label = "button_background",
    )
    val alwaysOn = stringResource(R.string.notif_btn_always_on)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .settingsSearchTarget(slot.label)
            .background(background)
            .toggleable(value = shown, enabled = !fixed, role = Role.Switch, onValueChange = onToggle)
            .semantics {
                contentDescription = slot.label
                if (fixed) stateDescription = alwaysOn
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(slot.icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(22.dp)
                .alpha(iconAlpha),
        )
    }
}

@Composable
private fun TrackLines(tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.preview_track_title),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.preview_track_artist),
            style = MaterialTheme.typography.bodySmall,
            color = tint.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewCover(size: Dp) {
    Image(
        painter = painterResource(R.drawable.preview_cover),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(KitsuRadius.M)),
    )
}

/** The stored comma-separated set with [button] switched; play/pause is always in it. */
private fun toggleButton(current: Set<String>, button: String, enabled: Boolean): String {
    val updated = current.toMutableSet()
    if (enabled) {
        updated.add(button)
    } else {
        updated.remove(button)
    }
    updated.add(BUTTON_PLAY_PAUSE)
    return BUTTON_ORDER.filter { it in updated }.joinToString(",")
}

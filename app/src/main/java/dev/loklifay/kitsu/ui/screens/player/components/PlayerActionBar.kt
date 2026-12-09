package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.screens.player.PlayerBarAction
import dev.loklifay.kitsu.ui.screens.player.PlayerBarState
import dev.loklifay.kitsu.ui.screens.player.isEnabled
import dev.loklifay.kitsu.ui.theme.LocalLargeControls

/** A long press on any button opens the editor; TalkBack gets the same through a custom action. */
@Composable
fun PlayerActionBar(
    actions: List<PlayerBarAction>,
    state: PlayerBarState,
    onAction: (PlayerBarAction) -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    val iconSize = if (LocalLargeControls.current) 30.dp else 24.dp
    val editLabel = stringResource(R.string.player_bar_edit)
    val onState = stringResource(R.string.state_on)
    val offState = stringResource(R.string.state_off)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { action ->
            val lit = action.isLit(state)
            val enabled = action.isEnabled(state)
            val badge = action.badge(state)
            Box {
                ControlButton(
                    onClick = { if (enabled) onAction(action) },
                    onLongClick = onEdit,
                    size = iconSize,
                    role = if (action.isToggle) Role.Switch else Role.Button,
                    // Still pressable when dimmed, since a long press edits the bar; TalkBack hears it as disabled.
                    modifier = Modifier.semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(editLabel) {
                                onEdit()
                                true
                            },
                        )
                        if (action.isToggle) stateDescription = if (lit) onState else offState
                        badge?.let { stateDescription = it }
                        if (!enabled) disabled()
                    },
                ) {
                    Icon(
                        imageVector = action.icon(state),
                        contentDescription = stringResource(action.labelRes),
                        tint = Color.White.copy(
                            alpha = when {
                                !enabled -> DISABLED_ALPHA
                                lit -> 1f
                                else -> IDLE_ALPHA
                            },
                        ),
                        modifier = Modifier.size(iconSize),
                    )
                }
                if (badge != null) BarBadge(badge, Modifier.align(Alignment.TopEnd))
            }
        }
    }
}

private val PlayerBarAction.isToggle: Boolean
    get() = this == PlayerBarAction.FAVORITE || this == PlayerBarAction.LYRICS

private fun PlayerBarAction.badge(state: PlayerBarState): String? = when (this) {
    PlayerBarAction.SLEEP_TIMER -> state.timerBadge
    PlayerBarAction.SPEED -> state.speedBadge
    else -> null
}

/** Decorative: the button's state already says it. */
@Composable
private fun BarBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = BADGE_TEXT_SIZE, lineHeight = BADGE_TEXT_SIZE),
        color = Color.Black,
        maxLines = 1,
        modifier = modifier
            .offset(x = BADGE_OFFSET, y = -BADGE_OFFSET)
            .clip(CircleShape)
            .background(Color.White)
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .clearAndSetSemantics {},
    )
}

private fun PlayerBarAction.isLit(state: PlayerBarState): Boolean = when (this) {
    PlayerBarAction.FAVORITE -> state.isFavorite

    PlayerBarAction.SLEEP_TIMER -> state.sleepTimerActive

    PlayerBarAction.SPEED -> state.speedChanged

    PlayerBarAction.BOOKMARKS -> state.hasBookmarks

    PlayerBarAction.LYRICS -> state.lyricsOpen

    PlayerBarAction.QUEUE,
    PlayerBarAction.ADD_TO_PLAYLIST,
    PlayerBarAction.EQUALIZER,
    PlayerBarAction.SHARE,
    PlayerBarAction.AOD,
    PlayerBarAction.ARTWORK,
    PlayerBarAction.FILE_INFO,
    PlayerBarAction.TRIM,
    PlayerBarAction.MORE,
    -> false
}

@Composable
fun PlayerBarAction.icon(state: PlayerBarState = PlayerBarState()): ImageVector = when (this) {
    PlayerBarAction.FAVORITE -> if (state.isFavorite) {
        lucideFilled(Lucide.drawable.lucide_ic_heart)
    } else {
        lucide(Lucide.drawable.lucide_ic_heart)
    }

    PlayerBarAction.LYRICS -> lucide(Lucide.drawable.lucide_ic_mic_vocal)

    PlayerBarAction.QUEUE -> lucide(Lucide.drawable.lucide_ic_list_music)

    PlayerBarAction.SLEEP_TIMER -> lucide(Lucide.drawable.lucide_ic_timer)

    PlayerBarAction.BOOKMARKS -> lucide(Lucide.drawable.lucide_ic_bookmark_check)

    PlayerBarAction.SPEED -> lucide(Lucide.drawable.lucide_ic_gauge)

    PlayerBarAction.ADD_TO_PLAYLIST -> lucide(Lucide.drawable.lucide_ic_list_plus)

    PlayerBarAction.EQUALIZER -> lucide(Lucide.drawable.lucide_ic_sliders_vertical)

    PlayerBarAction.SHARE -> lucide(Lucide.drawable.lucide_ic_share_2)

    PlayerBarAction.AOD -> lucide(Lucide.drawable.lucide_ic_moon)

    PlayerBarAction.ARTWORK -> lucide(Lucide.drawable.lucide_ic_maximize)

    PlayerBarAction.FILE_INFO -> lucide(Lucide.drawable.lucide_ic_info)

    PlayerBarAction.TRIM -> lucide(Lucide.drawable.lucide_ic_scissors)

    PlayerBarAction.MORE -> lucide(Lucide.drawable.lucide_ic_ellipsis)
}

val PlayerBarAction.labelRes: Int
    get() = when (this) {
        PlayerBarAction.FAVORITE -> R.string.player_favorite
        PlayerBarAction.LYRICS -> R.string.player_lyrics
        PlayerBarAction.QUEUE -> R.string.player_queue
        PlayerBarAction.SLEEP_TIMER -> R.string.player_sleep_timer
        PlayerBarAction.BOOKMARKS -> R.string.bookmark_bookmarks
        PlayerBarAction.SPEED -> R.string.player_playback_speed
        PlayerBarAction.ADD_TO_PLAYLIST -> R.string.action_add_to_playlist
        PlayerBarAction.EQUALIZER -> R.string.eq_title
        PlayerBarAction.SHARE -> R.string.action_share
        PlayerBarAction.AOD -> R.string.player_aod_mode
        PlayerBarAction.ARTWORK -> R.string.player_show_artwork
        PlayerBarAction.FILE_INFO -> R.string.action_file_info
        PlayerBarAction.TRIM -> R.string.action_trim
        PlayerBarAction.MORE -> R.string.player_bar_more
    }

private const val IDLE_ALPHA = 0.7f
private val BADGE_TEXT_SIZE = 9.sp
private val BADGE_OFFSET = 6.dp
private const val DISABLED_ALPHA = 0.3f

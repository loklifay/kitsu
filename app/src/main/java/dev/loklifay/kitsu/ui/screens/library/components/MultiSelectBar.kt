package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.CollectionMenuIcon
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * Floats where the search field sits. A card has room for six buttons on a phone, so the rest open a menu;
 * optional actions are hidden when their callback is null.
 */
@Composable
fun MultiSelectBar(
    selectedCount: Int,
    isVisible: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onEditTags: (() -> Unit)? = null,
    onTrim: (() -> Unit)? = null,
    onWriteLoudness: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    allSelected: Boolean = false,
    allFavorite: Boolean = false,
    onUnfavorite: (() -> Unit)? = null,
    onPlay: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val overflow = listOfNotNull(
        onPlay?.let { OverflowAction(Lucide.drawable.lucide_ic_play, R.string.action_play, it) },
        onPlayNext?.let { OverflowAction(Lucide.drawable.lucide_ic_skip_forward, R.string.action_play_next, it) },
        onEditTags?.let { OverflowAction(Lucide.drawable.lucide_ic_pencil, R.string.action_edit_tags, it) },
        onTrim?.let { OverflowAction(Lucide.drawable.lucide_ic_scissors, R.string.action_trim, it) },
        onWriteLoudness?.let { OverflowAction(Lucide.drawable.lucide_ic_gauge, R.string.action_write_loudness, it) },
        onHide?.let { OverflowAction(Lucide.drawable.lucide_ic_eye_off, R.string.action_hide, it) },
        onRemoveFromPlaylist?.let {
            OverflowAction(Lucide.drawable.lucide_ic_list_x, R.string.playlist_remove_track, it, danger = true)
        },
        onDelete?.let { OverflowAction(Lucide.drawable.lucide_ic_trash_2, R.string.action_delete, it, danger = true) },
    )
    val motion = currentMotion()

    AnimatedVisibility(
        visible = isVisible,
        enter = motion.enter(slideInVertically { -it } + fadeIn()),
        exit = motion.exit(slideOutVertically { -it } + fadeOut()),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(BAR_HEIGHT / 2),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(BAR_HEIGHT)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_x),
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }

                Text(
                    text = "$selectedCount",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                Spacer(modifier = Modifier.weight(1f))

                if (allSelected) {
                    BarButton(lucide(Lucide.drawable.lucide_ic_square_x), R.string.import_select_none, onClose)
                } else {
                    BarButton(
                        lucide(Lucide.drawable.lucide_ic_square_check),
                        R.string.selection_select_all,
                        onSelectAll,
                    )
                }
                BarButton(lucide(Lucide.drawable.lucide_ic_list_music), R.string.action_add_to_queue, onAddToQueue)
                BarButton(lucide(Lucide.drawable.lucide_ic_list_plus), R.string.action_add_to_playlist, onAddToPlaylist)
                if (allFavorite && onUnfavorite != null) {
                    BarButton(
                        lucideFilled(Lucide.drawable.lucide_ic_heart),
                        R.string.player_remove_favorite,
                        onUnfavorite,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    BarButton(lucide(Lucide.drawable.lucide_ic_heart), R.string.action_favorite, onFavorite)
                }

                if (overflow.isNotEmpty()) {
                    BarButton(
                        lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        R.string.action_more,
                        onClick = { menuOpen = true },
                    )
                }
            }
        }
    }

    if (menuOpen) {
        SelectionMenu(selectedCount, overflow, onDismiss = { menuOpen = false })
    }
}

private class OverflowAction(
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int,
    val onClick: () -> Unit,
    val danger: Boolean = false,
)

@Composable
private fun BarButton(
    icon: ImageVector,
    @StringRes description: Int,
    onClick: () -> Unit,
    tint: Color = LocalContentColor.current,
) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = stringResource(description), tint = tint)
    }
}

/** The rest of what can be done to the selection; the destructive rows come last, on their own. */
@Composable
private fun SelectionMenu(count: Int, actions: List<OverflowAction>, onDismiss: () -> Unit) {
    val (danger, safe) = actions.partition { it.danger }
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(
                title = stringResource(R.string.selection_selected, count),
                subtitle = null,
            ) { CollectionMenuIcon(Lucide.drawable.lucide_ic_list_checks) }
        },
    ) {
        listOf(safe, danger).filter { it.isNotEmpty() }.forEach { group ->
            ActionGroup {
                group.forEach { action ->
                    ActionRow(
                        icon = lucide(action.icon),
                        label = stringResource(action.label),
                        destructive = action.danger,
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}

private val BAR_HEIGHT = 52.dp

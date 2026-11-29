package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction

/**
 * A null callback drops its row. Built-in entries close the menu; [extraActions] rows close it themselves.
 *
 * @param artwork the header's cover, or a [CollectionMenuIcon]
 * @param onAction usually `rememberCollectionActions().perform(it, source, loader)`
 */
@Composable
fun CollectionContextMenu(
    title: String,
    subtitle: String?,
    onAction: (CollectionAction) -> Unit,
    onDismiss: () -> Unit,
    artwork: @Composable () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onEditTags: (() -> Unit)? = null,
    onTrimAll: (() -> Unit)? = null,
    onWriteLoudness: (() -> Unit)? = null,
    extraActions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    fun act(action: CollectionAction): () -> Unit = {
        onAction(action)
        onDismiss()
    }
    fun closing(run: () -> Unit): () -> Unit = {
        run()
        onDismiss()
    }
    ActionSheet(
        onDismiss = onDismiss,
        header = { ActionSheetHeader(title = title, subtitle = subtitle, artwork = artwork) },
        quickActions = listOf(
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_play),
                stringResource(R.string.action_play),
                onClick = act(CollectionAction.PLAY),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_shuffle),
                stringResource(R.string.action_shuffle),
                onClick = act(CollectionAction.SHUFFLE),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_skip_forward),
                stringResource(R.string.action_play_next),
                onClick = act(CollectionAction.PLAY_NEXT),
            ),
            QuickAction(
                lucide(Lucide.drawable.lucide_ic_list_music),
                stringResource(R.string.action_add_to_queue),
                onClick = act(CollectionAction.ADD_TO_QUEUE),
            ),
        ),
    ) {
        if (onAddToPlaylist != null) {
            ActionGroup {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_list_plus),
                    stringResource(R.string.action_add_to_playlist),
                    onClick = closing(onAddToPlaylist),
                )
            }
        }
        if (onGoToArtist != null) {
            ActionGroup {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_user),
                    stringResource(R.string.action_go_to_artist),
                    onClick = closing(onGoToArtist),
                )
            }
        }
        if (onEditTags != null || onTrimAll != null || onWriteLoudness != null) {
            ActionGroup {
                if (onEditTags != null) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_pencil),
                        stringResource(R.string.action_edit_tags),
                        onClick = closing(onEditTags),
                    )
                }
                if (onTrimAll != null) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_scissors),
                        stringResource(R.string.action_trim_all),
                        onClick = closing(onTrimAll),
                    )
                }
                if (onWriteLoudness != null) {
                    ActionRow(
                        lucide(Lucide.drawable.lucide_ic_gauge),
                        stringResource(R.string.action_write_loudness),
                        onClick = closing(onWriteLoudness),
                    )
                }
            }
        }
        if (extraActions != null) ActionGroup(content = extraActions)
    }
}

@Composable
fun CollectionMenuIcon(@DrawableRes icon: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(56.dp)
            .clip(RoundedCornerShape(KitsuRadius.TILE))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = lucide(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(26.dp),
        )
    }
}

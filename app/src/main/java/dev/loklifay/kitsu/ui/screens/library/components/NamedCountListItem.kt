package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.pinnedLine

/** A collection addressed by its name (a genre, a composer) with its track count, menu and optional play. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NamedCountListItem(
    name: String,
    trackCount: Int,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    onPlayClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = stringResource(R.string.action_open),
                onLongClickLabel = stringResource(R.string.action_more),
                onClick = onClick,
                onLongClick = onMoreClick,
            )
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NameAvatar(name = name, size = 48.dp, icon = icon)
        Spacer(modifier = Modifier.width(12.dp))
        val titleStyle = MaterialTheme.typography.bodyLarge
        val subtitleStyle = MaterialTheme.typography.bodySmall
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pinnedLine(titleStyle),
            )
            Text(
                text = pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.pinnedLine(subtitleStyle),
            )
        }
        if (onPlayClick != null) {
            IconButton(onClick = onPlayClick) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_play),
                    contentDescription = stringResource(R.string.action_play),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(onClick = onMoreClick) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                contentDescription = stringResource(R.string.action_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

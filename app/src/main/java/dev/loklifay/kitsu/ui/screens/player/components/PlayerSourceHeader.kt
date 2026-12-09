package dev.loklifay.kitsu.ui.screens.player.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackSourceType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

@DrawableRes
fun PlaybackSourceType.icon(): Int = when (this) {
    PlaybackSourceType.LIBRARY -> Lucide.drawable.lucide_ic_library_big
    PlaybackSourceType.FOLDER -> Lucide.drawable.lucide_ic_folder
    PlaybackSourceType.ALBUM -> Lucide.drawable.lucide_ic_disc_3
    PlaybackSourceType.ARTIST -> Lucide.drawable.lucide_ic_user
    PlaybackSourceType.GENRE -> Lucide.drawable.lucide_ic_guitar
    PlaybackSourceType.COMPOSER -> Lucide.drawable.lucide_ic_feather
    PlaybackSourceType.PLAYLIST -> Lucide.drawable.lucide_ic_list_music
    PlaybackSourceType.SMART_PLAYLIST -> Lucide.drawable.lucide_ic_sparkles
    PlaybackSourceType.SYSTEM_PLAYLIST -> Lucide.drawable.lucide_ic_history
    PlaybackSourceType.SEARCH -> Lucide.drawable.lucide_ic_search
    PlaybackSourceType.LIBRARY_FILTER -> Lucide.drawable.lucide_ic_list_filter
}

@StringRes
private fun PlaybackSource.fallbackLabel(): Int = when (type) {
    PlaybackSourceType.LIBRARY -> R.string.player_source_library
    PlaybackSourceType.FOLDER -> R.string.player_source_folder
    PlaybackSourceType.ALBUM -> R.string.player_source_album
    PlaybackSourceType.ARTIST -> R.string.player_source_artist
    PlaybackSourceType.GENRE -> R.string.player_source_genre
    PlaybackSourceType.COMPOSER -> R.string.player_source_composer
    PlaybackSourceType.PLAYLIST, PlaybackSourceType.SMART_PLAYLIST -> R.string.player_source_playlist
    PlaybackSourceType.SYSTEM_PLAYLIST -> systemPlaylistLabel(key)
    PlaybackSourceType.SEARCH -> R.string.player_source_search
    PlaybackSourceType.LIBRARY_FILTER -> R.string.player_source_library_filter
}

@StringRes
private fun systemPlaylistLabel(key: String): Int = when (key) {
    "favorites" -> R.string.playlist_favorites
    "recently_played" -> R.string.playlist_recently_played
    "most_played" -> R.string.playlist_most_played
    "recently_added" -> R.string.playlist_recently_added
    else -> R.string.player_source_playlist
}

/** [name] is null while it resolves, or for sources whose kind is their name. */
@Composable
fun PlayerSourceHeader(source: PlaybackSource, name: String?, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val label = when {
        name == null -> stringResource(source.fallbackLabel())

        source.type == PlaybackSourceType.SEARCH || source.type == PlaybackSourceType.LIBRARY_FILTER ->
            stringResource(R.string.player_source_query, name)

        else -> name
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(KitsuRadius.M))
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.player_source_open),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.player_playing_from),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = CAPTION_ALPHA),
            maxLines = 1,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = lucide(source.type.icon()),
                contentDescription = null,
                tint = Color.White.copy(alpha = NAME_ALPHA),
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = NAME_ALPHA),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val CAPTION_ALPHA = 0.6f
private const val NAME_ALPHA = 0.9f

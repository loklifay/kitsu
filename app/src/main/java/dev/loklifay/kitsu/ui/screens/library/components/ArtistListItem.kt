package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.pinnedLine

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistListItem(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    titleHighlight: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = stringResource(R.string.action_open),
                onLongClickLabel = onLongClick?.let { stringResource(R.string.action_more) },
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (artist.artworkUri != null) {
            AsyncImage(
                model = artist.artworkUri,
                contentDescription = artist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(CircleShape),
            )
        } else {
            NameAvatar(name = artistLabel(artist.name), size = 48.dp)
        }

        Spacer(modifier = Modifier.width(12.dp))

        val titleStyle = MaterialTheme.typography.bodyLarge
        val subtitleStyle = MaterialTheme.typography.bodySmall
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = matchedText(artistLabel(artist.name), titleHighlight),
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.pinnedLine(titleStyle),
            )
            val tracks = pluralStringResource(R.plurals.tracks_count, artist.trackCount, artist.trackCount)
            val albums = artist.albumCount
                .takeIf { it > 0 }
                ?.let { pluralStringResource(R.plurals.albums_count, it, it) }
            Text(
                text = listOfNotNull(tracks, albums).joinToString(" • "),
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.pinnedLine(subtitleStyle),
            )
        }
    }
}

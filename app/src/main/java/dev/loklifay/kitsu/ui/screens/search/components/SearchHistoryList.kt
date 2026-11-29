package dev.loklifay.kitsu.ui.screens.search.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.library.components.ArtistListItem
import dev.loklifay.kitsu.ui.screens.library.components.NamedCountListItem

/** What the search screen shows before typing: recent queries, top artists and composers, or a hint. */
@Composable
fun SearchHistoryList(
    recentSearches: List<String>,
    popularArtists: List<Artist>,
    popularComposers: List<ComposerWithCount>,
    onHistoryItemClick: (String) -> Unit,
    onHistoryItemDelete: (String) -> Unit,
    onClearHistory: () -> Unit,
    onInsertQuery: (String) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onComposerClick: (String) -> Unit,
    onComposerMenu: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (recentSearches.isEmpty() && popularArtists.isEmpty() && popularComposers.isEmpty()) {
            EmptyState(
                icon = lucide(Lucide.drawable.lucide_ic_search),
                title = stringResource(R.string.search_empty_title),
                message = stringResource(R.string.search_empty_hint),
            )
            return@Column
        }

        if (recentSearches.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(stringResource(R.string.search_recent))
                TextButton(onClick = onClearHistory) {
                    Text(stringResource(R.string.search_clear))
                }
            }

            recentSearches.forEach { query ->
                SearchHistoryItem(
                    query = query,
                    onClick = { onHistoryItemClick(query) },
                    onDelete = { onHistoryItemDelete(query) },
                    onInsertToField = { onInsertQuery(query) },
                )
            }
        }

        if (popularArtists.isNotEmpty()) {
            SectionLabel(
                text = stringResource(R.string.search_popular),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            popularArtists.forEach { artist ->
                ArtistListItem(artist = artist, onClick = { onArtistClick(artist) })
            }
        }

        if (popularComposers.isNotEmpty()) {
            SectionLabel(
                text = stringResource(R.string.search_popular_composers),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            popularComposers.forEach { composer ->
                NamedCountListItem(
                    name = composer.name,
                    trackCount = composer.trackCount,
                    onClick = { onComposerClick(composer.name) },
                    onMoreClick = { onComposerMenu(composer.name) },
                )
            }
        }
    }
}

@Composable
private fun SearchHistoryItem(query: String, onClick: () -> Unit, onDelete: () -> Unit, onInsertToField: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_history),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = query,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onInsertToField) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_arrow_up_left),
                contentDescription = stringResource(R.string.search_insert_query),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_x),
                contentDescription = stringResource(R.string.action_remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

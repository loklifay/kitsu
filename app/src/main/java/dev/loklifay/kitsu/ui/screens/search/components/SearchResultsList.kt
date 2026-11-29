package dev.loklifay.kitsu.ui.screens.search.components

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.SearchResults
import dev.loklifay.kitsu.domain.service.LyricsSearchHit
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.LocalTrackCoverSize
import dev.loklifay.kitsu.ui.components.common.NoResultsState
import dev.loklifay.kitsu.ui.components.common.SectionLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.pinnedLine
import dev.loklifay.kitsu.ui.screens.library.components.AlbumListItem
import dev.loklifay.kitsu.ui.screens.library.components.ArtistListItem
import dev.loklifay.kitsu.ui.screens.library.components.FolderListItem
import dev.loklifay.kitsu.ui.screens.library.components.NamedCountListItem
import dev.loklifay.kitsu.ui.screens.library.components.TrackListItem
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.trackCoverIconSize

/** The results of [query] by kind; while [searching] the old results stay so "nothing found" does not flash. */
@Composable
fun SearchResultsList(
    results: SearchResults,
    query: String,
    searching: Boolean,
    onTrackClick: (index: Int) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onArtistClick: (Artist) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onFolderClick: (Folder) -> Unit,
    modifier: Modifier = Modifier,
    onLyricsHitClick: (LyricsSearchHit) -> Unit = {},
    onComposerClick: (String) -> Unit = {},
    onComposerMenu: (String) -> Unit = {},
    onComposerPlay: (String) -> Unit = {},
    showAllTracks: Boolean = false,
    showAllAlbums: Boolean = false,
    showAllArtists: Boolean = false,
    showAllPlaylists: Boolean = false,
    showAllFolders: Boolean = false,
    showAllLyrics: Boolean = false,
    onShowAllTracks: () -> Unit = {},
    onShowAllAlbums: () -> Unit = {},
    onShowAllArtists: () -> Unit = {},
    onShowAllPlaylists: () -> Unit = {},
    onShowAllFolders: () -> Unit = {},
    onShowAllLyrics: () -> Unit = {},
) {
    if (results.isEmpty) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (searching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            } else {
                NoResultsState(query = query)
            }
        }
        return
    }
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)

    val filled = with(results) {
        listOf(listOfNotNull(composer), tracks, albums, artists, playlists, folders, lyrics).map { it.isNotEmpty() }
    }
    fun dividerAbove(section: Int) = filled.take(section).any { it }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        resultSection(
            name = "composer",
            dividerAbove = false,
            title = R.string.tag_composer,
            items = listOfNotNull(results.composer),
            showAll = true,
            onShowAll = {},
            key = { it.name },
        ) { composer ->
            NamedCountListItem(
                name = composer.name,
                trackCount = composer.trackCount,
                onClick = { onComposerClick(composer.name) },
                onMoreClick = { onComposerMenu(composer.name) },
                onPlayClick = { onComposerPlay(composer.name) },
            )
        }

        resultSection(
            name = "tracks",
            dividerAbove = dividerAbove(1),
            title = R.string.tab_tracks,
            items = results.tracks,
            showAll = showAllTracks,
            onShowAll = onShowAllTracks,
            key = { it.track.id },
        ) { hit ->
            TrackListItem(
                track = hit.track,
                onClick = { onTrackClick(results.tracks.indexOf(hit)) },
                titleHighlight = query,
            )
        }

        resultSection(
            name = "albums",
            dividerAbove = dividerAbove(2),
            title = R.string.tab_albums,
            items = results.albums,
            showAll = showAllAlbums,
            onShowAll = onShowAllAlbums,
            key = { it.album.id },
        ) { AlbumListItem(album = it.album, onClick = { onAlbumClick(it.album) }, titleHighlight = query) }

        resultSection(
            name = "artists",
            dividerAbove = dividerAbove(3),
            title = R.string.tab_artists,
            items = results.artists,
            showAll = showAllArtists,
            onShowAll = onShowAllArtists,
            key = { it.artist.id },
        ) { ArtistListItem(artist = it.artist, onClick = { onArtistClick(it.artist) }, titleHighlight = query) }

        resultSection(
            name = "playlists",
            dividerAbove = dividerAbove(4),
            title = R.string.nav_playlists,
            items = results.playlists,
            showAll = showAllPlaylists,
            onShowAll = onShowAllPlaylists,
            key = { it.playlist.id },
        ) { hit ->
            PlaylistSearchItem(hit.playlist, highlightMatches(hit.playlist.name, query, highlight)) {
                onPlaylistClick(hit.playlist)
            }
        }

        resultSection(
            name = "folders",
            dividerAbove = dividerAbove(5),
            title = R.string.tab_folders,
            items = results.folders,
            showAll = showAllFolders,
            onShowAll = onShowAllFolders,
            key = { it.folder.id },
        ) { FolderListItem(folder = it.folder, onClick = { onFolderClick(it.folder) }, titleHighlight = query) }

        resultSection(
            name = "lyrics",
            dividerAbove = dividerAbove(6),
            title = R.string.search_lyrics_header,
            items = results.lyrics,
            showAll = showAllLyrics,
            onShowAll = onShowAllLyrics,
            key = { "${it.trackId}_${it.matchedLine.hashCode()}" },
        ) { hit ->
            LyricsSearchItem(hit, highlightMatches(hit.matchedLine, query, highlight)) { onLyricsHitClick(hit) }
        }

        item(key = "bottom_spacer", contentType = ROW_SPACER) {
            Spacer(modifier = Modifier.height(LocalBottomOverlayPadding.current))
        }
    }
}

/** One kind of result, previewing [PREVIEW_LIMIT] rows until "show all"; [name] keeps keys and row types apart. */
private fun <T> LazyListScope.resultSection(
    name: String,
    dividerAbove: Boolean,
    @StringRes title: Int,
    items: List<T>,
    showAll: Boolean,
    onShowAll: () -> Unit,
    key: (T) -> Any,
    row: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    if (dividerAbove) {
        item(key = "${name}_divider", contentType = ROW_DIVIDER) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }
    }
    item(key = "${name}_header", contentType = ROW_HEADER) {
        SectionHeader(
            title = stringResource(R.string.search_section_title, stringResource(title), items.size),
            onShowAll = onShowAll,
            showAllVisible = items.size > PREVIEW_LIMIT && !showAll,
        )
    }
    items(
        items = if (showAll) items else items.take(PREVIEW_LIMIT),
        key = { "${name}_${key(it)}" },
        contentType = { name },
    ) { row(it) }
}

@Composable
private fun SectionHeader(title: String, onShowAll: () -> Unit, showAllVisible: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(title)
        if (showAllVisible) {
            TextButton(onClick = onShowAll) {
                Text(stringResource(R.string.search_show_all))
            }
        }
    }
}

@Composable
private fun PlaylistSearchItem(playlist: Playlist, title: AnnotatedString, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(KitsuRadius.S)),
            contentAlignment = Alignment.Center,
        ) {
            if (playlist.coverUri != null) {
                AsyncImage(
                    model = playlist.coverUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_list_video),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        SearchItemCaption(
            title = title,
            subtitle = pluralStringResource(R.plurals.tracks_count, playlist.trackCount, playlist.trackCount),
        )
    }
}

/** The two lines every result row shows, pinned: a hit falling back to another face would sit off its neighbours. */
@Composable
private fun RowScope.SearchItemCaption(title: AnnotatedString, subtitle: String, footer: @Composable () -> Unit = {}) {
    val titleStyle = MaterialTheme.typography.bodyLarge
    val subtitleStyle = MaterialTheme.typography.bodySmall
    Column(modifier = Modifier.weight(1f)) {
        Text(
            text = title,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pinnedLine(titleStyle),
        )
        Text(
            text = subtitle,
            style = subtitleStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pinnedLine(subtitleStyle),
        )
        footer()
    }
}

@Composable
private fun LyricsSearchItem(hit: LyricsSearchHit, line: AnnotatedString, onClick: () -> Unit) {
    val coverSize = LocalTrackCoverSize.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .clip(RoundedCornerShape(KitsuRadius.S)),
            contentAlignment = Alignment.Center,
        ) {
            if (hit.artworkUri != null) {
                AsyncImage(
                    model = hit.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(coverSize),
                )
            } else {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_mic_vocal),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(trackCoverIconSize(coverSize)),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        SearchItemCaption(title = AnnotatedString(hit.trackTitle), subtitle = hit.artistName) {
            Text(
                text = buildAnnotatedString {
                    append('\u201C')
                    append(line)
                    append('\u201D')
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val PREVIEW_LIMIT = 3

// Rows of each kind carry their section's name as content type, so LazyColumn never recycles a
// track row's nodes into an artist row.
private const val ROW_HEADER = "header"
private const val ROW_DIVIDER = "divider"
private const val ROW_SPACER = "spacer"

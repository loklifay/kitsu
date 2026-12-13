package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.CollectionContextMenu
import dev.loklifay.kitsu.ui.components.common.CollectionMenuIcon
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.screens.loudness.LocalLoudnessTagWriting
import dev.loklifay.kitsu.ui.screens.playlists.components.PlaylistPickerSheet
import dev.loklifay.kitsu.ui.screens.trim.LocalTrackTrimmer
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.LibraryMenusViewModel
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.PlaylistViewModel
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions

/**
 * The menu of an album, artist, genre or folder. It stays composed through the playlist picker, so the caller keeps
 * it until [onDismiss].
 */
@Composable
fun LibraryCollectionMenu(
    subject: MenuSubject,
    onDismiss: () -> Unit,
    onGoToArtist: ((Long) -> Unit)? = null,
    extraActions: (@Composable ColumnScope.() -> Unit)? = null,
    viewModel: LibraryMenusViewModel = hiltViewModel(),
    playlistViewModel: PlaylistViewModel = hiltViewModel(),
) {
    val collectionActions = rememberCollectionActions()
    val trimmer = LocalTrackTrimmer.current
    val tagWriting = LocalLoudnessTagWriting.current
    var pickerIds by remember { mutableStateOf<List<Long>?>(null) }
    // The shared menu closes itself after "add to playlist"; the picker it leads to must outlive that.
    var awaitingPicker by remember { mutableStateOf(false) }
    val noTracks = stringResource(R.string.collection_no_tracks)
    val showNoTracks = { ToastManager.show(noTracks) }

    val picking = pickerIds
    if (picking != null) {
        val playlists by playlistViewModel.userPlaylists.collectAsStateWithLifecycle()
        val added = stringResource(R.string.added_to_playlist)
        PlaylistPickerSheet(
            playlists = playlists,
            trackCount = picking.size,
            trackIds = picking,
            onDismiss = onDismiss,
            onPlaylistSelect = { playlistId ->
                playlistViewModel.addTracksToPlaylist(playlistId, picking)
                ToastManager.show(added, ToastType.SUCCESS)
                onDismiss()
            },
            onCreateNew = { name ->
                playlistViewModel.createPlaylistWithTracks(name, picking)
                ToastManager.show(added, ToastType.SUCCESS)
                onDismiss()
            },
        )
        return
    }

    val album = (subject as? MenuSubject.OfAlbum)?.album
    CollectionContextMenu(
        title = subject.title(),
        subtitle = subject.subtitle(),
        onAction = { action ->
            collectionActions.performOnIds(
                action = action,
                source = subject.source,
                loadIds = { viewModel.idsOf(subject) },
            )
        },
        onDismiss = { if (!awaitingPicker) onDismiss() },
        artwork = { SubjectArtwork(subject) },
        onAddToPlaylist = {
            awaitingPicker = true
            viewModel.withIds(
                subject,
                onEmpty = {
                    showNoTracks()
                    onDismiss()
                },
            ) { pickerIds = it }
        },
        onGoToArtist = if (album != null && onGoToArtist != null) {
            { viewModel.withAlbumArtist(album, onGoToArtist) }
        } else {
            null
        },
        onTrimAll = trimmer?.let { trim ->
            { viewModel.withTracks(subject, showNoTracks, trim::trimMany) }
        },
        onWriteLoudness = tagWriting?.let { writing -> { viewModel.withIds(subject, showNoTracks, writing::write) } },
        extraActions = extraActions,
    )
}

@Composable
private fun MenuSubject.title(): String = when (this) {
    is MenuSubject.OfAlbum -> album.name
    is MenuSubject.OfArtist -> artistLabel(artist.name)
    is MenuSubject.OfGenre -> genre
    is MenuSubject.OfComposer -> composer
    is MenuSubject.OfFolder -> folder.name
}

@Composable
private fun MenuSubject.subtitle(): String? = when (this) {
    is MenuSubject.OfAlbum -> listOfNotNull(
        artistLabel(album.albumArtist?.takeIf(String::isNotBlank) ?: album.artist),
        album.year?.toString(),
    ).joinToString(" • ")

    is MenuSubject.OfArtist -> pluralStringResource(R.plurals.tracks_count, artist.trackCount, artist.trackCount)

    is MenuSubject.OfGenre -> null

    is MenuSubject.OfComposer -> stringResource(R.string.tag_composer)

    is MenuSubject.OfFolder -> folder.path
}

@Composable
private fun SubjectArtwork(subject: MenuSubject) {
    val artwork = when (subject) {
        is MenuSubject.OfAlbum -> subject.album.artworkUri
        is MenuSubject.OfArtist -> subject.artist.artworkUri
        else -> null
    }
    when {
        artwork != null -> AsyncImage(
            model = artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(KitsuRadius.TILE)),
        )

        subject is MenuSubject.OfArtist -> NameAvatar(artistLabel(subject.artist.name), size = 56.dp)

        subject is MenuSubject.OfGenre ->
            NameAvatar(subject.genre, size = 56.dp, icon = GenreIcon.of(subject.genre).drawable)

        subject is MenuSubject.OfComposer -> NameAvatar(subject.composer, size = 56.dp)

        subject is MenuSubject.OfFolder -> CollectionMenuIcon(Lucide.drawable.lucide_ic_folder)

        else -> CollectionMenuIcon(Lucide.drawable.lucide_ic_disc_3)
    }
}

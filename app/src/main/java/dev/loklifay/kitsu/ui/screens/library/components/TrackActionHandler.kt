package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.isLibraryTrack
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.ui.components.common.rememberArtistNavigation
import dev.loklifay.kitsu.ui.components.common.rememberComposerNavigation
import dev.loklifay.kitsu.ui.components.common.rememberLibraryHideToggle
import dev.loklifay.kitsu.ui.screens.trim.LocalTrackTrimmer
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlinx.coroutines.launch

/**
 * Runs a [TrackAction]; one the screen cannot perform is not in [supported], so the menu never shows it.
 */
@Stable
class TrackActionHandler internal constructor(
    val supported: Set<TrackAction>,
    private val run: (Track, TrackAction) -> Unit,
) {
    operator fun invoke(track: Track, action: TrackAction) {
        if (action in supported) run(track, action)
    }

    /**
     * [supported] narrowed to [track]: file actions only for a track that owns its file (removing a playlist entry,
     * [removesEntry], touches none), and only rowless actions for a stream or externally opened file.
     */
    fun offers(track: Track, action: TrackAction, removesEntry: Boolean = false): Boolean = action in supported &&
        (track.isLibraryTrack || action in ROWLESS_ACTIONS) &&
        (track.ownsFile || action !in FILE_ACTIONS || (action == TrackAction.Delete && removesEntry))

    private companion object {
        val ROWLESS_ACTIONS = setOf(
            TrackAction.PlayNow,
            TrackAction.PlayNext,
            TrackAction.AddToQueue,
            TrackAction.FileInfo,
        )

        val FILE_ACTIONS = setOf(
            TrackAction.Trim,
            TrackAction.Share,
            TrackAction.SetAsRingtone,
            TrackAction.Delete,
        )
    }
}

/**
 * Builds the handler from what the screen can do: a null callback, or no [navigation], drops its actions from the menu.
 * [onPlayNow] stays a callback because it plays in the screen's own list order. [onRemove] deletes the
 * file on library screens and only drops the entry on a playlist screen.
 */
@Composable
@Suppress("LongParameterList", "CyclomaticComplexMethod")
fun rememberTrackActionHandler(
    onPlayNow: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onShowFileInfo: (Track) -> Unit,
    /** The player already plays what the menu is about, so it drops the "play" entry. */
    playsCurrentTrack: Boolean = false,
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onRemove: ((Track) -> Unit)? = null,
    onHide: ((Track) -> Unit)? = null,
    navigation: TrackNavigation? = null,
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    trackActionsViewModel: TrackActionsViewModel = hiltViewModel(),
): TrackActionHandler {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trimmer = LocalTrackTrimmer.current
    val toggleLibraryHidden = rememberLibraryHideToggle(trackActionsViewModel::setHiddenFromLibrary)
    val goToArtist = rememberArtistNavigation(
        resolve = trackActionsViewModel::artistsOf,
        onNavigate = { artistId -> navigation?.toArtist?.invoke(artistId) },
    )
    val goToComposer = rememberComposerNavigation { composer -> navigation?.toComposer?.invoke(composer) }

    return remember(
        onPlayNow, onToggleFavorite, onShowFileInfo, onAddToPlaylist, onRemove, onHide,
        navigation, playsCurrentTrack, trimmer,
        toggleLibraryHidden, goToArtist, goToComposer,
    ) {
        val supported = buildSet {
            addAll(
                listOf(
                    TrackAction.PlayNext,
                    TrackAction.AddToQueue,
                    TrackAction.ToggleFavorite,
                    TrackAction.Share,
                    TrackAction.SetAsRingtone,
                    TrackAction.FileInfo,
                ),
            )
            if (!playsCurrentTrack) add(TrackAction.PlayNow)
            if (onAddToPlaylist != null) add(TrackAction.AddToPlaylist)
            if (onRemove != null) add(TrackAction.Delete)
            if (onHide != null) add(TrackAction.Hide)
            // The player's track is rebuilt from the session and does not know the flag.
            if (onHide != null && !playsCurrentTrack) add(TrackAction.ToggleLibraryHidden)
            if (navigation != null) addAll(NAVIGATION_ACTIONS)
            if (trimmer != null) add(TrackAction.Trim)
        }

        TrackActionHandler(supported) { track, action ->
            when (action) {
                TrackAction.PlayNow -> onPlayNow(track)

                TrackAction.PlayNext -> playerViewModel.playNext(track)

                TrackAction.AddToQueue -> playerViewModel.addToQueue(track)

                TrackAction.AddToPlaylist -> onAddToPlaylist?.invoke(track)

                TrackAction.ToggleFavorite -> onToggleFavorite(track)

                TrackAction.Share -> shareTrack(context, track)

                TrackAction.SetAsRingtone -> scope.launch { setTrackAsRingtone(context, track) }

                TrackAction.FileInfo -> onShowFileInfo(track)

                TrackAction.EditTags -> navigation?.toTagEditor?.invoke(track.id)

                TrackAction.Trim -> trimmer?.edit(track)

                TrackAction.GoToAlbum -> track.albumId?.let { navigation?.toAlbum?.invoke(it) }

                TrackAction.GoToFolder -> track.folderId?.let { navigation?.toFolder?.invoke(it) }

                TrackAction.GoToGenre -> track.genre?.takeIf(String::isNotBlank)?.let {
                    navigation?.toGenre?.invoke(it)
                }

                TrackAction.GoToComposer -> goToComposer(track)

                TrackAction.GoToArtist -> goToArtist(track)

                TrackAction.Hide -> onHide?.invoke(track)

                TrackAction.ToggleLibraryHidden -> toggleLibraryHidden(track)

                TrackAction.Delete -> onRemove?.invoke(track)
            }
        }
    }
}

private val NAVIGATION_ACTIONS = listOf(
    TrackAction.GoToArtist,
    TrackAction.GoToAlbum,
    TrackAction.GoToFolder,
    TrackAction.GoToGenre,
    TrackAction.GoToComposer,
    TrackAction.EditTags,
)

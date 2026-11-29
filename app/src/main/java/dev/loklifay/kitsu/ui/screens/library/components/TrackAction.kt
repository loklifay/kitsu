package dev.loklifay.kitsu.ui.screens.library.components

sealed interface TrackAction {
    data object PlayNow : TrackAction
    data object PlayNext : TrackAction
    data object AddToQueue : TrackAction
    data object AddToPlaylist : TrackAction
    data object ToggleFavorite : TrackAction
    data object GoToArtist : TrackAction
    data object GoToAlbum : TrackAction
    data object GoToFolder : TrackAction
    data object GoToGenre : TrackAction
    data object GoToComposer : TrackAction
    data object EditTags : TrackAction
    data object Trim : TrackAction
    data object Share : TrackAction
    data object SetAsRingtone : TrackAction
    data object FileInfo : TrackAction
    data object Hide : TrackAction
    data object ToggleLibraryHidden : TrackAction
    data object Delete : TrackAction
}

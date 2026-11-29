package dev.loklifay.kitsu.ui.screens.playlists.components

sealed interface PlaylistAction {
    data object Play : PlaylistAction
    data object Shuffle : PlaylistAction
    data object PlayNext : PlaylistAction
    data object AddToQueue : PlaylistAction
    data object GoToPlaying : PlaylistAction
    data object AddTracks : PlaylistAction
    data object EditInfo : PlaylistAction
    data object EditRules : PlaylistAction
    data object Refresh : PlaylistAction
    data object Convert : PlaylistAction
    data object ChangeCover : PlaylistAction
    data object TogglePin : PlaylistAction
    data object AddShortcut : PlaylistAction
    data object Duplicate : PlaylistAction
    data object Export : PlaylistAction
    data object Clear : PlaylistAction
    data object Delete : PlaylistAction
}

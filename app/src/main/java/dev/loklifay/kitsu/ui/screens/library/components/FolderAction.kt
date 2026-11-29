package dev.loklifay.kitsu.ui.screens.library.components

/** What the folder menu adds to the ways every collection menu plays and queues. */
sealed interface FolderAction {
    data object PlayWithSubfolders : FolderAction
    data object CopyPath : FolderAction
    data object ToggleHide : FolderAction
    data object Exclude : FolderAction
}

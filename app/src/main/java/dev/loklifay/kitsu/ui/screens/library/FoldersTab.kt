package dev.loklifay.kitsu.ui.screens.library

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderNode
import dev.loklifay.kitsu.ui.screens.library.components.AlphabetBarMode
import dev.loklifay.kitsu.ui.screens.library.components.FolderListItem
import dev.loklifay.kitsu.ui.screens.library.components.IndexedListTab
import dev.loklifay.kitsu.ui.screens.library.components.TabChrome
import dev.loklifay.kitsu.ui.screens.library.components.TabEmptiness
import dev.loklifay.kitsu.util.formatDuration

/**
 * The folders tab: the tree's roots when [roots] is given, every folder in one list when [folders] is.
 */
@Composable
fun FoldersTab(
    folders: List<Folder>?,
    roots: List<FolderNode>?,
    onFolderClick: (Folder) -> Unit,
    onFolderMenu: (Folder, Boolean) -> Unit,
    covers: Map<Long, String> = emptyMap(),
    topPadding: Dp = 0.dp,
    /** Separate from [topPadding] so the rail follows the floating header without moving the list. */
    railTopPadding: Dp = topPadding,
    onAtTopChange: ((Boolean) -> Unit)? = null,
    alphabetBarMode: AlphabetBarMode = AlphabetBarMode.SCROLL,
    onLetterChange: () -> Unit = {},
    sortedByName: Boolean = true,
    /** The list is already narrowed by a query, so an empty one means no match, not no library. */
    searchActive: Boolean = false,
) {
    val chrome = TabChrome(topPadding, railTopPadding, onAtTopChange, alphabetBarMode, onLetterChange)
    val empty = TabEmptiness(Lucide.drawable.lucide_ic_folder_open, R.string.empty_folders, searchActive)
    if (roots != null) {
        IndexedListTab(
            items = roots,
            key = { it.folder.id },
            contentType = "folder_node",
            railLabel = { node: FolderNode -> node.folder.name }.takeIf { sortedByName },
            chrome = chrome,
            empty = empty,
        ) { node -> FolderNodeRow(node, onFolderClick, onFolderMenu) }
    } else {
        IndexedListTab(
            items = folders.orEmpty(),
            key = { it.id },
            contentType = "folder",
            railLabel = Folder::name.takeIf { sortedByName },
            chrome = chrome,
            empty = empty,
        ) { folder ->
            FolderListItem(
                folder = folder,
                onClick = { onFolderClick(folder) },
                onLongClick = { onFolderMenu(folder, false) },
                onMoreClick = { onFolderMenu(folder, false) },
                coverUris = listOfNotNull(covers[folder.id]),
            )
        }
    }
}

/** A folder of the tree: what its whole branch holds, and the branch's covers. */
@Composable
fun FolderNodeRow(
    node: FolderNode,
    onFolderClick: (Folder) -> Unit,
    onFolderMenu: (Folder, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasSubfolders = node.branchTrackCount > node.folder.trackCount
    FolderListItem(
        folder = node.folder,
        onClick = { onFolderClick(node.folder) },
        onLongClick = { onFolderMenu(node.folder, hasSubfolders) },
        onMoreClick = { onFolderMenu(node.folder, hasSubfolders) },
        subtitle = folderNodeSummary(node),
        coverUris = node.coverUris,
        modifier = modifier,
    )
}

/** What a folder's whole branch holds: its track count and total length. */
@Composable
fun folderNodeSummary(node: FolderNode): String = listOfNotNull(
    pluralStringResource(R.plurals.tracks_count, node.branchTrackCount, node.branchTrackCount),
    node.branchDurationMs.takeIf { it > 0 }?.formatDuration(),
).joinToString(" • ")

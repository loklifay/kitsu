package dev.loklifay.kitsu.ui.screens.library

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.ui.components.common.KitsuChip
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.library.components.CollectionHeader
import dev.loklifay.kitsu.ui.screens.library.components.FolderContextMenu
import dev.loklifay.kitsu.ui.screens.library.components.FolderCover
import dev.loklifay.kitsu.ui.screens.library.components.TrackDetailScaffold
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberDetailRows
import dev.loklifay.kitsu.ui.screens.library.components.rememberOrderTrackScreen
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction
import dev.loklifay.kitsu.ui.viewmodels.FolderDetailViewModel
import dev.loklifay.kitsu.ui.viewmodels.Loaded
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions
import dev.loklifay.kitsu.ui.viewmodels.valueOrNull

/**
 * One folder of the tree: the way down to it, its subfolders on top, its own tracks below, and
 * "play with subfolders" for the whole branch.
 */
@Composable
@Suppress("LongMethod")
fun FolderDetailScreen(
    onNavigateBack: () -> Unit = {},
    navigation: TrackNavigation = TrackNavigation.NONE,
    viewModel: FolderDetailViewModel = hiltViewModel(),
) {
    val folderState by viewModel.folder.collectAsStateWithLifecycle()
    val folder = folderState.valueOrNull
    val node by viewModel.node.collectAsStateWithLifecycle()
    val children by viewModel.children.collectAsStateWithLifecycle()
    val ancestors by viewModel.ancestors.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val pages = viewModel.pages.collectAsLazyPagingItems()
    val ownCount = order?.size ?: 0
    val playbackSource = PlaybackSource.folder(folder?.id ?: 0L)
    val collectionActions = rememberCollectionActions()
    var menuFolder by remember { mutableStateOf<Pair<Folder, Boolean>?>(null) }
    val playBranch = {
        collectionActions.performOnIds(
            CollectionAction.PLAY,
            playbackSource,
            loadIds = viewModel::trackIdsUnder,
        )
    }

    val screen = rememberOrderTrackScreen(order, playbackSource, navigation)
    val playback = screen.playback
    val actions = screen.actions

    TrackDetailScaffold(
        title = folder?.name.orEmpty(),
        rows = rememberDetailRows(order, pages),
        actions = actions,
        onNavigateBack = onNavigateBack,
        onTrackClick = playback::playRow,
        selectionSource = playbackSource,
        loading = folderState is Loaded.Loading,
        notFound = folderState is Loaded.Missing,
        topBarActions = {
            if (folder != null) {
                IconButton(onClick = { menuFolder = folder to children.isNotEmpty() }) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                        contentDescription = stringResource(R.string.action_more),
                    )
                }
            }
        },
    ) {
        item(key = "header") {
            CollectionHeader(
                title = folder?.name.orEmpty(),
                onPlay = { if (ownCount > 0) playback.playAll() else playBranch() },
                onShuffle = {
                    if (ownCount > 0) {
                        playback.shuffle()
                    } else {
                        collectionActions.performOnIds(
                            CollectionAction.SHUFFLE,
                            playbackSource,
                            loadIds = viewModel::trackIdsUnder,
                        )
                    }
                },
                playEnabled = (node?.branchTrackCount ?: ownCount) > 0,
                artwork = { FolderCover(node?.coverUris.orEmpty(), size = 160.dp) },
                facts = listOfNotNull(
                    pluralStringResource(R.plurals.tracks_count, ownCount, ownCount),
                    children.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.folders_count, it, it) },
                ),
            ) {
                folder?.let { Breadcrumbs(ancestors, it.path, navigation.toFolder) }
                if (children.isNotEmpty()) {
                    FilledTonalButton(onClick = playBranch, modifier = Modifier.padding(top = 12.dp)) {
                        Icon(
                            lucide(Lucide.drawable.lucide_ic_folder_tree),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.folder_play_with_subfolders),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
        if (children.isNotEmpty()) {
            items(children, key = { "folder:${it.folder.id}" }, contentType = { "folder_node" }) { child ->
                FolderNodeRow(
                    node = child,
                    onFolderClick = { navigation.toFolder(it.id) },
                    onFolderMenu = { target, nested -> menuFolder = target to nested },
                )
            }
        }
    }

    menuFolder?.let { (target, nested) ->
        FolderContextMenu(folder = target, hasSubfolders = nested, onDismiss = { menuFolder = null })
    }
}

/** The folders above this one, each a step back up the tree, and a button that copies the folder's path. */
@Composable
private fun Breadcrumbs(ancestors: List<Folder>, path: String, onOpen: (Long) -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ancestors.forEach { ancestor ->
                KitsuChip(
                    label = ancestor.name,
                    selected = false,
                    onClick = { onOpen(ancestor.id) },
                    icon = Lucide.drawable.lucide_ic_folder,
                    role = Role.Button,
                )
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        IconButton(
            onClick = {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText(path, path))
                context.showToast(R.string.file_info_copied, ToastType.SUCCESS)
            },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_copy),
                contentDescription = stringResource(R.string.folder_copy_path),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

package dev.loklifay.kitsu.ui.screens.library.components

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.viewmodels.CollectionAction
import dev.loklifay.kitsu.ui.viewmodels.LibraryMenusViewModel
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject
import dev.loklifay.kitsu.ui.viewmodels.rememberCollectionActions

/**
 * A folder's menu, shared by the folders tab, a folder screen and its subfolder rows.
 * A null [onExclude] drops "exclude from the library", which needs the caller's scope confirmation.
 */
@Composable
fun FolderContextMenu(
    folder: Folder,
    onDismiss: () -> Unit,
    hasSubfolders: Boolean = false,
    onExclude: (() -> Unit)? = null,
    viewModel: LibraryMenusViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val collectionActions = rememberCollectionActions()
    val hiddenMessage = stringResource(R.string.folder_hidden_toast)
    val undoLabel = stringResource(R.string.action_undo)

    fun perform(action: FolderAction) {
        onDismiss()
        when (action) {
            FolderAction.PlayWithSubfolders -> collectionActions.performOnIds(
                CollectionAction.PLAY,
                MenuSubject.OfFolder(folder).source,
                loadIds = { viewModel.trackIdsUnder(folder.id) },
            )

            FolderAction.CopyPath -> {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText(folder.name, folder.path))
                context.showToast(R.string.file_info_copied, ToastType.SUCCESS)
            }

            FolderAction.ToggleHide -> {
                val hide = !folder.isHidden
                viewModel.setFolderHidden(folder.id, hide)
                if (hide) {
                    ToastManager.undoable(hiddenMessage, undoLabel) { viewModel.setFolderHidden(folder.id, false) }
                }
            }

            FolderAction.Exclude -> onExclude?.invoke()
        }
    }

    LibraryCollectionMenu(
        subject = MenuSubject.OfFolder(folder),
        onDismiss = onDismiss,
        extraActions = {
            if (hasSubfolders) {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_folder_tree),
                    label = stringResource(R.string.folder_play_with_subfolders),
                    onClick = { perform(FolderAction.PlayWithSubfolders) },
                )
            }
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_copy),
                label = stringResource(R.string.folder_copy_path),
                onClick = { perform(FolderAction.CopyPath) },
            )
            ActionRow(
                icon = lucide(
                    if (folder.isHidden) Lucide.drawable.lucide_ic_eye else Lucide.drawable.lucide_ic_eye_off,
                ),
                label = stringResource(if (folder.isHidden) R.string.folder_show else R.string.folder_hide),
                onClick = { perform(FolderAction.ToggleHide) },
            )
            if (onExclude != null) {
                ActionRow(
                    icon = lucide(Lucide.drawable.lucide_ic_ban),
                    label = stringResource(R.string.folder_exclude),
                    destructive = true,
                    onClick = { perform(FolderAction.Exclude) },
                )
            }
        },
    )
}

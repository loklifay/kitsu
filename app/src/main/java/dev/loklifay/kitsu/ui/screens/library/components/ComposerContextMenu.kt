package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.viewmodels.MenuSubject

/**
 * A composer's menu, the same from the composers tab and the composer's screen. It stays composed
 * through the sort-name dialog it leads to, so the caller keeps it until [onDismiss].
 */
@Composable
fun ComposerContextMenu(composer: String, onDismiss: () -> Unit) {
    var settingSort by remember { mutableStateOf(false) }
    if (settingSort) {
        ComposerSortDialog(composer = composer, onDismiss = onDismiss)
        return
    }
    LibraryCollectionMenu(
        subject = MenuSubject.OfComposer(composer),
        onDismiss = onDismiss,
        extraActions = {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_arrow_down_a_z),
                label = stringResource(R.string.composer_sort_action),
                onClick = { settingSort = true },
            )
        },
    )
}

package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import kotlinx.coroutines.launch

/**
 * Shows while the playing row is off screen. [index] counts among the last [count] rows, so headers above them
 * (present in one layout, absent in the other) need no counting.
 */
@Composable
fun JumpToCurrentButton(listState: LazyListState, key: Any?, index: Int, count: Int, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val offScreen by remember(key, index) {
        derivedStateOf { index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.key == key } }
    }
    AnimatedVisibility(visible = offScreen, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    val leading = listState.layoutInfo.totalItemsCount - count
                    listState.animateScrollToItem((leading + index).coerceAtLeast(0))
                }
            },
        ) {
            Icon(
                lucide(Lucide.drawable.lucide_ic_locate_fixed),
                contentDescription = stringResource(R.string.playlist_go_to_current),
            )
        }
    }
}

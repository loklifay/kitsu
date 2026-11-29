package dev.loklifay.kitsu.ui.components.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide

/**
 * A swipe right puts the track next, a swipe left removes it;
 * the colour fills in as the swipe nears the commit point.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionBackground(state: SwipeToDismissBoxState, modifier: Modifier = Modifier) {
    val playNext = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
    val scheme = MaterialTheme.colorScheme
    val fill = if (playNext) scheme.primaryContainer else scheme.errorContainer
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val share = state.progress.coerceIn(0f, 1f)
                if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
                    val width = size.width * share
                    val left = if (playNext) 0f else size.width - width
                    drawRect(fill, topLeft = Offset(left, 0f), size = Size(width, size.height))
                }
            }
            .padding(horizontal = 20.dp),
        contentAlignment = if (playNext) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        if (state.dismissDirection != SwipeToDismissBoxValue.Settled) {
            Icon(
                imageVector = lucide(
                    if (playNext) Lucide.drawable.lucide_ic_skip_forward else Lucide.drawable.lucide_ic_trash_2,
                ),
                contentDescription = null,
                tint = if (playNext) scheme.onPrimaryContainer else scheme.error,
            )
        }
    }
}

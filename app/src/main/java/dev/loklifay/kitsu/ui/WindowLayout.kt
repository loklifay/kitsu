package dev.loklifay.kitsu.ui

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Whether screens lay their parts side by side. Decided once in `MainActivity` from the activity window, because
 * a dialog or sheet is a window of its own and `LocalWindowInfo` read inside one describes that window.
 */
val LocalWideLayout = compositionLocalOf { false }

/** Wide means wider than tall and too wide for one column to use the width; split screen is not. */
fun isWideWindow(size: DpSize): Boolean = size.width >= WIDE_MIN_WIDTH && size.width > size.height

/**
 * A fixed column count suits an upright phone; in a wide window tiles keep their size and as many fit as the width
 * holds.
 */
@Composable
fun tileColumns(columns: Int): GridCells {
    if (!LocalWideLayout.current) return GridCells.Fixed(columns)
    val shortSide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return GridCells.Adaptive(minSize = shortSide / columns)
}

private val WIDE_MIN_WIDTH = 600.dp

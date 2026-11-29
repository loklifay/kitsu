package dev.loklifay.kitsu.ui.components.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/**
 * The sheet stays composed at full width even in bar mode: a zero-width Material3 sheet leaves an invisible scrim
 * that takes every touch. The content keeps one place in the tree, so a rotation does not rebuild the app.
 */
// The two calls of [sheet] sit in branches that never compose together: modal or permanent.
@Suppress("ContentSlotReused")
@Composable
fun NavigationDrawerShell(
    enabled: Boolean,
    drawerState: DrawerState,
    sheet: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    permanent: Boolean = false,
    content: @Composable () -> Unit,
) {
    val modal = enabled && !permanent
    LaunchedEffect(modal) {
        if (!modal) drawerState.snapTo(DrawerValue.Closed)
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        modifier = modifier,
        gesturesEnabled = modal,
        drawerContent = {
            ModalDrawerSheet(modifier = if (modal) Modifier else Modifier.clearAndSetSemantics {}) {
                if (modal) sheet()
            }
        },
    ) {
        Row {
            if (enabled && permanent) {
                PermanentDrawerSheet(modifier = Modifier.width(PERMANENT_SHEET_WIDTH).fillMaxHeight()) { sheet() }
            }
            Box(modifier = Modifier.weight(1f)) { content() }
        }
    }
}

private val PERMANENT_SHEET_WIDTH = 280.dp

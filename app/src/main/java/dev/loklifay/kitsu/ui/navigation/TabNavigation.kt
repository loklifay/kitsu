package dev.loklifay.kitsu.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController

/** Stored values of the startup screen setting that name no tab. */
const val STARTUP_LAST_USED = "last_used"
const val STARTUP_PLAYER = "player"

/** The tab the app opens on. A hidden tab falls back to the first visible one. */
fun startupTab(startupScreen: String, lastUsedScreen: String, tabs: List<BottomNavItem<*>>): BottomNavItem<*> {
    val wanted = if (startupScreen == STARTUP_LAST_USED) lastUsedScreen else startupScreen
    return tabs.firstOrNull { it.id == wanted } ?: tabs.first()
}

/** The destination's place on the bar; -1 outside the visible tabs. */
fun List<BottomNavItem<*>>.indexOfTab(destination: NavDestination?): Int = indexOfFirst { tab ->
    destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true
}

/**
 * Switches to [tab], a tab's graph, with no other tab under it.
 * The first tab can change at run time, and a new start destination would drop every open screen.
 */
fun NavHostController.openTab(tab: Any) {
    navigate(tab) {
        popUpTo(graph.id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** [openTab], then back to the tab's first screen. */
fun NavHostController.openFirstScreen(tab: Any) {
    openTab(tab)
    popBackStack(allBottomNavItems.first { it.route == tab }.rootRoute, inclusive = false)
}

/** Opens [detail] over the first screen of [tab]. */
fun NavHostController.openUnderTab(tab: Any, detail: Any) {
    openFirstScreen(tab)
    navigate(detail)
}

/**
 * Goes back to the tab's first screen, or scrolls it to the top when it is already open.
 * A screen opened from one tab can belong to another, so the first screen below decides.
 */
fun NavHostController.tapTab(tab: BottomNavItem<*>) {
    when {
        currentDestination?.hasRoute(tab.rootRoute::class) == true -> TabReselection.reselect(tab.id)
        popBackStack(tab.rootRoute, inclusive = false) -> Unit
        else -> openTab(tab.route)
    }
}

/** Back from another tab leads to the first screen of [firstTab]; from there it leaves the app. */
@Composable
fun BackToFirstTab(navController: NavHostController, currentEntry: NavBackStackEntry?, firstTab: BottomNavItem<*>) {
    val leavesTab = currentEntry != null &&
        navController.previousBackStackEntry == null &&
        !currentEntry.destination.hasRoute(firstTab.rootRoute::class)
    BackHandler(enabled = leavesTab) { navController.openFirstScreen(firstTab.route) }
}

package dev.loklifay.kitsu.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navigation
import kotlin.reflect.KClass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TabNavigationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController
    private var tabs by mutableStateOf(getOrderedNavItems(listOf("home", "library", "albums", "settings")))

    @Test
    fun `back from another tab leads to the first one and then leaves the app`() {
        show(start = "albums")

        back()
        assertShown(HomeRoute::class)
        back()

        assertTrue(rule.activity.isFinishing)
    }

    @Test
    fun `a hidden home never comes up on back`() {
        tabs = getOrderedNavItems(listOf("library", "albums", "settings"))
        show(start = "library")

        go { openTab(AlbumsGraphRoute) }
        back()
        assertShown(LibraryRoute::class)
        back()

        assertTrue(rule.activity.isFinishing)
    }

    @Test
    fun `reordering the tabs from settings keeps the open screen and moves where back ends`() {
        show(start = "home")
        go { openTab(SettingsGraphRoute) }
        go { navigate(AppearanceSettingsRoute) }

        rule.runOnIdle { tabs = getOrderedNavItems(listOf("library", "albums", "settings")) }
        assertShown(AppearanceSettingsRoute::class)
        back()
        assertShown(SettingsRoute::class)
        back()

        assertShown(LibraryRoute::class)
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun `back to the first tab shows its first screen, not what was open in it`() {
        show(start = "home")
        go { navigate(StatisticsRoute) }
        go { openTab(LibraryGraphRoute) }

        back()

        assertShown(HomeRoute::class)
    }

    @Test
    fun `a tab comes back with the screen left open in it`() {
        show(start = "home")
        go { openTab(AlbumsGraphRoute) }
        go { navigate(AlbumDetailRoute(1)) }

        go { openTab(LibraryGraphRoute) }
        assertShown(LibraryRoute::class)
        go { openTab(AlbumsGraphRoute) }

        assertShown(AlbumDetailRoute::class)
        back()
        assertShown(AlbumsRoute::class)
    }

    @Test
    fun `an album opened from home leaves for either tab the user taps`() {
        show(start = "home")
        go { navigate(AlbumDetailRoute(1)) }

        go { tapTab(tabs.first { it.id == "home" }) }
        assertShown(HomeRoute::class)
        go { navigate(AlbumDetailRoute(1)) }
        go { tapTab(tabs.first { it.id == "albums" }) }

        assertShown(AlbumsRoute::class)
    }

    @Test
    fun `a detail opened under a tab replaces what was open there`() {
        show(start = "home")
        go { openUnderTab(AlbumsGraphRoute, AlbumDetailRoute(1)) }
        go { openUnderTab(AlbumsGraphRoute, ArtistDetailRoute(2)) }
        go { openTab(HomeGraphRoute) }
        go { openTab(AlbumsGraphRoute) }

        assertShown(ArtistDetailRoute::class)
        back()
        assertShown(AlbumsRoute::class)
    }

    @Test
    fun `a back stack restored after the process died still ends at the first tab`() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { Tabs(start = "library") }
        go { openTab(AlbumsGraphRoute) }
        go { navigate(AlbumDetailRoute(1)) }

        restoration.emulateSavedInstanceStateRestore()

        assertShown(AlbumDetailRoute::class)
        back()
        assertShown(AlbumsRoute::class)
        back()
        assertShown(HomeRoute::class)
    }

    private fun show(start: String) = rule.setContent { Tabs(start) }

    @Composable
    private fun Tabs(start: String) {
        navController = rememberNavController()
        val entry by navController.currentBackStackEntryAsState()
        BackToFirstTab(navController, entry, tabs.first())
        NavHost(navController, startDestination = allBottomNavItems.first { it.id == start }.route) {
            navigation<HomeGraphRoute>(startDestination = HomeRoute) {
                composable<HomeRoute> {}
                composable<StatisticsRoute> {}
            }
            navigation<LibraryGraphRoute>(startDestination = LibraryRoute) { composable<LibraryRoute> {} }
            navigation<AlbumsGraphRoute>(startDestination = AlbumsRoute) {
                composable<AlbumsRoute> {}
                composable<AlbumDetailRoute> {}
                composable<ArtistDetailRoute> {}
            }
            navigation<SettingsGraphRoute>(startDestination = SettingsRoute) {
                composable<SettingsRoute> {}
                composable<AppearanceSettingsRoute> {}
            }
        }
    }

    private fun go(action: NavHostController.() -> Unit) {
        rule.runOnIdle { navController.action() }
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun assertShown(route: KClass<*>) = rule.runOnIdle {
        val shown = navController.currentDestination
        assertTrue("$shown is shown instead of $route", shown?.hasRoute(route) == true)
    }
}

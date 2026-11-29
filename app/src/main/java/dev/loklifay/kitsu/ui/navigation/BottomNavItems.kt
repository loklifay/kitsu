package dev.loklifay.kitsu.ui.navigation

import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R

val allBottomNavItems = listOf(
    BottomNavItem(
        id = "home",
        labelResId = R.string.nav_home,
        route = HomeGraphRoute,
        rootRoute = HomeRoute,
        iconRes = Lucide.drawable.lucide_ic_house,
    ),
    BottomNavItem(
        id = "library",
        labelResId = R.string.nav_library,
        route = LibraryGraphRoute,
        rootRoute = LibraryRoute,
        iconRes = Lucide.drawable.lucide_ic_library,
    ),
    BottomNavItem(
        id = "albums",
        labelResId = R.string.tab_albums,
        route = AlbumsGraphRoute,
        rootRoute = AlbumsRoute,
        iconRes = Lucide.drawable.lucide_ic_disc_3,
    ),
    BottomNavItem(
        id = "playlists",
        labelResId = R.string.nav_playlists,
        route = PlaylistsGraphRoute,
        rootRoute = PlaylistsRoute,
        iconRes = Lucide.drawable.lucide_ic_list_music,
    ),
    BottomNavItem(
        id = "settings",
        labelResId = R.string.nav_settings,
        route = SettingsGraphRoute,
        rootRoute = SettingsRoute,
        iconRes = Lucide.drawable.lucide_ic_settings,
    ),
)

/** The one tab that cannot be hidden: nothing else leads into settings. */
const val SETTINGS_TAB_ID = "settings"

/**
 * Tabs in stored order; unlisted ids are hidden, and a list naming none shows every tab.
 * Settings is appended when the stored order omits it.
 */
fun getOrderedNavItems(navTabOrder: List<String>): List<BottomNavItem<*>> {
    val listed = navTabOrder.mapNotNull { id -> allBottomNavItems.find { it.id == id } }
        .distinct()
        .ifEmpty { allBottomNavItems }
    if (listed.any { it.id == SETTINGS_TAB_ID }) return listed
    return listed + allBottomNavItems.first { it.id == SETTINGS_TAB_ID }
}

val mainGraphRoutes = setOf(
    HomeGraphRoute::class,
    LibraryGraphRoute::class,
    AlbumsGraphRoute::class,
    PlaylistsGraphRoute::class,
    SettingsGraphRoute::class,
    HomeRoute::class,
    LibraryRoute::class,
    AlbumsRoute::class,
    PlaylistsRoute::class,
    SettingsRoute::class,
    AlbumDetailRoute::class,
    ArtistDetailRoute::class,
    FolderDetailRoute::class,
    PlaylistDetailRoute::class,
    SystemPlaylistRoute::class,
    SmartPlaylistRoute::class,
    AppearanceSettingsRoute::class,
    PlaybackSettingsRoute::class,
    LibrarySettingsRoute::class,
    BluetoothSettingsRoute::class,
    InputMonitorRoute::class,
    NotificationsSettingsRoute::class,
    IntegrationsSettingsRoute::class,
    PerformanceSettingsRoute::class,
    PrivacySettingsRoute::class,
    AccessibilitySettingsRoute::class,
    BehaviorSettingsRoute::class,
    AdvancedSettingsRoute::class,
    AboutRoute::class,
    StatisticsRoute::class,
    EqualizerRoute::class,
    SearchRoute::class,
    DuplicatesRoute::class,
    GenreDetailRoute::class,
    ComposerDetailRoute::class,
    HiddenTracksRoute::class,
    RadioRoute::class,
)

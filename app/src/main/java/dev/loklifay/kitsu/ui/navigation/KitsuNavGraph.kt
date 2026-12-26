package dev.loklifay.kitsu.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.navigation
import androidx.navigation.toRoute
import dev.loklifay.kitsu.ui.screens.home.HomeScreen
import dev.loklifay.kitsu.ui.screens.home.RadioScreen
import dev.loklifay.kitsu.ui.screens.library.AlbumDetailScreen
import dev.loklifay.kitsu.ui.screens.library.AlbumsScreen
import dev.loklifay.kitsu.ui.screens.library.ArtistDetailScreen
import dev.loklifay.kitsu.ui.screens.library.ComposerDetailScreen
import dev.loklifay.kitsu.ui.screens.library.DuplicatesScreen
import dev.loklifay.kitsu.ui.screens.library.FolderDetailScreen
import dev.loklifay.kitsu.ui.screens.library.GenreDetailScreen
import dev.loklifay.kitsu.ui.screens.library.HiddenTracksScreen
import dev.loklifay.kitsu.ui.screens.library.LibraryScreen
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.lyrics.LyricsScreen
import dev.loklifay.kitsu.ui.screens.playlists.AddTracksScreen
import dev.loklifay.kitsu.ui.screens.playlists.PlaylistDetailScreen
import dev.loklifay.kitsu.ui.screens.playlists.PlaylistImportScreen
import dev.loklifay.kitsu.ui.screens.playlists.PlaylistsScreen
import dev.loklifay.kitsu.ui.screens.playlists.SmartPlaylistEditorScreen
import dev.loklifay.kitsu.ui.screens.playlists.SmartPlaylistScreen
import dev.loklifay.kitsu.ui.screens.playlists.SystemPlaylistScreen
import dev.loklifay.kitsu.ui.screens.search.SearchScreen
import dev.loklifay.kitsu.ui.screens.settings.AboutScreen
import dev.loklifay.kitsu.ui.screens.settings.AccessibilitySettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.AdvancedSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.AppearanceSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.BehaviorSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.BluetoothSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.EqualizerScreen
import dev.loklifay.kitsu.ui.screens.settings.ErrorLogsScreen
import dev.loklifay.kitsu.ui.screens.settings.HomeScreenSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.InputMonitorScreen
import dev.loklifay.kitsu.ui.screens.settings.IntegrationsSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.LibrarySettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.LicensesScreen
import dev.loklifay.kitsu.ui.screens.settings.NotificationsSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.PerformanceSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.PlaybackSettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.PrivacyPolicyScreen
import dev.loklifay.kitsu.ui.screens.settings.PrivacySettingsScreen
import dev.loklifay.kitsu.ui.screens.settings.SettingsScreen
import dev.loklifay.kitsu.ui.screens.statistics.StatisticsScreen
import dev.loklifay.kitsu.ui.screens.tageditor.TagEditorScreen

/**
 * [modifier] applies to main screens and includes the Scaffold inner padding.
 * [startTab] must stay the same while the graph is shown: a new start destination drops the back stack.
 */
@Composable
fun KitsuNavGraph(
    navController: NavHostController,
    startTab: BottomNavItem<*>,
    modifier: Modifier = Modifier,
    albumsInitialPage: Int = 0,
    onSwipeToPrevCategory: () -> Unit = {},
    onSwipeToNextCategory: () -> Unit = {},
    tabs: List<BottomNavItem<*>> = allBottomNavItems,
) {
    val toArtist: (Long) -> Unit = { navController.navigate(ArtistDetailRoute(it)) }
    val toAlbum: (Long) -> Unit = { navController.navigate(AlbumDetailRoute(it)) }
    val toFolder: (Long) -> Unit = { navController.navigate(FolderDetailRoute(it)) }
    val toTagEditor: (Long) -> Unit = { navController.navigate(TagEditorRoute(it)) }
    val toGenre: (String) -> Unit = { navController.navigate(GenreDetailRoute(it)) }
    val toComposer: (String) -> Unit = { navController.navigate(ComposerDetailRoute(it)) }
    val trackNavigation = remember(navController) {
        TrackNavigation(toArtist, toAlbum, toFolder, toTagEditor, toGenre, toComposer)
    }

    KitsuNavHost(navController = navController, startDestination = startTab.route, tabs = tabs) {
        navigation<HomeGraphRoute>(startDestination = HomeRoute) {
            composable<HomeRoute> {
                NavScreen(modifier) {
                    HomeScreen(
                        onOpenStatistics = { navController.navigate(StatisticsRoute) },
                        onOpenRadio = { navController.navigate(RadioRoute) },
                        onOpenSystemPlaylist = { navController.navigate(SystemPlaylistRoute(it)) },
                        onCustomize = { navController.navigate(HomeScreenSettingsRoute) },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<RadioRoute> {
                NavScreen(modifier) {
                    RadioScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<StatisticsRoute> {
                NavScreen(modifier) {
                    StatisticsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToArtist = toArtist,
                        onNavigateToAlbum = toAlbum,
                    )
                }
            }
        }

        navigation<LibraryGraphRoute>(startDestination = LibraryRoute) {
            // Lives in the Library graph because that is where its entry point is: the nav bar
            // highlights the tab whose graph the destination belongs to.
            composable<SearchRoute> {
                NavScreen {
                    SearchScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onAlbumClick = { album ->
                            navController.navigate(AlbumDetailRoute(album.id))
                        },
                        onArtistClick = { artist ->
                            navController.navigate(ArtistDetailRoute(artist.id))
                        },
                        onPlaylistClick = { playlist ->
                            navController.navigate(
                                if (playlist.isSmart) {
                                    SmartPlaylistRoute(playlist.id)
                                } else {
                                    PlaylistDetailRoute(playlist.id)
                                },
                            )
                        },
                        onFolderClick = { folder ->
                            navController.navigate(FolderDetailRoute(folder.id))
                        },
                        onComposerClick = toComposer,
                    )
                }
            }
            composable<LibraryRoute> {
                NavScreen(modifier) {
                    LibraryScreen(
                        navigation = trackNavigation,
                        onOpenSearch = { navController.navigate(SearchRoute) },
                    )
                }
            }
            composable<TagEditorRoute> {
                NavScreen(modifier) {
                    TagEditorScreen(
                        onNavigateBack = { navController.popBackStack() },
                    )
                }
            }
        }

        navigation<AlbumsGraphRoute>(startDestination = AlbumsRoute) {
            composable<AlbumsRoute> {
                NavScreen(modifier) {
                    AlbumsScreen(
                        initialPage = albumsInitialPage,
                        onAlbumClick = { album -> navController.navigate(AlbumDetailRoute(album.id)) },
                        onArtistClick = { artist -> navController.navigate(ArtistDetailRoute(artist.id)) },
                        onFolderClick = { folder -> navController.navigate(FolderDetailRoute(folder.id)) },
                        onGenreClick = toGenre,
                        onComposerClick = toComposer,
                        onNavigateToArtist = toArtist,
                        onSwipeToPrevCategory = onSwipeToPrevCategory,
                        onSwipeToNextCategory = onSwipeToNextCategory,
                    )
                }
            }
            composable<AlbumDetailRoute> {
                NavScreen(modifier) {
                    AlbumDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<ArtistDetailRoute> {
                NavScreen(modifier) {
                    ArtistDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<FolderDetailRoute> {
                NavScreen(modifier) {
                    FolderDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<ComposerDetailRoute> {
                NavScreen(modifier) {
                    ComposerDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<GenreDetailRoute> {
                NavScreen(modifier) {
                    GenreDetailScreen(
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
        }

        navigation<PlaylistsGraphRoute>(startDestination = PlaylistsRoute) {
            composable<PlaylistsRoute> {
                NavScreen(modifier) {
                    PlaylistsScreen(
                        onNavigateToSystemPlaylist = { systemType ->
                            navController.navigate(SystemPlaylistRoute(systemType))
                        },
                        onNavigateToPlaylistDetail = { playlistId ->
                            navController.navigate(PlaylistDetailRoute(playlistId))
                        },
                        onNavigateToSmartPlaylist = { playlistId ->
                            navController.navigate(SmartPlaylistRoute(playlistId))
                        },
                        onNavigateToSmartEditor = { playlistId ->
                            navController.navigate(SmartPlaylistEditorRoute(playlistId))
                        },
                        onNavigateToAddTracks = { playlistId ->
                            navController.navigate(AddTracksRoute(playlistId))
                        },
                        onNavigateToImport = { uri -> navController.navigate(PlaylistImportRoute(uri)) },
                    )
                }
            }
            composable<PlaylistDetailRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<PlaylistDetailRoute>()
                NavScreen(modifier) {
                    PlaylistDetailScreen(
                        playlistId = route.playlistId,
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                        onNavigateToAddTracks = { playlistId -> navController.navigate(AddTracksRoute(playlistId)) },
                        onNavigateToPlaylist = { id -> navController.navigate(PlaylistDetailRoute(id)) },
                    )
                }
            }
            composable<SystemPlaylistRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<SystemPlaylistRoute>()
                NavScreen(modifier) {
                    SystemPlaylistScreen(
                        systemType = route.systemType,
                        onNavigateBack = { navController.popBackStack() },
                        navigation = trackNavigation,
                    )
                }
            }
            composable<SmartPlaylistRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<SmartPlaylistRoute>()
                NavScreen(modifier) {
                    SmartPlaylistScreen(
                        playlistId = route.playlistId,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToEditor = { playlistId ->
                            navController.navigate(SmartPlaylistEditorRoute(playlistId))
                        },
                        navigation = trackNavigation,
                        onNavigateToPlaylist = { id -> navController.navigate(PlaylistDetailRoute(id)) },
                    )
                }
            }
            composable<SmartPlaylistEditorRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<SmartPlaylistEditorRoute>()
                NavScreen(modifier) {
                    SmartPlaylistEditorScreen(
                        playlistId = route.playlistId,
                        onNavigateBack = { navController.popBackStack() },
                        onSave = { savedId ->
                            navController.popBackStack()
                            if (route.playlistId <= 0) navController.navigate(SmartPlaylistRoute(savedId))
                        },
                    )
                }
            }
            composable<AddTracksRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<AddTracksRoute>()
                NavScreen(modifier) {
                    AddTracksScreen(
                        playlistId = route.playlistId,
                        onNavigateBack = { navController.popBackStack() },
                    )
                }
            }
            composable<PlaylistImportRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<PlaylistImportRoute>()
                NavScreen(modifier) {
                    PlaylistImportScreen(
                        sourceUri = route.sourceUri,
                        onNavigateBack = { navController.popBackStack() },
                        onOpenPlaylist = { playlistId ->
                            navController.popBackStack()
                            navController.navigate(PlaylistDetailRoute(playlistId))
                        },
                    )
                }
            }
        }

        navigation<SettingsGraphRoute>(startDestination = SettingsRoute) {
            composable<SettingsRoute> {
                NavScreen(modifier) {
                    SettingsScreen(
                        onNavigateToAppearance = { navController.navigate(AppearanceSettingsRoute) },
                        onNavigateToPlayback = { navController.navigate(PlaybackSettingsRoute) },
                        onNavigateToLibrary = { navController.navigate(LibrarySettingsRoute) },
                        onNavigateToBluetooth = { navController.navigate(BluetoothSettingsRoute) },
                        onNavigateToNotifications = { navController.navigate(NotificationsSettingsRoute) },
                        onNavigateToIntegrations = { navController.navigate(IntegrationsSettingsRoute) },
                        onNavigateToPerformance = { navController.navigate(PerformanceSettingsRoute) },
                        onNavigateToPrivacy = { navController.navigate(PrivacySettingsRoute) },
                        onNavigateToAccessibility = { navController.navigate(AccessibilitySettingsRoute) },
                        onNavigateToBehavior = { navController.navigate(BehaviorSettingsRoute) },
                        onOpenAdvancedSettings = { navController.navigate(AdvancedSettingsRoute) },
                        onNavigateToAbout = { navController.navigate(AboutRoute) },
                    )
                }
            }
            composable<AppearanceSettingsRoute> {
                NavScreen(modifier) {
                    AppearanceSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToHomeScreen = { navController.navigate(HomeScreenSettingsRoute) },
                    )
                }
            }
            composable<HomeScreenSettingsRoute> {
                NavScreen(modifier) {
                    HomeScreenSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<PlaybackSettingsRoute> {
                NavScreen(modifier) {
                    PlaybackSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<LibrarySettingsRoute> {
                NavScreen(modifier) {
                    LibrarySettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenHiddenTracks = { navController.navigate(HiddenTracksRoute) },
                        onOpenDuplicates = { navController.navigate(DuplicatesRoute) },
                    )
                }
            }
            composable<DuplicatesRoute> {
                NavScreen(modifier) {
                    DuplicatesScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<HiddenTracksRoute> {
                NavScreen(modifier) {
                    HiddenTracksScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<BluetoothSettingsRoute> {
                NavScreen(modifier) {
                    BluetoothSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenEqualizer = { address -> navController.navigate(EqualizerRoute(address)) },
                        onOpenInputMonitor = { navController.navigate(InputMonitorRoute) },
                    )
                }
            }
            composable<InputMonitorRoute> {
                NavScreen(modifier) {
                    InputMonitorScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<EqualizerRoute> {
                NavScreen(modifier) {
                    EqualizerScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<NotificationsSettingsRoute> {
                NavScreen(modifier) {
                    NotificationsSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<IntegrationsSettingsRoute> {
                NavScreen(modifier) {
                    IntegrationsSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<PerformanceSettingsRoute> {
                NavScreen(modifier) {
                    PerformanceSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<PrivacySettingsRoute> {
                NavScreen(modifier) {
                    PrivacySettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToPrivacyPolicy = { navController.navigate(PrivacyPolicyRoute) },
                    )
                }
            }
            composable<AccessibilitySettingsRoute> {
                NavScreen(modifier) {
                    AccessibilitySettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<BehaviorSettingsRoute> {
                NavScreen(modifier) {
                    BehaviorSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<AdvancedSettingsRoute> {
                NavScreen(modifier) {
                    AdvancedSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToErrorLogs = { navController.navigate(ErrorLogsRoute) },
                    )
                }
            }
            composable<ErrorLogsRoute> {
                NavScreen(modifier) {
                    ErrorLogsScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<AboutRoute> {
                NavScreen(modifier) {
                    AboutScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToLicenses = { navController.navigate(LicensesRoute) },
                        onNavigateToPrivacyPolicy = { navController.navigate(PrivacyPolicyRoute) },
                    )
                }
            }
            composable<LicensesRoute> {
                NavScreen(modifier) {
                    LicensesScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
            composable<PrivacyPolicyRoute> {
                NavScreen(modifier) {
                    PrivacyPolicyScreen(onNavigateBack = { navController.popBackStack() })
                }
            }
        }

        // Overlay screens go edge-to-edge. Leaving the editor returns to the player's lyrics panel.
        composable<LyricsRoute> {
            NavScreen {
                LyricsScreen(
                    onNavigateBack = {
                        navController.popBackStack()
                        PlayerRequests.request(PlayerRequest.LYRICS)
                    },
                )
            }
        }
    }
}

package dev.loklifay.kitsu.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackException
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.domain.model.KeepScreenOnCondition
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackSourceType
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.PlaybackEvent
import dev.loklifay.kitsu.ui.components.common.KitsuToastHost
import dev.loklifay.kitsu.ui.components.common.ToastAction
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.rememberHideWithUndo
import dev.loklifay.kitsu.ui.components.miniplayer.MiniPlayer
import dev.loklifay.kitsu.ui.components.miniplayer.parseMiniPlayerButtons
import dev.loklifay.kitsu.ui.components.navigation.DrawerTool
import dev.loklifay.kitsu.ui.components.navigation.FloatingMenuButton
import dev.loklifay.kitsu.ui.components.navigation.FloatingNavBar
import dev.loklifay.kitsu.ui.components.navigation.FloatingNavRail
import dev.loklifay.kitsu.ui.components.navigation.KitsuDrawerSheet
import dev.loklifay.kitsu.ui.components.navigation.NavTabHighlight
import dev.loklifay.kitsu.ui.components.navigation.NavigationDrawerShell
import dev.loklifay.kitsu.ui.navigation.AboutRoute
import dev.loklifay.kitsu.ui.navigation.AlbumDetailRoute
import dev.loklifay.kitsu.ui.navigation.AlbumsGraphRoute
import dev.loklifay.kitsu.ui.navigation.ArtistDetailRoute
import dev.loklifay.kitsu.ui.navigation.ComposerDetailRoute
import dev.loklifay.kitsu.ui.navigation.EqualizerRoute
import dev.loklifay.kitsu.ui.navigation.ErrorLogsRoute
import dev.loklifay.kitsu.ui.navigation.FolderDetailRoute
import dev.loklifay.kitsu.ui.navigation.GenreDetailRoute
import dev.loklifay.kitsu.ui.navigation.KitsuNavGraph
import dev.loklifay.kitsu.ui.navigation.LibraryGraphRoute
import dev.loklifay.kitsu.ui.navigation.LyricsRoute
import dev.loklifay.kitsu.ui.navigation.PlayerRequest
import dev.loklifay.kitsu.ui.navigation.PlayerRequests
import dev.loklifay.kitsu.ui.navigation.PlaylistDetailRoute
import dev.loklifay.kitsu.ui.navigation.PlaylistsGraphRoute
import dev.loklifay.kitsu.ui.navigation.RadioRoute
import dev.loklifay.kitsu.ui.navigation.ScrollToTrackRequest
import dev.loklifay.kitsu.ui.navigation.SearchQueryRequest
import dev.loklifay.kitsu.ui.navigation.SearchRoute
import dev.loklifay.kitsu.ui.navigation.ShortcutNavigation
import dev.loklifay.kitsu.ui.navigation.SmartPlaylistRoute
import dev.loklifay.kitsu.ui.navigation.StatisticsRoute
import dev.loklifay.kitsu.ui.navigation.SystemPlaylistRoute
import dev.loklifay.kitsu.ui.navigation.TabReselection
import dev.loklifay.kitsu.ui.navigation.TagEditorRoute
import dev.loklifay.kitsu.ui.navigation.getOrderedNavItems
import dev.loklifay.kitsu.ui.navigation.mainGraphRoutes
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.player.PlayerScreen
import dev.loklifay.kitsu.ui.theme.LocalAnimationsLevel
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.ActiveOutputViewModel
import dev.loklifay.kitsu.ui.viewmodels.CastViewModel
import dev.loklifay.kitsu.ui.viewmodels.LoudnessViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The albums screen has four or five tabs; this selects the last one. */
private const val LAST_ALBUMS_PAGE = Int.MAX_VALUE
private const val TAG = "KitsuApp"
private const val MILLIS_PER_SECOND = 1_000L

/** How long a cold start waits for the restored queue before dropping "open the player" / autoplay. */
private const val STARTUP_QUEUE_WAIT_MS = 5_000L
private val TAB_SWIPE_THRESHOLD = 72.dp

// Size and slide share these springs so the panel's top edge stays on the measured edge, overshoot included.
private const val OVERLAY_ENTER_DAMPING = Spring.DampingRatioLowBouncy
private const val OVERLAY_ENTER_STIFFNESS = Spring.StiffnessMediumLow
private const val OVERLAY_EXIT_STIFFNESS = Spring.StiffnessMedium

/** The gap between the two floating surfaces; the "overlay" position removes it. */
private val MINI_PLAYER_NAV_OVERLAP = 12.dp

/** Reports [amount] less height than measured, so the next sibling in a column moves up. */
private fun Modifier.overlapNext(amount: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overlap = amount.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - overlap) { placeable.place(0, 0) }
}

/** Expands with the slide, so [LocalBottomOverlayPadding] grows with the panel. */
private fun overlayEnter(motion: MotionLevel): EnterTransition = motion.enter(
    expandVertically(
        expandFrom = Alignment.Bottom,
        animationSpec = spring(dampingRatio = OVERLAY_ENTER_DAMPING, stiffness = OVERLAY_ENTER_STIFFNESS),
    ) + slideInVertically(
        initialOffsetY = { it },
        animationSpec = spring(dampingRatio = OVERLAY_ENTER_DAMPING, stiffness = OVERLAY_ENTER_STIFFNESS),
    ) + fadeIn(),
)

private fun overlayExit(motion: MotionLevel): ExitTransition = motion.exit(
    shrinkVertically(
        shrinkTowards = Alignment.Bottom,
        animationSpec = spring(stiffness = OVERLAY_EXIT_STIFFNESS),
    ) + slideOutVertically(
        targetOffsetY = { it },
        animationSpec = spring(stiffness = OVERLAY_EXIT_STIFFNESS),
    ) + fadeOut(),
)

/** The rail's counterpart of [overlayEnter]: the measured width the content pads for grows with it. */
private fun railEnter(motion: MotionLevel): EnterTransition = motion.enter(
    expandHorizontally(
        expandFrom = Alignment.Start,
        animationSpec = spring(dampingRatio = OVERLAY_ENTER_DAMPING, stiffness = OVERLAY_ENTER_STIFFNESS),
    ) + slideInHorizontally(
        initialOffsetX = { -it },
        animationSpec = spring(dampingRatio = OVERLAY_ENTER_DAMPING, stiffness = OVERLAY_ENTER_STIFFNESS),
    ) + fadeIn(),
)

private fun railExit(motion: MotionLevel): ExitTransition = motion.exit(
    shrinkHorizontally(
        shrinkTowards = Alignment.Start,
        animationSpec = spring(stiffness = OVERLAY_EXIT_STIFFNESS),
    ) + slideOutHorizontally(
        targetOffsetX = { -it },
        animationSpec = spring(stiffness = OVERLAY_EXIT_STIFFNESS),
    ) + fadeOut(),
)

@Composable
fun KitsuApp(
    modifier: Modifier = Modifier,
    /** Picture-in-picture has to be armed before the user leaves the app. */
    onPlayerExpandedChange: (Boolean) -> Unit = {},
    /** The PiP window draws its own content over this tree. */
    inPictureInPicture: Boolean = false,
    castViewModel: CastViewModel = hiltViewModel(),
    activeOutputViewModel: ActiveOutputViewModel = hiltViewModel(),
    loudnessViewModel: LoudnessViewModel = hiltViewModel(),
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val playerViewModel: PlayerViewModel = sharedPlayerViewModel()
    val playbackState by playerViewModel.uiState.collectAsStateWithLifecycle()
    // Not read in this scope: MiniPlayer takes it as a lambda, keeping position ticks out of the shell.
    val positionMsState = playerViewModel.positionMs.collectAsStateWithLifecycle()
    val artworkColors by playerViewModel.artworkColors.collectAsStateWithLifecycle()
    val playbackSource by playerViewModel.playbackSource.collectAsStateWithLifecycle()

    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val castingDevice by castViewModel.castingDevice.collectAsStateWithLifecycle()
    val activeOutput by activeOutputViewModel.output.collectAsStateWithLifecycle()
    val appearancePrefs by settingsViewModel.appearancePreferences.collectAsStateWithLifecycle()
    val behaviorPrefs by settingsViewModel.behaviorPreferences.collectAsStateWithLifecycle()
    val motion = currentMotion()

    // Saveable: a theme switch recreates the activity.
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    // Held here so the editing route can hand back to the player's lyrics panel.
    var lyricsOpen by rememberSaveable { mutableStateOf(false) }

    val playerReveal = rememberPlayerReveal(playerExpanded)
    val coverMorph = remember(playerReveal) { CoverMorph(playerReveal) }
    val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
    // A drag spans the mini-player's top edge to the top of the screen. Written on layout, read in gesture callbacks.
    val miniPlayerTopPx = remember { mutableFloatStateOf(0f) }
    fun revealTravelPx() = miniPlayerTopPx.floatValue.takeIf { it > 0f } ?: windowHeightPx

    val reportExpanded by rememberUpdatedState(onPlayerExpandedChange)
    LaunchedEffect(playerExpanded) { reportExpanded(playerExpanded) }

    // Without a queue (service killed, last track deleted) the open player would show only placeholders.
    val hasTrack = playbackState.currentTrack != null
    LaunchedEffect(hasTrack) {
        if (!hasTrack) playerExpanded = false
    }

    val toastContext = LocalContext.current
    val resources = LocalResources.current
    val hideWithUndo = rememberHideWithUndo(playerViewModel::hideTrack, playerViewModel::unhideTrack)
    LaunchedEffect(playerViewModel) {
        playerViewModel.playbackEvents.collect { event ->
            val message = when (event) {
                is PlaybackEvent.TrackUnavailable -> resources.getString(
                    R.string.playback_error_track_unavailable,
                    event.track.title,
                )

                PlaybackEvent.PlayerUnavailable -> resources.getString(
                    R.string.playback_error_player_not_ready,
                )

                PlaybackEvent.ServiceUnavailable -> resources.getString(
                    R.string.playback_error_service_unavailable,
                )

                is PlaybackEvent.PlayerError -> toastContext.playerErrorMessage(event)

                is PlaybackEvent.CastFormatUnsupported -> toastContext.resources.getQuantityString(
                    R.plurals.cast_format_unsupported,
                    event.count,
                    event.count,
                )
            }
            // Not a failure: the queue holds formats the receiver cannot decode.
            val type = if (event is PlaybackEvent.CastFormatUnsupported) ToastType.WARNING else ToastType.ERROR
            val action = when (event) {
                is PlaybackEvent.TrackUnavailable -> event.track.id.takeIf { it > 0 }?.let { trackId ->
                    ToastAction(
                        icon = Lucide.drawable.lucide_ic_eye_off,
                        contentDescription = resources.getString(R.string.action_hide),
                    ) { hideWithUndo(trackId) }
                }

                is PlaybackEvent.PlayerError -> ToastAction(
                    icon = Lucide.drawable.lucide_ic_scroll_text,
                    contentDescription = resources.getString(R.string.toast_open_log),
                ) { navController.navigate(ErrorLogsRoute) }

                else -> null
            }
            ToastManager.show(message = message, type = type, action = action)
        }
    }

    LaunchedEffect(loudnessViewModel) {
        loudnessViewModel.completedPasses.collect { measured ->
            if (measured > 0) {
                ToastManager.show(
                    toastContext.resources.getQuantityString(R.plurals.loudness_analysis_finished, measured, measured),
                    ToastType.INFO,
                )
            }
        }
    }

    LaunchedEffect(loudnessViewModel) {
        loudnessViewModel.completedTagWrites.collect { written ->
            if (written > 0) {
                ToastManager.show(
                    toastContext.resources.getQuantityString(R.plurals.loudness_tags_finished, written, written),
                    ToastType.SUCCESS,
                )
            }
        }
    }

    // A shortcut request can arrive before the graph exists, so it is replayed.
    LaunchedEffect(navController) {
        ShortcutNavigation.requests.collect { target ->
            navController.navigate(
                if (target.isSmart) SmartPlaylistRoute(target.playlistId) else PlaylistDetailRoute(target.playlistId),
            )
            ShortcutNavigation.consume()
        }
    }

    val keepScreenOnConditions = remember(behaviorPrefs.keepScreenOn) {
        KeepScreenOnCondition.decode(behaviorPrefs.keepScreenOn)
    }
    val keepsScreenOn = keepScreenOnConditions.any { condition ->
        when (condition) {
            KeepScreenOnCondition.PLAYER_OPEN -> playerExpanded

            KeepScreenOnCondition.PLAYING -> playbackState.isPlaying

            KeepScreenOnCondition.LYRICS_OPEN ->
                (playerExpanded && lyricsOpen) || currentDestination?.hasRoute(LyricsRoute::class) == true
        }
    }
    if (keepsScreenOn) KeepScreenOn()

    var queueRequested by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        PlayerRequests.requests.collect { request ->
            if (playbackState.currentTrack != null) {
                playerExpanded = true
                queueRequested = request == PlayerRequest.QUEUE
                if (request == PlayerRequest.LYRICS) lyricsOpen = true
            }
            PlayerRequests.consume()
        }
    }

    var startupHandled by rememberSaveable { mutableStateOf(false) }

    val navItems = remember(appearancePrefs.navTabOrder) {
        getOrderedNavItems(appearancePrefs.navTabOrder)
    }

    // Keyed to the reveal, not playerExpanded: the mini-player's cover, where the flight starts, must not move early.
    val onMainTab = currentDestination?.let { dest -> mainGraphRoutes.any { dest.hasRoute(it) } } ?: true
    val showBottomBar by remember(onMainTab) {
        derivedStateOf { !playerReveal.isFullyOpen && onMainTab }
    }

    val behindPlayer = playerReveal.isVisible

    val showMiniPlayer by remember(onMainTab, hasTrack) {
        derivedStateOf { !playerReveal.isFullyOpen && hasTrack && onMainTab }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun releaseReveal(upwardVelocityPx: Float) {
        val velocity = upwardVelocityPx / revealTravelPx()
        val open = revealSettlesOpen(playerReveal.fraction, velocity, wasOpen = playerExpanded)
        if (open != playerExpanded) {
            playerReveal.carryVelocity(velocity)
            playerExpanded = open
        } else {
            scope.launch { playerReveal.settleBack(open, velocity) }
        }
    }
    val useDrawer = appearancePrefs.navigationType == "drawer"
    // A wide window is short: the tabs move to the side rail, or the drawer stays open beside the content.
    val useRail = LocalWideLayout.current && !useDrawer
    val permanentDrawer = LocalWideLayout.current && useDrawer

    var horizontalSwipe by remember { mutableFloatStateOf(0f) }
    var albumsInitialPage by remember { mutableIntStateOf(0) }
    val currentTabIndex by remember(currentDestination) {
        derivedStateOf {
            navItems.indexOfFirst { item ->
                currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
            }.coerceAtLeast(0)
        }
    }

    val navigateToItem: (Any) -> Unit = { route ->
        val albumsIdx = navItems.indexOfFirst { it.id == "albums" }
        val targetIdx = navItems.indexOfFirst { it.route == route }
        if (targetIdx == albumsIdx) {
            albumsInitialPage = if (currentTabIndex < albumsIdx) 0 else LAST_ALBUMS_PAGE
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // A tap on the open tab pops to its first screen; on that screen it requests a scroll to the top.
    val onTabTap: (Any) -> Unit = { route ->
        val tapped = navItems.firstOrNull { it.route == route }
        val sameTab = tapped != null && currentDestination?.hierarchy?.any { it.hasRoute(tapped.route::class) } == true
        when {
            tapped == null || !sameTab -> navigateToItem(route)
            currentDestination.hasRoute(tapped.rootRoute::class) -> TabReselection.reselect(tapped.id)
            else -> navController.popBackStack(tapped.rootRoute, inclusive = false)
        }
    }

    fun openTool(tool: DrawerTool) {
        val route: Any = when (tool) {
            DrawerTool.SEARCH -> SearchRoute
            DrawerTool.STATISTICS -> StatisticsRoute
            DrawerTool.RADIO -> RadioRoute
            DrawerTool.EQUALIZER -> EqualizerRoute()
        }
        navController.navigate(route) { launchSingleTop = true }
    }

    fun stepTab(delta: Int) {
        val target = (currentTabIndex + delta).coerceIn(0, navItems.size - 1)
        if (target != currentTabIndex) navigateToItem(navItems[target].route)
    }

    // Waits for the startup screen: the first frame reports tab 0 and would overwrite the stored "last used" screen.
    LaunchedEffect(currentTabIndex, navItems, startupHandled) {
        if (startupHandled && currentTabIndex < navItems.size) {
            val currentTabId = navItems[currentTabIndex].id
            settingsViewModel.updatePreference(PreferenceKeys.LAST_USED_SCREEN, currentTabId)
        }
    }

    // A startup screen whose tab was hidden falls back to the first visible one.
    // Read from the store: the two preference flows land on different frames.
    LaunchedEffect(navItems, behaviorPrefs.startupScreen, startupHandled) {
        if (!startupHandled) return@LaunchedEffect
        val startupScreen = settingsViewModel.storedBehaviorPreferences().startupScreen
        if (startupScreen == "player" || startupScreen == "last_used") return@LaunchedEffect
        val storedTabs = getOrderedNavItems(settingsViewModel.storedAppearancePreferences().navTabOrder)
        if (storedTabs.none { it.id == startupScreen }) {
            settingsViewModel.updatePreference(PreferenceKeys.STARTUP_SCREEN, storedTabs.firstOrNull()?.id ?: "home")
        }
    }

    // Once per process. The collected preferences are defaults on the first frame and the queue is restored later.
    LaunchedEffect(Unit) {
        if (startupHandled) return@LaunchedEffect
        val behavior = settingsViewModel.storedBehaviorPreferences()
        val tabs = getOrderedNavItems(settingsViewModel.storedAppearancePreferences().navTabOrder)
        val resolvedId = when (behavior.startupScreen) {
            "last_used" -> settingsViewModel.readLastUsedScreen()
            "player" -> null
            else -> behavior.startupScreen
        }
        if (resolvedId != null && resolvedId != tabs.firstOrNull()?.id) {
            tabs.find { it.id == resolvedId }?.let { navigateToItem(it.route) }
        }
        startupHandled = true

        val wantsTrack = behavior.startupScreen == "player" || behavior.autoPlayOnStartup
        if (!wantsTrack) return@LaunchedEffect
        withTimeoutOrNull(STARTUP_QUEUE_WAIT_MS) {
            snapshotFlow { playbackState.currentTrack }.first { it != null }
        } ?: return@LaunchedEffect
        if (behavior.startupScreen == "player") playerExpanded = true
        if (behavior.autoPlayOnStartup) {
            autoPlayAfter(behavior.startupDelay * MILLIS_PER_SECOND, playerViewModel.uiState, playerViewModel::play)
        }
    }

    val closeDrawer = { scope.launch { drawerState.close() } }
    NavigationDrawerShell(
        enabled = useDrawer,
        permanent = permanentDrawer,
        drawerState = drawerState,
        sheet = {
            KitsuDrawerSheet(
                navItems = navItems,
                isSelected = { item -> currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) } == true },
                nowPlayingTitle = playbackState.currentTrack?.title,
                onTab = { item ->
                    onTabTap(item.route)
                    closeDrawer()
                },
                onNowPlaying = {
                    playerExpanded = true
                    closeDrawer()
                },
                onTool = { tool ->
                    openTool(tool)
                    closeDrawer()
                },
                onAbout = {
                    navController.navigate(AboutRoute) { launchSingleTop = true }
                    closeDrawer()
                },
            )
        },
    ) {
        // The expanded player is an overlay outside the NavHost and needs these locals too.
        CompositionLocalProvider(
            LocalTrackCoverSize provides appearancePrefs.coverSizeInList.dp,
            LocalPlayingTrackAccent provides playingTrackAccent(
                enabled = appearancePrefs.highlightPlayingTrack,
                artworkColors = artworkColors,
                appAccent = MaterialTheme.colorScheme.primary,
                background = MaterialTheme.colorScheme.background,
            ),
        ) {
            Box(modifier = modifier.fillMaxSize()) {
                val albumsTabIndex = navItems.indexOfFirst { it.id == "albums" }
                // In drawer mode the horizontal drag belongs to the drawer; this pointerInput would consume it.
                val enableSwipe = !useDrawer && currentTabIndex != albumsTabIndex

                // Height of the floating stack; minus the Scaffold's own inset it is how far the stack covers content.
                var overlayHeightPx by remember { mutableIntStateOf(0) }
                // Zero when the rail is off screen; keyed to useRail because a removed node reports no last size.
                var railWidthPx by remember(useRail) { mutableIntStateOf(0) }
                val density = LocalDensity.current
                val layoutDirection = LocalLayoutDirection.current
                val railWidth = with(density) { railWidthPx.toDp() }

                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .hiddenUnderOpenPlayer(playerReveal)
                        .then(
                            if (enableSwipe) {
                                Modifier.pointerInput(currentTabIndex) {
                                    detectHorizontalDragGestures(
                                        onDragEnd = {
                                            val threshold = TAB_SWIPE_THRESHOLD.toPx()
                                            when {
                                                horizontalSwipe < -threshold -> stepTab(1)
                                                horizontalSwipe > threshold -> stepTab(-1)
                                            }
                                            horizontalSwipe = 0f
                                        },
                                        onDragCancel = { horizontalSwipe = 0f },
                                        onHorizontalDrag = { _, delta -> horizontalSwipe += delta },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        ),
                ) { innerPadding ->
                    val overlayPadding = with(density) { overlayHeightPx.toDp() } -
                        innerPadding.calculateBottomPadding()
                    val railPadding = (railWidth - innerPadding.calculateStartPadding(layoutDirection))
                        .coerceAtLeast(0.dp)

                    // Under a fully open player the endless decorative motion (previews, on-air bars) is stopped.
                    CompositionLocalProvider(
                        LocalBottomOverlayPadding provides overlayPadding.coerceAtLeast(0.dp),
                        LocalAnimationsLevel provides
                            if (playerReveal.isFullyOpen) MotionLevel.OFF.key else LocalAnimationsLevel.current,
                    ) {
                        KitsuNavGraph(
                            navController = navController,
                            // Keeps the detail screens' own Scaffolds from applying the system bars a second time.
                            modifier = Modifier
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                                .padding(start = railPadding),
                            albumsInitialPage = albumsInitialPage,
                            onSwipeToPrevCategory = { stepTab(-1) },
                            onSwipeToNextCategory = { stepTab(1) },
                            tabs = navItems,
                        )
                    }
                }

                if (useRail) {
                    AnimatedVisibility(
                        visible = showBottomBar,
                        enter = if (behindPlayer) EnterTransition.None else railEnter(motion),
                        exit = railExit(motion),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .onSizeChanged { railWidthPx = it.width },
                    ) {
                        FloatingNavRail(
                            navItems = navItems,
                            selectedIndex = currentTabIndex,
                            onItemSelect = onTabTap,
                            showLabels = appearancePrefs.showNavLabels,
                            highlight = NavTabHighlight.fromKey(appearancePrefs.navTabHighlight),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = railWidth)
                        // With the tabs at the side, only this keeps the mini-player off the gesture or 3-button bar.
                        .then(
                            if (useRail) {
                                Modifier.windowInsetsPadding(
                                    WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.End),
                                )
                            } else {
                                Modifier
                            },
                        )
                        // Ignored while expanded, so the screens behind do not re-clamp their scroll position.
                        .onSizeChanged { if (!playerExpanded) overlayHeightPx = it.height },
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
                ) {
                    // In the "overlay" position the mini-player sits on the navigation bar; its gap goes to the lists.
                    AnimatedVisibility(
                        visible = showMiniPlayer,
                        enter = if (behindPlayer) EnterTransition.None else overlayEnter(motion),
                        exit = overlayExit(motion),
                        modifier = Modifier
                            .zIndex(1f)
                            .miniPlayerRevealFade(playerReveal)
                            .onGloballyPositioned { miniPlayerTopPx.floatValue = it.boundsInRoot().top }
                            .overlapNext(
                                if (appearancePrefs.miniPlayerPosition == "overlay") MINI_PLAYER_NAV_OVERLAP else 0.dp,
                            ),
                    ) {
                        MiniPlayer(
                            playbackState = playbackState,
                            positionMs = { positionMsState.value },
                            artworkColors = artworkColors,
                            onExpandClick = { playerExpanded = true },
                            onPlayPause = playerViewModel::playPause,
                            onNext = playerViewModel::seekToNext,
                            onPrevious = playerViewModel::seekToPrevious,
                            style = appearancePrefs.miniPlayerStyle,
                            classicalTitles = appearancePrefs.classicalTitles,
                            castingDevice = castingDevice,
                            outputMode = activeOutput.policy.mode,
                            visualizerSensitivity = appearancePrefs.visualizerSensitivity,
                            onDismiss = { playerViewModel.dismissPlayback() },
                            buttons = parseMiniPlayerButtons(
                                appearancePrefs.miniPlayerButtons,
                                appearancePrefs.miniPlayerStyle,
                            ),
                            onToggleFavorite = playerViewModel::toggleFavorite,
                            onLongPress = {
                                ScrollToTrackRequest.request(playbackState.currentTrack?.id)
                                navigateToPlayingTrack(navController, playbackSource, playbackState.currentTrack)
                            },
                            artworkModifier = coverMorph::sourceModifier,
                            onExpandDrag = { upwardPx ->
                                scope.launch { playerReveal.drag(upwardPx / revealTravelPx()) }
                            },
                            onExpandRelease = ::releaseReveal,
                        )
                    }

                    // Drawer mode has no bottom bar; a floating menu button opens it unless it is permanently open.
                    if (useDrawer && !permanentDrawer) {
                        AnimatedVisibility(
                            visible = showBottomBar,
                            enter = if (behindPlayer) EnterTransition.None else overlayEnter(motion),
                            exit = overlayExit(motion),
                        ) {
                            FloatingMenuButton(onClick = { scope.launch { drawerState.open() } })
                        }
                    }

                    if (!useDrawer && !useRail) {
                        AnimatedVisibility(
                            visible = showBottomBar,
                            enter = if (behindPlayer) EnterTransition.None else overlayEnter(motion),
                            exit = overlayExit(motion),
                        ) {
                            FloatingNavBar(
                                navItems = navItems,
                                selectedIndex = currentTabIndex,
                                onItemSelect = onTabTap,
                                showLabels = appearancePrefs.showNavLabels,
                                highlight = NavTabHighlight.fromKey(appearancePrefs.navTabHighlight),
                            )
                        }
                    }
                }

                val playerNavigation = remember(navController) {
                    fun openUnderAlbums(detail: Any) {
                        playerExpanded = false
                        navController.openUnderTab(AlbumsGraphRoute, detail)
                    }
                    TrackNavigation(
                        toArtist = { openUnderAlbums(ArtistDetailRoute(it)) },
                        toAlbum = { openUnderAlbums(AlbumDetailRoute(it)) },
                        toFolder = { openUnderAlbums(FolderDetailRoute(it)) },
                        toTagEditor = { trackId ->
                            playerExpanded = false
                            navController.navigate(TagEditorRoute(trackId)) { launchSingleTop = true }
                        },
                        toGenre = { openUnderAlbums(GenreDetailRoute(it)) },
                        toComposer = { openUnderAlbums(ComposerDetailRoute(it)) },
                    )
                }
                if (playerReveal.isVisible) {
                    Box(modifier = Modifier.fillMaxSize().playerRevealScrim(playerReveal))
                    Box(modifier = Modifier.fillMaxSize().playerRevealLayer(playerReveal)) {
                        PlayerScreen(
                            coverMorph = coverMorph,
                            obscured = inPictureInPicture,
                            queueRequested = queueRequested,
                            onQueueOpen = { queueRequested = false },
                            onDismissDrag = { downPx ->
                                scope.launch { playerReveal.drag(1f - downPx / revealTravelPx()) }
                            },
                            onDismissRelease = { downVelocityPx -> releaseReveal(-downVelocityPx) },
                            onNavigateBack = { playerExpanded = false },
                            lyricsOpen = lyricsOpen,
                            onLyricsOpenChange = { lyricsOpen = it },
                            onEditLyrics = {
                                playerExpanded = false
                                navController.navigate(LyricsRoute) { launchSingleTop = true }
                            },
                            onNavigateToSource = {
                                playerExpanded = false
                                ScrollToTrackRequest.request(playbackState.currentTrack?.id)
                                navigateToPlaybackSource(navController, playbackSource)
                            },
                            onNavigateToList = { source ->
                                playerExpanded = false
                                navigateToPlaybackSource(navController, source)
                            },
                            navigation = playerNavigation,
                            onNavigateToEqualizer = {
                                playerExpanded = false
                                navController.navigate(EqualizerRoute()) { launchSingleTop = true }
                            },
                        )
                    }
                }

                CoverFlight(morph = coverMorph, artworkUri = playbackState.currentTrack?.artworkUri)

                // Toasts sit above everything, including the expanded player.
                KitsuToastHost()
            }
        }
    }
}

/**
 * Opens the list the current queue was started from (folder, album, artist, genre, composer, playlist, ...).
 */
private fun navigateToPlaybackSource(navController: NavHostController, source: PlaybackSource) {
    // A source whose target is gone (deleted playlist, rescanned folder) falls back to the library.
    val resolved = if (source.hasTarget) source else PlaybackSource.Library

    when (resolved.type) {
        PlaybackSourceType.LIBRARY -> navController.openUnderTab(LibraryGraphRoute, detail = null, restoreTab = true)

        PlaybackSourceType.FOLDER -> navController.openUnderTab(AlbumsGraphRoute, FolderDetailRoute(resolved.id))

        PlaybackSourceType.ALBUM -> navController.openUnderTab(AlbumsGraphRoute, AlbumDetailRoute(resolved.id))

        PlaybackSourceType.ARTIST -> navController.openUnderTab(AlbumsGraphRoute, ArtistDetailRoute(resolved.id))

        PlaybackSourceType.GENRE -> navController.openUnderTab(AlbumsGraphRoute, GenreDetailRoute(resolved.key))

        PlaybackSourceType.COMPOSER ->
            navController.openUnderTab(AlbumsGraphRoute, ComposerDetailRoute(resolved.key))

        PlaybackSourceType.PLAYLIST ->
            navController.openUnderTab(PlaylistsGraphRoute, PlaylistDetailRoute(resolved.id))

        PlaybackSourceType.SMART_PLAYLIST ->
            navController.openUnderTab(PlaylistsGraphRoute, SmartPlaylistRoute(resolved.id))

        PlaybackSourceType.SYSTEM_PLAYLIST ->
            navController.openUnderTab(PlaylistsGraphRoute, SystemPlaylistRoute(resolved.key))

        PlaybackSourceType.SEARCH -> {
            SearchQueryRequest.request(SearchQueryRequest.Target.SEARCH, resolved.key)
            navController.navigate(SearchRoute) { launchSingleTop = true }
        }

        PlaybackSourceType.LIBRARY_FILTER -> {
            SearchQueryRequest.request(SearchQueryRequest.Target.LIBRARY, resolved.key)
            navController.openUnderTab(LibraryGraphRoute, detail = null, restoreTab = true)
        }
    }
}

/**
 * Opens the playing track's folder or album while it still belongs to that source, otherwise the library.
 * A playlist, Home row or search result is not where a track lives.
 */
private fun navigateToPlayingTrack(navController: NavHostController, source: PlaybackSource, track: Track?) {
    val home = when (source.type) {
        PlaybackSourceType.FOLDER -> FolderDetailRoute(source.id).takeIf { track?.folderId == source.id }
        PlaybackSourceType.ALBUM -> AlbumDetailRoute(source.id).takeIf { track?.albumId == source.id }
        else -> null
    }
    if (home != null && source.hasTarget) {
        navController.openUnderTab(AlbumsGraphRoute, home)
    } else {
        navController.openUnderTab(LibraryGraphRoute, detail = null, restoreTab = true)
    }
}

/** Switches to [tab] with a fresh stack and opens [detail] on top; detail routes live under a tab. */
private fun NavHostController.openUnderTab(tab: Any, detail: Any?, restoreTab: Boolean = false) {
    navigate(tab) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = restoreTab
    }
    detail?.let { navigate(it) }
}

/**
 * Media3's "Source error" is uninformative, so two codes get their own message:
 * 3003 is a container with no extractor, 4005 a codec no decoder on this device implements.
 */
private fun Context.playerErrorMessage(event: PlaybackEvent.PlayerError): String {
    KitsuLog.w(TAG, "Playback error ${event.errorCode} on ${event.track?.filePath}: ${event.message}")
    val format = event.track?.filePath?.substringAfterLast('.', "")?.uppercase().orEmpty()
    return when {
        format.isNotEmpty() && event.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
            getString(R.string.playback_error_format_unsupported, format)

        format.isNotEmpty() && event.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            getString(R.string.playback_error_codec_unsupported, format)

        else -> getString(R.string.playback_error_generic)
    }
}

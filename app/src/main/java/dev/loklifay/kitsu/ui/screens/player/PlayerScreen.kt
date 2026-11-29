package dev.loklifay.kitsu.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.domain.model.classicalTitle
import dev.loklifay.kitsu.domain.model.isLibraryTrack
import dev.loklifay.kitsu.domain.model.lineTitle
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.service.SleepTimerState
import dev.loklifay.kitsu.ui.CoverMorph
import dev.loklifay.kitsu.ui.DarkBackdropSystemBars
import dev.loklifay.kitsu.ui.LocalTrackDeleter
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.QuickActionTile
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberArtistNavigation
import dev.loklifay.kitsu.ui.components.common.rememberHideWithUndo
import dev.loklifay.kitsu.ui.deleteNeedsInAppConfirm
import dev.loklifay.kitsu.ui.invoke
import dev.loklifay.kitsu.ui.screens.library.components.TrackContextMenu
import dev.loklifay.kitsu.ui.screens.library.components.TrackDialogState
import dev.loklifay.kitsu.ui.screens.library.components.TrackDialogs
import dev.loklifay.kitsu.ui.screens.library.components.TrackNavigation
import dev.loklifay.kitsu.ui.screens.library.components.rememberTrackActionHandler
import dev.loklifay.kitsu.ui.screens.library.components.shareTrack
import dev.loklifay.kitsu.ui.screens.lyrics.LyricsPanel
import dev.loklifay.kitsu.ui.screens.player.components.AbRepeatControls
import dev.loklifay.kitsu.ui.screens.player.components.AlbumArtDisplay
import dev.loklifay.kitsu.ui.screens.player.components.BookmarksSheet
import dev.loklifay.kitsu.ui.screens.player.components.CarouselSlots
import dev.loklifay.kitsu.ui.screens.player.components.CastButton
import dev.loklifay.kitsu.ui.screens.player.components.FullscreenArtwork
import dev.loklifay.kitsu.ui.screens.player.components.FullscreenArtworkBackground
import dev.loklifay.kitsu.ui.screens.player.components.PlaybackSpeedDialog
import dev.loklifay.kitsu.ui.screens.player.components.PlayerActionBar
import dev.loklifay.kitsu.ui.screens.player.components.PlayerBackground
import dev.loklifay.kitsu.ui.screens.player.components.PlayerBarEditorSheet
import dev.loklifay.kitsu.ui.screens.player.components.PlayerControls
import dev.loklifay.kitsu.ui.screens.player.components.PlayerProgressBar
import dev.loklifay.kitsu.ui.screens.player.components.PlayerSourceHeader
import dev.loklifay.kitsu.ui.screens.player.components.PlayerTrackInfo
import dev.loklifay.kitsu.ui.screens.player.components.SleepTimerSheet
import dev.loklifay.kitsu.ui.screens.player.components.TapSeek
import dev.loklifay.kitsu.ui.screens.player.components.TrackCarousel
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerHost
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import dev.loklifay.kitsu.ui.screens.player.components.ambientBackgroundStill
import dev.loklifay.kitsu.ui.screens.player.components.ambientBackgroundSupported
import dev.loklifay.kitsu.ui.screens.player.components.hazeStyle
import dev.loklifay.kitsu.ui.screens.player.components.icon
import dev.loklifay.kitsu.ui.screens.player.components.labelRes
import dev.loklifay.kitsu.ui.screens.player.components.pitchOfSemitones
import dev.loklifay.kitsu.ui.screens.player.components.playerAccent
import dev.loklifay.kitsu.ui.screens.player.components.progressColors
import dev.loklifay.kitsu.ui.screens.player.components.rememberBassLevel
import dev.loklifay.kitsu.ui.screens.player.components.semitonesOfPitch
import dev.loklifay.kitsu.ui.screens.player.components.speedText
import dev.loklifay.kitsu.ui.screens.player.components.trackOrigin
import dev.loklifay.kitsu.ui.screens.player.components.visualizerAccent
import dev.loklifay.kitsu.ui.screens.queue.QueueScreen
import dev.loklifay.kitsu.ui.screens.queue.QueueTrackCallbacks
import dev.loklifay.kitsu.ui.screens.trim.LocalTrackTrimmer
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.AbRepeatViewModel
import dev.loklifay.kitsu.ui.viewmodels.BookmarksViewModel
import dev.loklifay.kitsu.ui.viewmodels.CastViewModel
import dev.loklifay.kitsu.ui.viewmodels.LyricsEditorMode
import dev.loklifay.kitsu.ui.viewmodels.PlayerViewModel
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.SleepTimerSetup
import dev.loklifay.kitsu.ui.viewmodels.SleepTimerViewModel
import dev.loklifay.kitsu.ui.viewmodels.TimerBadge
import dev.loklifay.kitsu.ui.viewmodels.sharedLyricsViewModel
import dev.loklifay.kitsu.ui.viewmodels.sharedPlayerViewModel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Swipe travel, as a share of the screen width, that counts as a skip. */
private const val SWIPE_COMMIT_FRACTION = 0.28f
private const val MILLIS_PER_SECOND = 1_000L
private const val SWIPE_FLING_VELOCITY = 600f
private const val SWIPE_EDGE_RESISTANCE = 0.35f

/** Cover pull that fires a resisted swipe's action: about a third of the screen of finger travel. */
private const val SWIPE_ACTION_FRACTION = 0.12f
private const val SKIP_ANIM_MS = 260
private const val SKIP_SETTLE_TIMEOUT_MS = 1_200L
private const val RESTART_THRESHOLD_MS = 3_000L

/** Pull-up distance past which releasing leaves the queue open. */
private const val QUEUE_COMMIT_FRACTION = 0.18f
private const val QUEUE_ANIM_MS = 280

/** The speed dialog works in percent because its wheel holds integers. */
private const val PERCENT = 100f

private const val MORE_TILES_PER_ROW = 4

private val PORTRAIT_VISUALIZER_HEIGHT = 72.dp

/** Short enough for the controls to fit beside the cover in landscape. */
private val WIDE_VISUALIZER_HEIGHT = 40.dp

@Composable
fun PlayerScreen(
    onNavigateBack: () -> Unit = {},
    onEditLyrics: () -> Unit = {},
    /** Held by the shell so the route can reopen the panel. */
    lyricsOpen: Boolean = false,
    onLyricsOpenChange: (Boolean) -> Unit = {},
    onNavigateToSource: (() -> Unit)? = null,
    /** Opens a collection the queue's long list was taken from, which need not be the playing one. */
    onNavigateToList: ((PlaybackSource) -> Unit)? = null,
    navigation: TrackNavigation? = null,
    onNavigateToEqualizer: () -> Unit = {},
    coverMorph: CoverMorph? = null,
    onDismissDrag: (downPx: Float) -> Unit = {},
    onDismissRelease: (downVelocityPx: Float) -> Unit = { onNavigateBack() },
    /** Picture-in-picture: nothing of the player is drawn or kept running. */
    obscured: Boolean = false,
    queueRequested: Boolean = false,
    onQueueOpen: () -> Unit = {},
    playerViewModel: PlayerViewModel = sharedPlayerViewModel(),
    sleepTimerViewModel: SleepTimerViewModel = hiltViewModel(),
    abRepeatViewModel: AbRepeatViewModel = hiltViewModel(),
    bookmarksViewModel: BookmarksViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    castViewModel: CastViewModel = hiltViewModel(),
) {
    // Every style draws white controls on a darkened backdrop in either theme.
    DarkBackdropSystemBars()
    val context = LocalContext.current
    val resources = LocalResources.current
    val trimmer = LocalTrackTrimmer.current
    val motion = currentMotion()
    val hideWithUndo = rememberHideWithUndo(playerViewModel::hideTrack, playerViewModel::unhideTrack)
    val goToArtist = rememberArtistNavigation(
        resolve = playerViewModel::artistsOf,
        onNavigate = { artistId -> navigation?.toArtist?.invoke(artistId) },
    )
    val playbackState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val artworkColors by playerViewModel.artworkColors.collectAsStateWithLifecycle()
    // Minute-granular: the timer's own seconds are collected only inside its sheet.
    val timerBadge by sleepTimerViewModel.badge.collectAsStateWithLifecycle()
    val abRepeatState by abRepeatViewModel.state.collectAsStateWithLifecycle()
    val bookmarks by bookmarksViewModel.bookmarks.collectAsStateWithLifecycle()
    val waveformData by playerViewModel.waveformData.collectAsStateWithLifecycle()
    val appearance by settingsViewModel.appearancePreferences.collectAsStateWithLifecycle()
    val effectivePerformance by settingsViewModel.effectivePerformance.collectAsStateWithLifecycle()
    val behavior by settingsViewModel.behaviorPreferences.collectAsStateWithLifecycle()
    val playbackPrefs by settingsViewModel.playbackPreferences.collectAsStateWithLifecycle()
    val showRemaining by remember { settingsViewModel.preference(PreferenceKeys.PLAYER_SHOW_REMAINING, false) }
        .collectAsStateWithLifecycle(false)
    val playbackSource by playerViewModel.playbackSource.collectAsStateWithLifecycle()
    val playbackSourceName by playerViewModel.playbackSourceName.collectAsStateWithLifecycle()
    val keptParameterTrackIds by playerViewModel.keptParameterTrackIds.collectAsStateWithLifecycle()
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showTrackContextMenu by remember { mutableStateOf(false) }
    var showSpeedPicker by remember { mutableStateOf(false) }
    var showBarEditor by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    val speedBadge = if (playbackState.playbackSpeed == 1f) {
        null
    } else {
        "${speedText((playbackState.playbackSpeed * PERCENT).roundToInt())}×"
    }
    val timerBadgeText = when (val badge = timerBadge) {
        is TimerBadge.Minutes -> stringResource(R.string.player_timer_badge_minutes, badge.minutes)
        is TimerBadge.Tracks -> stringResource(R.string.player_timer_badge_tracks, badge.count)
        null -> null
    }
    var aodActive by remember { mutableStateOf(false) }
    // Drawn until the AOD mode has fully faded in, and again as soon as it starts fading out.
    val aodTransition = remember { MutableTransitionState(false) }
    aodTransition.targetState = aodActive
    val aodCoversPlayer = aodTransition.targetState && aodTransition.currentState && aodTransition.isIdle
    var fullscreenArtUri by remember { mutableStateOf<String?>(null) }
    // Lets the gesture detector tell a long press on the cover from one on the backdrop; written from layout,
    // read only from the gesture.
    val playerBounds = remember { mutableStateOf(Rect.Zero) }
    val artworkBounds = remember { mutableStateOf(Rect.Zero) }
    val titleBounds = remember { mutableStateOf(Rect.Zero) }
    // Origin of the full-screen artwork's flight.
    val coverBounds = remember { mutableStateOf<Rect?>(null) }
    // Written on every pointer event and read only from a coroutine, so it does not recompose.
    val lastTouchMs = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val trackDialogs = remember { TrackDialogState() }
    val trackDeleter = LocalTrackDeleter.current

    val track = playbackState.currentTrack
    val castingDevice by castViewModel.castingDevice.collectAsStateWithLifecycle()
    val accentColor = artworkColors.playerAccent()
    val appAccentColor = MaterialTheme.colorScheme.primary
    val seekColors = progressColors(appearance.progressBarColor, artworkColors, appAccentColor)
    val lyricsViewModel = sharedLyricsViewModel()

    // The app shell moves the player; this only reports the drag.
    var verticalDragOffset by remember { mutableFloatStateOf(0f) }
    val dismissDrag by rememberUpdatedState(onDismissDrag)
    val dismissRelease by rememberUpdatedState(onDismissRelease)
    val screenHeightPx = with(LocalDensity.current) {
        LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    // The player draws edge to edge and `screenHeightDp` excludes the system bars.
    val windowHeightPx = LocalWindowInfo.current.containerSize.height.toFloat()
        .takeIf { it > 0f } ?: screenHeightPx
    val queueThreshold = screenHeightPx * QUEUE_COMMIT_FRACTION

    // Read in the layout phase so the reveal does not recompose the player.
    var queueRevealPx by remember { mutableFloatStateOf(0f) }
    var queueVisible by remember { mutableStateOf(false) }
    val queueScope = rememberCoroutineScope()
    // A fully uncovered queue hides the player, which stops drawing.
    val coveredByQueue by remember(windowHeightPx) { derivedStateOf { queueRevealPx >= windowHeightPx } }

    suspend fun settleQueue(open: Boolean) {
        if (open) queueVisible = true
        animate(
            initialValue = queueRevealPx,
            targetValue = if (open) windowHeightPx else 0f,
            animationSpec = motion.spec(tween(QUEUE_ANIM_MS)),
        ) { value, _ -> queueRevealPx = value }
        queueVisible = open
    }

    /** The queue list owns vertical drags; what it cannot scroll any further pushes the player back down. */
    val queueNestedScroll = remember(windowHeightPx) {
        object : NestedScrollConnection {
            fun consume(delta: Float): Offset {
                val next = (queueRevealPx - delta).coerceIn(0f, windowHeightPx)
                val used = queueRevealPx - next
                queueRevealPx = next
                return Offset(0f, used)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                // Dragging back up restores the queue before the list scrolls.
                if (available.y < 0 && queueRevealPx < windowHeightPx) consume(available.y) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (available.y > 0) consume(available.y) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (queueRevealPx >= windowHeightPx) return Velocity.Zero
                settleQueue(open = queueRevealPx > windowHeightPx - queueThreshold)
                return available
            }
        }
    }

    val neighbours by playerViewModel.queueNeighbours.collectAsStateWithLifecycle()
    val screenWidthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    // Stride is the measured width of the carousel's container (half the screen in the wide layout); seeded with
    // the screen width until the first layout.
    var pageWidthPx by remember { mutableFloatStateOf(screenWidthPx) }
    val wideLayout = LocalWideLayout.current
    // Read in the draw phase by TrackCarousel, so the swipe moves the cards without recomposing.
    var swipeOffsetPx by remember { mutableFloatStateOf(0f) }
    var carouselActive by remember { mutableStateOf(false) }
    var skipInFlight by remember { mutableStateOf(false) }
    var basePage by remember { mutableIntStateOf(0) }
    // Frozen during a transition: new neighbours would put the track after the arriving one in the middle for a
    // frame before the offset is recentred.
    var frozenSlots by remember { mutableStateOf<CarouselSlots?>(null) }
    val liveSlots = CarouselSlots(neighbours.previous, track, neighbours.next)
    val carouselSlots = frozenSlots ?: liveSlots
    val liveTrack = rememberUpdatedState(track)
    var settledTrack by remember { mutableStateOf(track) }
    val skipScope = rememberCoroutineScope()
    val skipSpec = motion.spec(tween<Float>(SKIP_ANIM_MS))

    /** Runs the card off screen, skips, and recentres only once the new track has arrived. */
    suspend fun commitSkip(forward: Boolean) {
        skipInFlight = true
        carouselActive = true
        frozenSlots = liveSlots
        val idBefore = liveTrack.value?.id
        animate(
            initialValue = swipeOffsetPx,
            targetValue = if (forward) -pageWidthPx else pageWidthPx,
            animationSpec = skipSpec,
        ) { value, _ -> swipeOffsetPx = value }

        if (forward) playerViewModel.seekToNext() else playerViewModel.seekToPreviousTrack()

        val arrived = withTimeoutOrNull(SKIP_SETTLE_TIMEOUT_MS) {
            snapshotFlow { liveTrack.value?.id }.first { it != idBefore }
        } != null
        settledTrack = liveTrack.value
        if (arrived) {
            // Rotating the base and recentring together keeps the arriving slot's loaded artwork in the middle.
            basePage += if (forward) 1 else -1
            swipeOffsetPx = 0f
        } else {
            animate(swipeOffsetPx, 0f, animationSpec = skipSpec) { value, _ -> swipeOffsetPx = value }
        }
        frozenSlots = null
        skipInFlight = false
        carouselActive = false
    }

    // A track change not caused by a swipe (queue advance, notification, widget) slides in like one; the flag
    // blocks dragging so a finger does not fight the animation for the offset.
    LaunchedEffect(track?.id) {
        val leftBehind = settledTrack
        if (track?.id == leftBehind?.id || skipInFlight) return@LaunchedEffect
        settledTrack = track
        skipInFlight = true
        carouselActive = true
        // The timeline gives the direction, so "previous" from the notification or a widget slides in from the left.
        val back = neighbours.movedBackFrom(leftBehind?.id)
        basePage += if (back) -1 else 1
        // The outgoing track is placed by hand: its slot keeps its artwork only on the side the rotation moved it to.
        frozenSlots = if (back) liveSlots.copy(next = leftBehind) else liveSlots.copy(previous = leftBehind)
        val from = if (back) -pageWidthPx else pageWidthPx
        swipeOffsetPx = from
        animate(from, 0f, animationSpec = skipSpec) { value, _ -> swipeOffsetPx = value }
        frozenSlots = null
        carouselActive = false
        skipInFlight = false
    }

    val aodEnabled = appearance.alwaysOnDisplay
    val aodElements = remember(appearance) {
        parseAodOrder(appearance.aodElementOrder).filter { appearance.showsAodElement(it) }
    }
    val sheetOpen = showSleepTimerSheet ||
        showBookmarksSheet ||
        showTrackContextMenu ||
        showBarEditor ||
        showSpeedPicker ||
        showMoreSheet
    val dialogOpen = trackDialogs.isOpen ||
        fullscreenArtUri != null
    val overlayOpen = sheetOpen || dialogOpen || queueVisible
    val aodAutoDelay = if (aodEnabled && !overlayOpen) appearance.aodAutoDelay else 0

    // The idle countdown runs only while the player is on screen and restarts on every return.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(aodAutoDelay, aodActive, lifecycleOwner) {
        if (aodAutoDelay <= 0 || aodActive) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            lastTouchMs.longValue = System.currentTimeMillis()
            while (true) {
                val remaining = aodAutoDelay * MILLIS_PER_SECOND -
                    (System.currentTimeMillis() - lastTouchMs.longValue)
                if (remaining <= 0) break
                delay(remaining)
            }
            aodActive = true
        }
    }

    // The AOD mode ends when the app leaves the screen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { aodActive = false }

    // A swipe changes the track only when that is its action; any other action pulls the cover against resistance
    // and fires on release.
    val swipeLeftChangesTrack = behavior.swipeLeftAction == GestureAction.NEXT
    val swipeRightChangesTrack = behavior.swipeRightAction == GestureAction.PREVIOUS
    val swipeDragState = rememberDraggableState { delta ->
        val blocked = (delta < 0 && !(swipeLeftChangesTrack && neighbours.canSkipNext)) ||
            (delta > 0 && !(swipeRightChangesTrack && neighbours.canSkipPrevious))
        val step = if (blocked) delta * SWIPE_EDGE_RESISTANCE else delta
        swipeOffsetPx = (swipeOffsetPx + step).coerceIn(-pageWidthPx, pageWidthPx)
    }

    val isFullscreenCover = appearance.coverStyle == "fullscreen"
    val lyricsReplaceCover = lyricsOpen && !wideLayout

    // Null while the artwork is not a pressable card. Held as state so a track change does not restart the detector.
    val coverArtUri by rememberUpdatedState(track?.artworkUri?.takeIf { !isFullscreenCover && !lyricsReplaceCover })

    // Registered before the queue's, which wins while the queue is open;
    // otherwise back pops the NavHost under the player.
    BackHandler(onBack = onNavigateBack)
    BackHandler(enabled = lyricsOpen) { onLyricsOpenChange(false) }
    BackHandler(enabled = queueVisible) { queueScope.launch { settleQueue(open = false) } }

    val queueOpened by rememberUpdatedState(onQueueOpen)
    LaunchedEffect(queueRequested) {
        if (!queueRequested) return@LaunchedEffect
        settleQueue(open = true)
        queueOpened()
    }

    val barActions = remember(appearance.playerBarActions) { parsePlayerBar(appearance.playerBarActions) }
    val barState = PlayerBarState(
        isFavorite = track?.isFavorite ?: false,
        sleepTimerActive = timerBadge != null,
        speedChanged = playbackState.playbackSpeed != 1f || playbackState.playbackPitch != 1f,
        hasBookmarks = bookmarks.isNotEmpty(),
        hasArtwork = track?.artworkUri != null,
        // Only a library file can be cut, as in the track menu.
        canTrim = trimmer != null && track?.isLibraryTrack == true && track.ownsFile,
        inLibrary = track?.isLibraryTrack == true,
        lyricsOpen = lyricsOpen,
        timerBadge = timerBadgeText,
        speedBadge = speedBadge,
    )

    fun onGesture(action: GestureAction) {
        when (action) {
            GestureAction.NONE -> Unit
            GestureAction.NEXT ->
                if (!skipInFlight && neighbours.canSkipNext) skipScope.launch { commitSkip(forward = true) }
            GestureAction.PREVIOUS ->
                if (!skipInFlight && neighbours.canSkipPrevious) skipScope.launch { commitSkip(forward = false) }
            GestureAction.PLAY_PAUSE -> playerViewModel.playPause()
            GestureAction.PAUSE -> playerViewModel.pause()
            GestureAction.SEEK_BACK -> playerViewModel.seekBack()
            GestureAction.SEEK_FORWARD -> playerViewModel.seekForward()
            GestureAction.FAVORITE -> playerViewModel.toggleFavorite()
            GestureAction.SHUFFLE -> playerViewModel.toggleShuffle()
        }
    }
    val latestOnGesture by rememberUpdatedState(::onGesture)
    val doubleTapLeft by rememberUpdatedState(behavior.doubleTapLeftAction)
    val doubleTapRight by rememberUpdatedState(behavior.doubleTapRightAction)
    val doubleTapUsed = behavior.doubleTapLeftAction != GestureAction.NONE ||
        behavior.doubleTapRightAction != GestureAction.NONE

    fun onBarAction(action: PlayerBarAction) {
        when (action) {
            PlayerBarAction.FAVORITE -> playerViewModel.toggleFavorite()
            PlayerBarAction.LYRICS -> onLyricsOpenChange(!lyricsOpen)
            PlayerBarAction.QUEUE -> queueScope.launch { settleQueue(open = true) }
            PlayerBarAction.SLEEP_TIMER -> showSleepTimerSheet = true
            PlayerBarAction.BOOKMARKS -> showBookmarksSheet = true
            PlayerBarAction.SPEED -> showSpeedPicker = true
            PlayerBarAction.ADD_TO_PLAYLIST -> trackDialogs.playlistPicker = track
            PlayerBarAction.EQUALIZER -> onNavigateToEqualizer()
            PlayerBarAction.SHARE -> track?.let { shareTrack(context, it) }
            PlayerBarAction.AOD -> aodActive = true
            PlayerBarAction.ARTWORK -> fullscreenArtUri = track?.artworkUri
            PlayerBarAction.FILE_INFO -> trackDialogs.fileInfo = track
            PlayerBarAction.TRIM -> track?.let { trimmer?.edit(it) }
            PlayerBarAction.MORE -> showMoreSheet = true
        }
    }

    fun editLyrics(mode: LyricsEditorMode) {
        lyricsViewModel.openEditor(mode)
        onEditLyrics()
    }

    val abSavedMessage = stringResource(R.string.ab_saved_as_bookmark)

    Box(modifier = Modifier.fillMaxSize()) {
        if (queueVisible) {
            QueueScreen(
                modifier = Modifier.nestedScroll(queueNestedScroll),
                classicalTitles = appearance.classicalTitles,
                onNavigateBack = { queueScope.launch { settleQueue(open = false) } },
                trackCallbacks = QueueTrackCallbacks(
                    onShowFileInfo = { trackDialogs.fileInfo = it },
                    onAddToPlaylist = { trackDialogs.playlistPicker = it },
                    navigation = navigation,
                ),
                onOpenSource = onNavigateToList,
                // The list owns other vertical drags, so the queue is pushed down by its non-scrollable header.
                headerModifier = Modifier.pointerInput(windowHeightPx, queueThreshold) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            val stillUp = queueRevealPx > windowHeightPx - queueThreshold
                            queueScope.launch { settleQueue(open = stillUp) }
                        },
                        onDragCancel = { queueScope.launch { settleQueue(open = true) } },
                        onVerticalDrag = { change, delta ->
                            change.consume()
                            queueRevealPx = (queueRevealPx - delta).coerceIn(0f, windowHeightPx)
                        },
                    )
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, -queueRevealPx.roundToInt()) }
                // Down collapses the player, up uncovers the queue. Keyed on the sizes it clamps to, which change on
                // rotation without recreating the activity.
                .pointerInput(windowHeightPx, queueThreshold) {
                    val velocityTracker = VelocityTracker()
                    fun release() {
                        if (verticalDragOffset > 0f) dismissRelease(velocityTracker.calculateVelocity().y)
                        verticalDragOffset = 0f
                    }
                    detectVerticalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onDragEnd = {
                            val revealed = queueRevealPx
                            release()
                            if (revealed > 0f) {
                                queueScope.launch { settleQueue(open = revealed > queueThreshold) }
                            }
                        },
                        onDragCancel = {
                            release()
                            if (queueRevealPx > 0f) queueScope.launch { settleQueue(open = false) }
                        },
                        onVerticalDrag = { change, delta ->
                            change.consume()
                            // One signed position drives both directions, so reversing mid-gesture stays continuous.
                            val position = verticalDragOffset - queueRevealPx + delta
                            velocityTracker.addPosition(change.uptimeMillis, Offset(0f, position))
                            val wasDismissing = verticalDragOffset > 0f
                            verticalDragOffset = position.coerceAtLeast(0f)
                            queueRevealPx = (-position).coerceIn(0f, windowHeightPx)
                            if (queueRevealPx > 0f) queueVisible = true
                            if (verticalDragOffset > 0f || wasDismissing) dismissDrag(verticalDragOffset)
                        },
                    )
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            lastTouchMs.longValue = System.currentTimeMillis()
                        }
                    }
                }
                .onGloballyPositioned { playerBounds.value = it.boundsInRoot() }
                // The only tap detector: a second one over the artwork would consume the pointer-down and break the
                // double tap, so a long press is told apart by where the finger landed.
                .pointerInput(aodEnabled, doubleTapUsed) {
                    detectTapGestures(
                        onLongPress = { offset ->
                            val cover = artworkBounds.value.translate(-playerBounds.value.topLeft)
                            val artwork = coverArtUri?.takeIf { cover.contains(offset) }
                            // A long press on the title stops the marquee and opens nothing.
                            val onTitle = titleBounds.value.translate(-playerBounds.value.topLeft).contains(offset)
                            when {
                                onTitle -> Unit
                                artwork != null -> fullscreenArtUri = artwork
                                aodEnabled -> aodActive = true
                            }
                        },
                        // Without a double-tap action, a single tap would wait out the double-tap window.
                        onDoubleTap = if (doubleTapUsed) {
                            { offset ->
                                latestOnGesture(if (offset.x < size.width / 2) doubleTapLeft else doubleTapRight)
                            }
                        } else {
                            null
                        },
                    )
                },
        ) {
            // A full cover (AOD, opened queue, PiP) can stay up for hours, so nothing underneath keeps animating.
            if (!aodCoversPlayer && !coveredByQueue && !obscured) {
                if (isFullscreenCover) {
                    FullscreenArtworkBackground(
                        artworkUri = track?.artworkUri,
                        artworkColors = artworkColors,
                        brightness = appearance.playerBrightness,
                        swipeProgress = { swipeOffsetPx / pageWidthPx },
                    )
                } else {
                    val haze = appearance.hazeStyle
                    PlayerBackground(
                        artworkUri = track?.artworkUri,
                        artworkColors = artworkColors,
                        blurAmount = appearance.playerBlurAmount,
                        brightness = appearance.playerBrightness,
                        blurQuality = effectivePerformance.blurQuality,
                        haze = haze,
                        isPlaying = playbackState.isPlaying,
                        stillAmbient = ambientBackgroundStill(effectivePerformance.isEnergySaving),
                        bassLevel = rememberBassLevel(haze != null && appearance.playerBackgroundReactive),
                        ambientPace = appearance.playerBackgroundSpeed / 100f,
                    )
                }

                val isCompactStyle = appearance.coverStyle == "compact"

                val topBar: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = lucide(Lucide.drawable.lucide_ic_chevron_down),
                                contentDescription = stringResource(R.string.action_collapse),
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            PlayerSourceHeader(
                                source = playbackSource,
                                name = playbackSourceName,
                                onClick = onNavigateToSource,
                            )
                        }
                        CastButton(
                            routes = castViewModel.routes,
                            pickerRoutes = castViewModel.pickerRoutes,
                            nowPlaying = track?.let {
                                "${it.lineTitle(appearance.classicalTitles)} · ${artistLabel(it.artist)}"
                            },
                            onConnect = { castViewModel.connect(it.id) },
                            onDisconnect = castViewModel::disconnect,
                            onVolumeChange = castViewModel::setVolume,
                        )
                        IconButton(onClick = { showTrackContextMenu = true }) {
                            Icon(
                                imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis_vertical),
                                contentDescription = stringResource(R.string.action_menu),
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                val artwork: @Composable (Modifier) -> Unit = { paneModifier ->
                    Column(
                        modifier = paneModifier
                            .onSizeChanged { if (it.width > 0) pageWidthPx = it.width.toFloat() }
                            .onGloballyPositioned { artworkBounds.value = it.boundsInRoot() },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // In fullscreen style the artwork is the backdrop; this column only pushes the controls down.
                        if (!isFullscreenCover) {
                            // Neighbouring covers stay composed at rest so their artwork is decoded before they
                            // slide in; energy saving zeroes it.
                            TrackCarousel(
                                slots = carouselSlots,
                                basePage = basePage,
                                offsetPx = { swipeOffsetPx },
                                pageWidthPx = pageWidthPx,
                                showNeighbours = carouselActive || effectivePerformance.preloadTracks > 0,
                            ) { slotTrack, isCurrent ->
                                // The flight lands on a square; a fitted cover gets the plain slide.
                                val morphTarget: (Dp) -> Modifier = { corner ->
                                    if (isCurrent) {
                                        val morph = coverMorph?.takeIf { castingDevice == null }
                                        (morph?.targetModifier(corner) ?: Modifier)
                                            .onGloballyPositioned { coverBounds.value = it.boundsInRoot() }
                                    } else {
                                        Modifier
                                    }
                                }
                                AlbumArtDisplay(
                                    artworkUri = slotTrack?.artworkUri,
                                    albumTitle = slotTrack?.album,
                                    style = appearance.coverStyle,
                                    cornerRadius = appearance.coverCornerRadius,
                                    isPlaying = playbackState.isPlaying && isCurrent,
                                    trackId = slotTrack?.id ?: 0L,
                                    fitArtwork = castingDevice != null,
                                    coverModifier = morphTarget(appearance.coverCornerRadius.dp),
                                    labelModifier = morphTarget,
                                )
                            }
                        }
                    }
                }

                val lyricsPanel: @Composable (Modifier) -> Unit = { panelModifier ->
                    LyricsPanel(
                        accentColor = accentColor,
                        onEdit = ::editLyrics,
                        onClose = { onLyricsOpenChange(false) },
                        modifier = panelModifier,
                        lyricsViewModel = lyricsViewModel,
                    )
                }

                val titles: @Composable () -> Unit = {
                    // Neighbour titles are composed only during a transition, which keeps two marquee loops off
                    // ordinary playback.
                    Box(modifier = Modifier.onGloballyPositioned { titleBounds.value = it.boundsInRoot() }) {
                        TrackCarousel(
                            slots = carouselSlots,
                            basePage = basePage,
                            offsetPx = { swipeOffsetPx },
                            pageWidthPx = pageWidthPx,
                            showNeighbours = carouselActive,
                        ) { slotTrack, isCurrent ->
                            // Only the playing slot is interactive; the neighbours are a preview.
                            val active = slotTrack?.takeIf { isCurrent }
                            PlayerTrackInfo(
                                title = slotTrack?.let { slot ->
                                    slot.extended.classicalTitle?.takeIf { appearance.classicalTitles }?.movement
                                        ?: slot.title
                                } ?: "—",
                                artist = slotTrack?.let { artistLabel(it.artist) } ?: "—",
                                origin = trackOrigin(
                                    track = slotTrack,
                                    onNavigateToAlbum = navigation?.toAlbum?.takeIf { active != null },
                                    onNavigateToFolder = navigation?.toFolder?.takeIf { active != null },
                                    classical = appearance.classicalTitles,
                                ),
                                onArtistClick = if (navigation != null && active != null) {
                                    { goToArtist(active) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }

                val visualizer: @Composable (Dp) -> Unit = { height ->
                    VisualizerHost(
                        style = VisualizerStyle.fromKey(appearance.visualizerStyle),
                        accentColor = visualizerAccent(
                            appearance.visualizerColor,
                            artworkColors,
                            appAccentColor,
                            neutral = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                        modifier = Modifier.padding(top = if (wideLayout) 8.dp else 16.dp),
                        height = height,
                        sensitivity = appearance.visualizerSensitivity,
                        smoothness = appearance.visualizerSmoothness,
                    )
                }

                val seekSection: @Composable () -> Unit = {
                    SeekBar(
                        positionFlow = playerViewModel.positionMs,
                        bufferedFlow = playerViewModel.playbackState,
                        onSeek = playerViewModel::seekTo,
                        durationMs = playbackState.durationMs,
                        accentColor = seekColors.accent,
                        style = appearance.progressBarStyle,
                        gradientStart = seekColors.gradientStart,
                        gradientEnd = seekColors.gradientEnd,
                        bookmarks = bookmarks,
                        soundBarDensity = appearance.soundBarDensity,
                        waveformShape = appearance.waveformShape,
                        dotsDensity = appearance.dotsDensity,
                        waveformData = waveformData,
                        isPlaying = playbackState.isPlaying,
                        onLongPress = abRepeatViewModel::toggleAt,
                        showRemaining = showRemaining,
                        onToggleRemaining = {
                            settingsViewModel.updatePreference(PreferenceKeys.PLAYER_SHOW_REMAINING, !showRemaining)
                        },
                    )

                    if (abRepeatState.hasPointA) {
                        Spacer(modifier = Modifier.height(4.dp))
                        AbRepeatControls(
                            state = abRepeatState,
                            durationMs = playbackState.durationMs,
                            accentColor = accentColor,
                            onSetB = { abRepeatViewModel.setPointB() },
                            onNudgeA = abRepeatViewModel::nudgeA,
                            onNudgeB = abRepeatViewModel::nudgeB,
                            onClear = abRepeatViewModel::clear,
                            positionFlow = playerViewModel.positionMs,
                            onSaveAsBookmark = {
                                val start = abRepeatState.pointAMs
                                val end = abRepeatState.pointBMs
                                val trackId = track?.id
                                if (start != null && end != null && trackId != null) {
                                    bookmarksViewModel.addBookmark(trackId, positionMs = start, endMs = end)
                                    ToastManager.show(abSavedMessage, ToastType.SUCCESS)
                                }
                            },
                        )
                    }
                }

                val controls: @Composable () -> Unit = {
                    PlayerControls(
                        isPlaying = playbackState.isPlaying,
                        shuffleEnabled = playbackState.shuffleEnabled,
                        repeatMode = playbackState.repeatMode,
                        failed = playbackState.playbackStatus == PlaybackStatus.ERROR,
                        filledPlayButton = appearance.playerPlayButton == PLAY_BUTTON_FILLED,
                        onPlayPause = playerViewModel::playPause,
                        onPrevious = {
                            // Same rule as PlaybackManager.seekToPrevious: past the threshold the button restarts the
                            // track, which has no slide direction.
                            val restarts = playerViewModel.positionMs.value > RESTART_THRESHOLD_MS
                            if (restarts || !neighbours.canSkipPrevious) {
                                playerViewModel.seekTo(0)
                            } else if (!skipInFlight) {
                                skipScope.launch { commitSkip(forward = false) }
                            }
                        },
                        onRestart = { playerViewModel.seekTo(0) },
                        onNext = {
                            if (!skipInFlight && neighbours.canSkipNext) skipScope.launch { commitSkip(forward = true) }
                        },
                        onSeekForward = playerViewModel::seekForward,
                        onToggleShuffle = playerViewModel::toggleShuffle,
                        onCycleRepeat = playerViewModel::cycleRepeatMode,
                        onSeekBack = playerViewModel::seekBack,
                        tapSeek = playbackPrefs.takeIf { it.skipButtonsSeek }
                            ?.let { TapSeek(backSeconds = it.rewindInterval, forwardSeconds = it.forwardInterval) },
                    )
                }

                val actionBar: @Composable () -> Unit = {
                    PlayerActionBar(
                        actions = barActions,
                        state = barState,
                        onAction = ::onBarAction,
                        onEdit = { showBarEditor = true },
                    )
                }

                val content = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .draggable(
                        state = swipeDragState,
                        orientation = Orientation.Horizontal,
                        enabled = !skipInFlight,
                        onDragStarted = { carouselActive = true },
                        onDragStopped = { velocity ->
                            val forward = swipeOffsetPx < 0
                            val past = abs(swipeOffsetPx) > pageWidthPx * SWIPE_COMMIT_FRACTION
                            // A fling counts only when it agrees with the card's current direction.
                            val flung = abs(velocity) > SWIPE_FLING_VELOCITY &&
                                abs(swipeOffsetPx) > 1f &&
                                (velocity < 0) == forward
                            val changesTrack = if (forward) swipeLeftChangesTrack else swipeRightChangesTrack
                            val allowed = if (forward) neighbours.canSkipNext else neighbours.canSkipPrevious
                            val pulled = abs(swipeOffsetPx) > pageWidthPx * SWIPE_ACTION_FRACTION
                            val skips = (past || flung) && allowed
                            if (changesTrack && skips) {
                                skipScope.launch { commitSkip(forward) }
                            } else {
                                if (!changesTrack && (pulled || flung)) {
                                    onGesture(if (forward) behavior.swipeLeftAction else behavior.swipeRightAction)
                                }
                                animate(
                                    initialValue = swipeOffsetPx,
                                    targetValue = 0f,
                                    initialVelocity = velocity,
                                    animationSpec = motion.spec(spring(stiffness = Spring.StiffnessMediumLow)),
                                ) { value, _ -> swipeOffsetPx = value }
                                carouselActive = false
                            }
                        },
                    )

                if (wideLayout) {
                    // Each half is one carousel page wide and clips its sliding neighbours, so a cover never crosses
                    // the controls and a title never crosses the cover.
                    Row(modifier = content) {
                        artwork(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clipToBounds()
                                .padding(vertical = 16.dp),
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clipToBounds(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            topBar()
                            if (lyricsOpen) {
                                lyricsPanel(Modifier.weight(1f).fillMaxWidth())
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                                titles()
                                visualizer(WIDE_VISUALIZER_HEIGHT)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            seekSection()
                            Spacer(modifier = Modifier.height(8.dp))
                            controls()
                            Spacer(modifier = Modifier.height(12.dp))
                            actionBar()
                            if (!lyricsOpen) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                } else {
                    Column(modifier = content, horizontalAlignment = Alignment.CenterHorizontally) {
                        topBar()
                        if (lyricsReplaceCover) {
                            lyricsPanel(Modifier.weight(1f).fillMaxWidth())
                        } else {
                            artwork(
                                Modifier
                                    .weight(if (isCompactStyle) 0.6f else 1f)
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                            )
                            if (isCompactStyle) {
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                        titles()
                        if (!lyricsReplaceCover) visualizer(PORTRAIT_VISUALIZER_HEIGHT)
                        Spacer(modifier = Modifier.height(if (lyricsReplaceCover) 16.dp else 28.dp))
                        seekSection()
                        Spacer(modifier = Modifier.height(16.dp))
                        controls()
                        Spacer(modifier = Modifier.height(if (lyricsReplaceCover) 20.dp else 36.dp))
                        actionBar()
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            // Last children of the player's Box, so they cover the whole window including the system bars.
            AodLayer(
                visibleState = aodTransition,
                track = track,
                nextTrack = neighbours.next,
                isPlaying = playbackState.isPlaying,
                elements = aodElements,
                positionFlow = playerViewModel.positionMs,
                durationMs = playbackState.durationMs,
                appearance = appearance,
                accentColor = visualizerAccent(
                    appearance.visualizerColor,
                    artworkColors,
                    appAccentColor,
                    neutral = Color.White,
                ),
                ambient = if (appearance.aodAmbientBackground && ambientBackgroundSupported) {
                    AodAmbient(
                        colors = artworkColors.ambient,
                        still = ambientBackgroundStill(effectivePerformance.isEnergySaving),
                        brightnessPercent = appearance.aodAmbientBrightness,
                    )
                } else {
                    null
                },
                hintShown = remember { settingsViewModel.preference(PreferenceKeys.AOD_HINT_SHOWN, false) },
                onHintDismiss = { settingsViewModel.updatePreference(PreferenceKeys.AOD_HINT_SHOWN, true) },
                onPlayPause = playerViewModel::playPause,
                onPrevious = playerViewModel::seekToPrevious,
                onNext = playerViewModel::seekToNext,
                onExit = {
                    aodActive = false
                    lastTouchMs.longValue = System.currentTimeMillis()
                },
            )

            fullscreenArtUri?.let { uri ->
                FullscreenArtwork(
                    artworkUri = uri,
                    albumTitle = track?.album,
                    originBounds = coverBounds.value?.takeIf { !lyricsReplaceCover && !isFullscreenCover },
                    onDismiss = { fullscreenArtUri = null },
                )
            }
        }
    }

    if (showBookmarksSheet) {
        BookmarksSheet(
            bookmarks = bookmarks,
            positionFlow = playerViewModel.positionMs,
            durationMs = playbackState.durationMs,
            trackId = track?.id,
            captureMark = bookmarksViewModel::captureMark,
            onAddBookmark = bookmarksViewModel::addBookmark,
            onUpdateBookmark = bookmarksViewModel::updateBookmark,
            onDeleteBookmark = { bookmark ->
                bookmarksViewModel.deleteBookmark(bookmark) { pending ->
                    ToastManager.undoable(
                        message = resources.getString(R.string.bookmark_deleted),
                        undoDescription = resources.getString(R.string.action_undo),
                        onExpired = { pending.commit() },
                    ) { pending.undo() }
                }
            },
            onJumpToBookmark = bookmarksViewModel::jumpToBookmark,
            onLoopFrom = { bookmark ->
                abRepeatViewModel.loopRange(bookmark.trackId, bookmark.positionMs, bookmark.endPositionMs)
            },
            onDismiss = { showBookmarksSheet = false },
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerHost(
            timerState = sleepTimerViewModel.timerState,
            lastSetup = sleepTimerViewModel.lastSetup,
            onStart = sleepTimerViewModel::start,
            onExtend = sleepTimerViewModel::extend,
            onExtendTracks = sleepTimerViewModel::extendByTracks,
            onCancel = sleepTimerViewModel::cancel,
            onTick = sleepTimerViewModel::tick,
            currentTrackTitle = track?.title,
            positionFlow = playerViewModel.positionMs,
            durationMs = playbackState.durationMs,
            onDismiss = { showSleepTimerSheet = false },
        )
    }

    if (showBarEditor) {
        PlayerBarEditorSheet(
            barJson = appearance.playerBarActions,
            onBarChange = { settingsViewModel.updatePreference(PreferenceKeys.PLAYER_BAR_ACTIONS, it) },
            onDismiss = { showBarEditor = false },
        )
    }

    val trackActions = rememberTrackActionHandler(
        onPlayNow = {},
        playsCurrentTrack = true,
        onToggleFavorite = { playerViewModel.toggleFavorite() },
        onShowFileInfo = { trackDialogs.fileInfo = it },
        onAddToPlaylist = { trackDialogs.playlistPicker = it },
        onRemove = { candidate ->
            if (deleteNeedsInAppConfirm) {
                trackDialogs.deleteConfirm = candidate
            } else {
                trackDeleter(candidate)
            }
        },
        onHide = { hideWithUndo(it.id) },
        navigation = navigation,
        playerViewModel = playerViewModel,
    )

    if (showSpeedPicker) {
        val trackId = track?.id?.takeIf { it > 0 }
        PlaybackSpeedDialog(
            initialSpeedPercent = (playbackState.playbackSpeed * PERCENT).roundToInt(),
            initialSemitones = semitonesOfPitch(playbackState.playbackPitch),
            initiallyRemembered = trackId != null && trackId in keptParameterTrackIds,
            canRemember = trackId != null,
            onConfirm = { percent, semitones, keep ->
                showSpeedPicker = false
                playerViewModel.applyPlaybackParameters(
                    speed = percent / PERCENT,
                    pitch = pitchOfSemitones(semitones),
                    keepForTrackId = trackId?.takeIf { keep },
                    currentTrackId = trackId,
                )
            },
            onDismiss = { showSpeedPicker = false },
            onTick = settingsViewModel::tick,
        )
    }

    if (showMoreSheet) {
        PlayerMoreSheet(
            actions = playerMoreActions(barActions),
            state = barState,
            onAction = { action ->
                showMoreSheet = false
                onBarAction(action)
            },
            onDismiss = { showMoreSheet = false },
        )
    }

    if (showTrackContextMenu && track != null) {
        val closeMenuThen: (() -> Unit) -> () -> Unit = { action ->
            {
                showTrackContextMenu = false
                action()
            }
        }
        TrackContextMenu(
            track = track,
            // The playing track's own tools; queueing the track that is playing again is not one.
            quickActions = PLAYER_MENU_TILES.map { action ->
                QuickAction(
                    icon = action.icon(barState),
                    label = when (action) {
                        PlayerBarAction.SLEEP_TIMER -> timerBadgeText ?: stringResource(action.labelRes)
                        PlayerBarAction.SPEED -> speedBadge ?: stringResource(action.labelRes)
                        else -> stringResource(action.labelRes)
                    },
                    active = when (action) {
                        PlayerBarAction.SLEEP_TIMER -> barState.sleepTimerActive
                        PlayerBarAction.SPEED -> barState.speedChanged
                        PlayerBarAction.LYRICS -> lyricsOpen
                        else -> false
                    },
                    onClick = closeMenuThen { onBarAction(action) },
                )
            },
            screenActions = {
                playerMenuRows(barActions)
                    .filter { action ->
                        action.isEnabled(barState) && (action != PlayerBarAction.AOD || aodEnabled)
                    }
                    .forEach { action ->
                        ActionRow(
                            action.icon(barState),
                            stringResource(action.labelRes),
                            onClick = closeMenuThen { onBarAction(action) },
                        )
                    }
                AbRepeatMenuRow(
                    hasA = abRepeatState.hasPointA,
                    hasB = abRepeatState.hasPointB,
                    onClick = closeMenuThen {
                        when {
                            !abRepeatState.hasPointA -> abRepeatViewModel.setPointA()
                            !abRepeatState.hasPointB -> abRepeatViewModel.setPointB()
                            else -> abRepeatViewModel.clear()
                        }
                    },
                )
            },
            handler = trackActions,
            onDismiss = { showTrackContextMenu = false },
        )
    }

    TrackDialogs(handler = trackActions, state = trackDialogs)
}

const val PLAY_BUTTON_FILLED = "filled"

@Composable
private fun AbRepeatMenuRow(hasA: Boolean, hasB: Boolean, onClick: () -> Unit) {
    ActionRow(
        icon = lucide(if (hasA && hasB) Lucide.drawable.lucide_ic_x else Lucide.drawable.lucide_ic_repeat),
        label = stringResource(
            when {
                !hasA -> R.string.ab_menu_set_a
                !hasB -> R.string.ab_menu_set_b
                else -> R.string.ab_clear
            },
        ),
        onClick = onClick,
        subtitle = stringResource(R.string.player_ab_repeat),
    )
}

/** Its own composable: it collects the timer's per-second ticks, which the player itself must not. */
@Composable
private fun SleepTimerHost(
    timerState: StateFlow<SleepTimerState>,
    lastSetup: StateFlow<SleepTimerSetup>,
    onStart: (SleepTimerSetup) -> Unit,
    onExtend: (Int) -> Unit,
    onExtendTracks: (Int) -> Unit,
    onCancel: () -> Unit,
    onTick: () -> Unit,
    currentTrackTitle: String?,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onDismiss: () -> Unit,
) {
    val setup by lastSetup.collectAsStateWithLifecycle()
    SleepTimerSheet(
        timerState = timerState,
        lastSetup = setup,
        onStart = onStart,
        onExtend = onExtend,
        onExtendTracks = onExtendTracks,
        onCancel = onCancel,
        onDismiss = onDismiss,
        currentTrackTitle = currentTrackTitle,
        positionFlow = positionFlow,
        durationMs = durationMs,
        onTick = onTick,
    )
}

@Composable
private fun PlayerMoreSheet(
    actions: List<PlayerBarAction>,
    state: PlayerBarState,
    onAction: (PlayerBarAction) -> Unit,
    onDismiss: () -> Unit,
) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            ActionSheetHeader(title = stringResource(R.string.player_more_title), subtitle = null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(KitsuRadius.TILE))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_ellipsis),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    ) {
        actions.chunked(MORE_TILES_PER_ROW).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { action ->
                    QuickActionTile(
                        action = QuickAction(
                            icon = action.icon(state),
                            label = stringResource(action.labelRes),
                            enabled = action.isEnabled(state),
                            onClick = { onAction(action) },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(MORE_TILES_PER_ROW - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** A leaf of its own: collecting [PlayerViewModel.positionMs] here keeps the ticks out of the rest of the player. */
@Composable
private fun SeekBar(
    positionFlow: StateFlow<Long>,
    bufferedFlow: StateFlow<dev.loklifay.kitsu.domain.model.PlaybackState>,
    onSeek: (Long) -> Unit,
    durationMs: Long,
    accentColor: Color,
    style: String,
    gradientStart: Color?,
    gradientEnd: Color?,
    bookmarks: List<AudioBookmarkEntity>,
    soundBarDensity: Int,
    waveformShape: String,
    dotsDensity: Int,
    waveformData: FloatArray?,
    isPlaying: Boolean,
    onLongPress: (Long) -> Unit,
    showRemaining: Boolean,
    onToggleRemaining: () -> Unit,
) {
    val positionMs by positionFlow.collectAsStateWithLifecycle()
    val raw by bufferedFlow.collectAsStateWithLifecycle()
    PlayerProgressBar(
        positionMs = positionMs,
        durationMs = durationMs,
        accentColor = accentColor,
        onSeek = onSeek,
        style = style,
        gradientStart = gradientStart,
        gradientEnd = gradientEnd,
        bookmarks = bookmarks,
        soundBarDensity = soundBarDensity,
        waveformShape = waveformShape,
        dotsDensity = dotsDensity,
        waveformData = waveformData,
        isPlaying = isPlaying,
        onLongPress = onLongPress,
        bufferedFraction = if (durationMs > 0) raw.bufferedPositionMs.toFloat() / durationMs else 0f,
        showRemaining = showRemaining,
        onToggleRemaining = onToggleRemaining,
    )
}

package dev.loklifay.kitsu.ui.screens.player

import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.lineTitle
import dev.loklifay.kitsu.ui.KeepScreenOn
import dev.loklifay.kitsu.ui.LocalWideLayout
import dev.loklifay.kitsu.ui.components.common.ControlButton
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.screens.player.components.AmbientHaze
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerHost
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import dev.loklifay.kitsu.ui.screens.player.components.orBars
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.util.formatDuration
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** In-app always-on screen: the system AOD is closed to third parties, so the app's own window stays awake. */
@Composable
fun AodScreen(
    track: Track?,
    isPlaying: Boolean,
    elements: List<AodElement>,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    visualizerStyle: VisualizerStyle,
    accentColor: Color,
    visualizerSensitivity: Int,
    visualizerSmoothness: Int,
    brightnessPercent: Int,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
    ambient: AodAmbient? = null,
    nextTrack: Track? = null,
    exitGesture: AodExitGesture = AodExitGesture.TAP,
    /** Shown for a few seconds the first times the mode opens, until [onHintDismiss] records it. */
    showHint: Boolean = false,
    onHintDismiss: () -> Unit = {},
    classicalTitles: Boolean = false,
) {
    AodWindow(brightnessPercent)
    val swipeExitPx = with(LocalDensity.current) { SWIPE_EXIT_DISTANCE.toPx() }
    val exit by rememberUpdatedState(onExit)

    var shiftIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(BURN_IN_INTERVAL_MS)
            shiftIndex = (shiftIndex + 1) % BURN_IN_SHIFTS.size
        }
    }
    val shift = BURN_IN_SHIFTS[shiftIndex]
    // Held as State, not read through `by`, so the nudge is a layout-phase read and does not recompose the screen.
    val shiftX = animateDpAsState(shift.first, tween(BURN_IN_ANIM_MS), label = "aod_shift_x")
    val shiftY = animateDpAsState(shift.second, tween(BURN_IN_ANIM_MS), label = "aod_shift_y")

    BackHandler(onBack = onExit)
    val exitLabel = stringResource(R.string.aod_exit)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(
                when (exitGesture) {
                    AodExitGesture.TAP -> Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onExit,
                    )

                    AodExitGesture.DOUBLE_TAP -> Modifier.pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { exit() })
                    }

                    AodExitGesture.SWIPE_UP -> Modifier.pointerInput(swipeExitPx) {
                        var travel = 0f
                        detectVerticalDragGestures(
                            onDragStart = { travel = 0f },
                            onDragEnd = { if (-travel > swipeExitPx) exit() },
                            onVerticalDrag = { change, delta ->
                                change.consume()
                                travel += delta
                            },
                        )
                    }
                },
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(exitLabel) {
                        exit()
                        true
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        ambient?.let { AodHaze(it, isPlaying) }

        // Controls fade out when idle; a tap on them wakes them instead of leaving the mode.
        var controlsAwake by remember { mutableStateOf(true) }
        var wakeToken by remember { mutableIntStateOf(0) }
        LaunchedEffect(controlsAwake, wakeToken) {
            if (!controlsAwake) return@LaunchedEffect
            delay(CONTROLS_IDLE_MS)
            controlsAwake = false
        }

        val element: @Composable (AodElement) -> Unit = { element ->
            when (element) {
                AodElement.COVER -> if (track?.artworkUri != null) {
                    AsyncImage(
                        model = track.artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(COVER_SIZE)
                            .clip(RoundedCornerShape(KitsuRadius.L))
                            .alpha(COVER_ALPHA),
                    )
                }

                AodElement.CLOCK -> AodClock()

                AodElement.DATE -> AodDate()

                AodElement.NEXT -> nextTrack?.let { AodNextTrack(it) }

                AodElement.TRACK -> AodTrackInfo(track, classicalTitles)

                AodElement.PROGRESS -> AodProgress(positionFlow = positionFlow, durationMs = durationMs)

                AodElement.CONTROLS -> AodControls(
                    isPlaying = isPlaying,
                    awake = controlsAwake,
                    onWake = { controlsAwake = true },
                    onPlayPause = {
                        wakeToken++
                        onPlayPause()
                    },
                    onPrevious = {
                        wakeToken++
                        onPrevious()
                    },
                    onNext = {
                        wakeToken++
                        onNext()
                    },
                )

                // Paused audio yields flat bars and this mode runs for hours, so the capture is released.
                AodElement.VISUALIZER -> if (isPlaying) {
                    VisualizerHost(
                        // The element's own switch decides; the shared setting only picks the shape.
                        style = visualizerStyle.orBars(),
                        accentColor = accentColor,
                        sensitivity = visualizerSensitivity,
                        smoothness = visualizerSmoothness,
                    )
                }
            }
        }

        val drift = Modifier.offset { IntOffset(shiftX.value.roundToPx(), shiftY.value.roundToPx()) }
        val stacked: @Composable (List<AodElement>, Modifier) -> Unit = { parts, modifier ->
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(ELEMENT_GAP, Alignment.CenterVertically),
            ) {
                parts.forEach { element(it) }
            }
        }

        // Sideways, the stack of cover, clock, title and controls is taller than the screen,
        // so the cover moves beside it.
        val coverBeside = LocalWideLayout.current && AodElement.COVER in elements && track?.artworkUri != null
        if (coverBeside) {
            Row(
                modifier = drift.padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(ELEMENT_GAP * 2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                element(AodElement.COVER)
                stacked(elements - AodElement.COVER, Modifier)
            }
        } else {
            stacked(elements, drift.fillMaxWidth().padding(horizontal = 32.dp))
        }

        if (showHint) AodHint(exitGesture, onHintDismiss, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun AodHint(gesture: AodExitGesture, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(true) }
    val shown by rememberUpdatedState(onDismiss)
    LaunchedEffect(Unit) {
        delay(HINT_MS)
        visible = false
        shown()
    }
    if (!visible) return
    Text(
        text = stringResource(
            when (gesture) {
                AodExitGesture.TAP -> R.string.aod_hint_tap
                AodExitGesture.DOUBLE_TAP -> R.string.aod_hint_double_tap
                AodExitGesture.SWIPE_UP -> R.string.aod_hint_swipe_up
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = SUBTITLE_ALPHA),
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 32.dp),
    )
}

@Composable
private fun AodDate() {
    var today by remember { mutableStateOf(dateText()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(MILLIS_PER_MINUTE - (System.currentTimeMillis() % MILLIS_PER_MINUTE))
            today = dateText()
        }
    }
    Text(
        text = today,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White.copy(alpha = TITLE_ALPHA),
    )
}

private fun dateText(): String =
    DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), System.currentTimeMillis())
        .toString()
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

@Composable
private fun AodNextTrack(track: Track) {
    Text(
        text = stringResource(R.string.aod_next_track, track.title, artistLabel(track.artist)),
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = SUBTITLE_ALPHA),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun AodTrackInfo(track: Track?, classicalTitles: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = track?.lineTitle(classicalTitles) ?: "—",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = TITLE_ALPHA),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track?.let { artistLabel(it.artist) } ?: "—",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = SUBTITLE_ALPHA),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Not interactive: a stray drag on a dim screen would scrub.
 * The position ticks four times a second, so it is collected here.
 */
@Composable
private fun AodProgress(positionFlow: StateFlow<Long>, durationMs: Long, modifier: Modifier = Modifier) {
    val position by positionFlow.collectAsStateWithLifecycle()
    val fraction = if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(PROGRESS_WIDTH)
                .height(PROGRESS_HEIGHT)
                .clip(RoundedCornerShape(PROGRESS_HEIGHT))
                .background(Color.White.copy(alpha = TRACK_ALPHA)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(Color.White.copy(alpha = SUBTITLE_ALPHA)),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.width(PROGRESS_WIDTH),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AodTime(position.formatDuration())
            AodTime(durationMs.formatDuration())
        }
    }
}

@Composable
private fun AodTime(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White.copy(alpha = TRACK_ALPHA),
    )
}

/** Faded out ([awake] false), the row keeps its space but takes no clicks, so a tap reaches the wake handler. */
@Composable
private fun AodControls(
    isPlaying: Boolean,
    awake: Boolean,
    onWake: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val alpha by animateFloatAsState(
        targetValue = if (awake) CONTROL_ALPHA else 0f,
        animationSpec = tween(CONTROLS_FADE_MS),
        label = "aod_controls_alpha",
    )

    Box(modifier = modifier) {
        Row(
            modifier = Modifier.alpha(alpha),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            AodControl(
                lucideFilled(Lucide.drawable.lucide_ic_skip_back),
                R.string.player_previous,
                CONTROL_SIZE,
                awake,
                onPrevious,
            )
            AodControl(
                icon = if (isPlaying) {
                    lucideFilled(Lucide.drawable.lucide_ic_pause)
                } else {
                    lucideFilled(Lucide.drawable.lucide_ic_play)
                },
                descriptionRes = if (isPlaying) R.string.player_pause else R.string.player_play,
                size = PLAY_SIZE,
                enabled = awake,
                onClick = onPlayPause,
            )
            AodControl(
                lucideFilled(Lucide.drawable.lucide_ic_skip_forward),
                R.string.player_next,
                CONTROL_SIZE,
                awake,
                onNext,
            )
        }

        // Last child, so it is hit-tested first and a tap on the faded row wakes it.
        if (!awake) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onWake,
                    ),
            )
        }
    }
}

@Composable
private fun AodControl(
    icon: ImageVector,
    @StringRes descriptionRes: Int,
    size: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    ControlButton(
        onClick = { if (enabled) onClick() },
        size = size,
        modifier = if (enabled) Modifier else Modifier.semantics { disabled() },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(descriptionRes),
            tint = Color.White,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun AodClock() {
    val context = LocalContext.current
    // The 12/24-hour flag is a ContentResolver query, so it is read once a minute beside the tick.
    var now by remember { mutableStateOf(clockText(context)) }
    LaunchedEffect(context) {
        while (true) {
            delay(MILLIS_PER_MINUTE - (System.currentTimeMillis() % MILLIS_PER_MINUTE))
            now = clockText(context)
        }
    }

    Text(
        text = now,
        fontSize = CLOCK_SIZE,
        fontWeight = FontWeight.Light,
        color = Color.White.copy(alpha = CLOCK_ALPHA),
    )
}

private fun clockText(context: Context): String =
    LocalTime.now().format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"))

/** Brightness and `FLAG_KEEP_SCREEN_ON` are per-window, so they are set on the activity window, not a dialog's. */
@Composable
private fun AodWindow(brightnessPercent: Int) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    KeepScreenOn()
    DisposableEffect(activity, brightnessPercent) {
        val window = activity.window
        val previousBrightness = window.attributes.screenBrightness
        window.attributes = window.attributes.apply {
            screenBrightness = brightnessPercent.coerceIn(MIN_BRIGHTNESS_PERCENT, MAX_BRIGHTNESS_PERCENT) / 100f
        }
        val insets = WindowCompat.getInsetsController(window, view)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            activity.setShowWhenLocked(true)
            activity.setTurnScreenOn(true)
        }
        onDispose {
            window.attributes = window.attributes.apply { screenBrightness = previousBrightness }
            insets.show(WindowInsetsCompat.Type.systemBars())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                activity.setShowWhenLocked(false)
                activity.setTurnScreenOn(false)
            }
        }
    }
}

/** Flows at the designed pace and never captures audio, as the player's haze settings do not apply here. */
data class AodAmbient(val colors: List<Color>, val still: Boolean, val brightnessPercent: Int)

/** Fades to black on pause and leaves the composition; a standing haze is not drawn, to avoid burn-in. */
@Composable
private fun AodHaze(ambient: AodAmbient, isPlaying: Boolean) {
    if (ambient.still || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

    val visibility = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = tween(AOD_HAZE_FADE_MS),
        label = "aod_haze",
    )
    val faded by remember { derivedStateOf { visibility.value == 0f } }
    if (!isPlaying && faded) return

    AmbientHaze(
        colors = ambient.colors,
        isPlaying = isPlaying,
        still = false,
        bassLevel = null,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = visibility.value * ambient.brightnessPercent / 100f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
    )
}

private const val AOD_HAZE_FADE_MS = 1_500
private const val HINT_MS = 4_000L
private val SWIPE_EXIT_DISTANCE = 96.dp

private val BURN_IN_SHIFTS: List<Pair<Dp, Dp>> = listOf(
    0.dp to 0.dp,
    6.dp to (-8).dp,
    (-6).dp to 8.dp,
    8.dp to 6.dp,
    (-8).dp to (-6).dp,
)
private const val BURN_IN_INTERVAL_MS = 60_000L
private const val BURN_IN_ANIM_MS = 1_200
private const val MILLIS_PER_MINUTE = 60_000L
const val MIN_BRIGHTNESS_PERCENT = 1
const val MAX_BRIGHTNESS_PERCENT = 30
private const val CLOCK_ALPHA = 0.85f
private const val TITLE_ALPHA = 0.75f
private const val SUBTITLE_ALPHA = 0.5f
private const val TRACK_ALPHA = 0.25f
private const val COVER_ALPHA = 0.7f
private val CLOCK_SIZE = 72.sp
private val COVER_SIZE = 180.dp
private const val CONTROL_ALPHA = 0.8f
private const val CONTROLS_IDLE_MS = 60_000L
private const val CONTROLS_FADE_MS = 1_500
private val ELEMENT_GAP = 24.dp
private val CONTROL_SIZE = 30.dp
private val PLAY_SIZE = 42.dp
private val PROGRESS_WIDTH = 220.dp
private val PROGRESS_HEIGHT = 2.dp

/** Fades in over the player and out again; the look comes from [appearance]. */
@Composable
fun AodLayer(
    visibleState: MutableTransitionState<Boolean>,
    track: Track?,
    nextTrack: Track?,
    isPlaying: Boolean,
    elements: List<AodElement>,
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    appearance: AppearancePreferences,
    accentColor: Color,
    ambient: AodAmbient?,
    hintShown: Flow<Boolean>,
    onHintDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onExit: () -> Unit,
) {
    val motion = currentMotion()
    AnimatedVisibility(
        visibleState = visibleState,
        enter = motion.enter(fadeIn(tween(AOD_FADE_MS))),
        exit = motion.exit(fadeOut(tween(AOD_FADE_MS))),
    ) {
        val alreadyHinted by hintShown.collectAsStateWithLifecycle(initialValue = true)
        AodScreen(
            track = track,
            isPlaying = isPlaying,
            elements = elements,
            positionFlow = positionFlow,
            durationMs = durationMs,
            visualizerStyle = VisualizerStyle.fromKey(appearance.visualizerStyle),
            accentColor = accentColor,
            visualizerSensitivity = appearance.visualizerSensitivity,
            visualizerSmoothness = appearance.visualizerSmoothness,
            brightnessPercent = appearance.aodBrightness,
            onPlayPause = onPlayPause,
            onPrevious = onPrevious,
            onNext = onNext,
            onExit = onExit,
            ambient = ambient,
            nextTrack = nextTrack,
            exitGesture = AodExitGesture.fromKey(appearance.aodExitGesture),
            showHint = !alreadyHinted,
            onHintDismiss = onHintDismiss,
            classicalTitles = appearance.classicalTitles,
        )
    }
}

private const val AOD_FADE_MS = 400

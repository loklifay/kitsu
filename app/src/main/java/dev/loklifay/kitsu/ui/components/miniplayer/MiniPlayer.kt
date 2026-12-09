package dev.loklifay.kitsu.ui.components.miniplayer

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.lineTitle
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.components.common.MiniSeekBar
import dev.loklifay.kitsu.ui.components.common.accentOr
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.lucideFilled
import dev.loklifay.kitsu.ui.components.common.outputModeIcon
import dev.loklifay.kitsu.ui.components.common.outputModeLabel
import dev.loklifay.kitsu.ui.components.common.pinnedLine
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerHost
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.LocalLargeControls
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.NON_TEXT_CONTRAST_RATIO
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.theme.withContrastAgainst
import dev.loklifay.kitsu.util.formatDuration
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.flow.collectLatest

private val SWIPE_THRESHOLD = 36.dp
private val SWIPE_VERTICAL_THRESHOLD = 30.dp
private val DRAG_LIMIT = 48.dp
private const val SCALE_DRAG_PX = 20f
private const val SWIPE_SCALE = 0.97f
private val RUBBER_BAND_SPRING = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessLow,
)
private val ART_CORNER = 10.dp

/** Eases the finger's travel so the bar approaches [limit] but never passes it. */
private fun rubberBand(drag: Float, limit: Float): Float = sign(drag) * limit * (1f - exp(-abs(drag) / limit))

/** Draws nothing without a current track. The caller animates it in and out, so screen padding stays in step. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(
    playbackState: PlaybackState,
    positionMs: () -> Long,
    artworkColors: ArtworkColors,
    onExpandClick: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    modifier: Modifier = Modifier,
    style: String = "standard",
    castingDevice: String? = null,
    /** Shown beside the artist while the output is not in processing mode. */
    outputMode: OutputMode = OutputMode.PROCESSING,
    visualizerSensitivity: Int = 70,
    onLongPress: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    onSeek: ((Float) -> Unit)? = null,
    onExpandDrag: ((upwardPx: Float) -> Unit)? = null,
    onExpandRelease: ((upwardVelocityPx: Float) -> Unit)? = null,
    artworkModifier: (corner: Dp) -> Modifier = { Modifier },
    /** The buttons beside the caption; null shows what [style] shows by itself. */
    buttons: List<MiniPlayerButton>? = null,
    classicalTitles: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    visualizer: @Composable (accentColor: Color, modifier: Modifier) -> Unit = { accent, slotModifier ->
        VisualizerHost(
            style = VisualizerStyle.BARS,
            accentColor = accent,
            modifier = slotModifier,
            sensitivity = visualizerSensitivity,
            compact = true,
        )
    },
) {
    val track = playbackState.currentTrack ?: return
    val shownButtons = buttons ?: defaultMiniPlayerButtons(style)

    var horizontalDrag by remember { mutableFloatStateOf(0f) }
    // The caption slides the way the last swipe went, forward otherwise.
    var slideForward by remember { mutableStateOf(true) }
    // Upward drags go to the rising player when there is one; the bar itself moves only slightly, with resistance.
    var verticalDrag by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val dragLimitPx = with(density) { DRAG_LIMIT.toPx() }
    val swipePx = with(density) { SWIPE_THRESHOLD.toPx() }
    val verticalSwipePx = with(density) { SWIPE_VERTICAL_THRESHOLD.toPx() }
    val followsPlayer = onExpandDrag != null

    // The drag is read only in graphicsLayer/offset, so a moving finger does not recompose the bar.
    val animatedOffsetX = remember { Animatable(0f) }
    val animatedOffsetY = remember { Animatable(0f) }
    val swipeScale = remember { Animatable(1f) }
    val decorates = currentMotion().decorates
    LaunchedEffect(dragLimitPx) {
        snapshotFlow { rubberBand(horizontalDrag, dragLimitPx) }
            .collectLatest { animatedOffsetX.animateTo(it, RUBBER_BAND_SPRING) }
    }
    LaunchedEffect(dragLimitPx, followsPlayer) {
        snapshotFlow {
            rubberBand(if (followsPlayer) verticalDrag.coerceAtLeast(0f) else verticalDrag, dragLimitPx)
        }.collectLatest { animatedOffsetY.animateTo(it, RUBBER_BAND_SPRING) }
    }
    LaunchedEffect(decorates) {
        snapshotFlow { if (decorates && abs(horizontalDrag) > SCALE_DRAG_PX) SWIPE_SCALE else 1f }
            .collectLatest { swipeScale.animateTo(it, spring(stiffness = Spring.StiffnessMedium)) }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = swipeScale.value
                scaleY = swipeScale.value
                translationY = animatedOffsetY.value
            }
            .offset { IntOffset(animatedOffsetX.value.roundToInt(), 0) },
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        val nextLabel = stringResource(R.string.player_next)
        val previousLabel = stringResource(R.string.player_previous)
        val sourceLabel = stringResource(R.string.mini_player_open_source)
        val expandLabel = stringResource(R.string.mini_player_open)
        Column(
            modifier = Modifier
                .combinedClickable(
                    onClick = onExpandClick,
                    onClickLabel = expandLabel,
                    onLongClick = onLongPress,
                    onLongClickLabel = sourceLabel.takeIf { onLongPress != null },
                )
                // TalkBack cannot swipe, so the same moves are offered as actions.
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(nextLabel) {
                            onNext()
                            true
                        },
                        CustomAccessibilityAction(previousLabel) {
                            onPrevious()
                            true
                        },
                        onLongPress?.let {
                            CustomAccessibilityAction(sourceLabel) {
                                it()
                                true
                            }
                        },
                    )
                }
                .pointerInput(swipePx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                horizontalDrag < -swipePx -> {
                                    slideForward = true
                                    onNext()
                                }

                                horizontalDrag > swipePx -> {
                                    slideForward = false
                                    onPrevious()
                                }
                            }
                            horizontalDrag = 0f
                        },
                        onDragCancel = { horizontalDrag = 0f },
                        onHorizontalDrag = { _, delta -> horizontalDrag += delta },
                    )
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        verticalDrag += delta
                        onExpandDrag?.invoke((-verticalDrag).coerceAtLeast(0f))
                    },
                    onDragStopped = { velocity ->
                        when {
                            followsPlayer && verticalDrag < 0f -> onExpandRelease?.invoke(-velocity)
                            verticalDrag < -verticalSwipePx -> onExpandClick()
                            verticalDrag > verticalSwipePx -> onDismiss?.invoke()
                        }
                        verticalDrag = 0f
                    },
                ),
        ) {
            val progressColor = artworkColors.accentOr(MaterialTheme.colorScheme.primary)
                .withContrastAgainst(MaterialTheme.colorScheme.surfaceContainerHigh, NON_TEXT_CONTRAST_RATIO)
            // Position is read lazily so the ~4×/sec ticks refresh only the progress strip or seek bar.
            val durationMs = playbackState.durationMs
            val progressFraction = {
                if (durationMs > 0) (positionMs().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            }
            if (onSeek != null) {
                MiniSeekBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onSeek = { position -> if (durationMs > 0) onSeek(position.toFloat() / durationMs) },
                    activeColor = progressColor,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(
                    progress = progressFraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    color = progressColor,
                    trackColor = Color.Transparent,
                )
            }

            val buttonRow: @Composable () -> Unit = {
                MiniButtons(
                    buttons = shownButtons,
                    playbackState = playbackState,
                    isFavorite = track.isFavorite,
                    onPlayPause = onPlayPause,
                    onNext = {
                        slideForward = true
                        onNext()
                    },
                    onPrevious = {
                        slideForward = false
                        onPrevious()
                    },
                    onToggleFavorite = onToggleFavorite,
                )
            }
            val largeControls = LocalLargeControls.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 12.dp,
                        vertical = when {
                            style == "minimal" && largeControls -> 12.dp
                            style == "minimal" -> 8.dp
                            largeControls -> 10.dp
                            else -> 6.dp
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (style == "minimal") 8.dp else 10.dp),
            ) {
                if (style != "minimal") {
                    MiniArtwork(track.artworkUri, if (largeControls) 48.dp else 40.dp, artworkModifier)
                }
                SlidingCaption(track = track, forward = slideForward, modifier = Modifier.weight(1f)) { shown ->
                    if (style == "minimal") {
                        MinimalCaption(shown, castingDevice, outputMode, classicalTitles)
                    } else {
                        MiniCaption(
                            track = shown,
                            castingDevice = castingDevice,
                            outputMode = outputMode,
                            classicalTitles = classicalTitles,
                        ) {
                            if (style == "extended") {
                                MiniTimeLabel(positionMs = positionMs, durationMs = playbackState.durationMs)
                            }
                        }
                    }
                }
                buttonRow()
            }

            if (style == "visualizer") {
                visualizer(progressColor, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
        }
    }
}

@Composable
private fun SlidingCaption(
    track: Track,
    forward: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (Track) -> Unit,
) {
    val motion = currentMotion()
    AnimatedContent(
        targetState = track,
        contentKey = { it.id },
        transitionSpec = {
            val direction = if (forward) 1 else -1
            motion.enter(slideInHorizontally { width -> direction * width / 2 } + fadeIn()) togetherWith
                motion.exit(slideOutHorizontally { width -> -direction * width / 2 } + fadeOut())
        },
        modifier = modifier.clipToBounds(),
        label = "mini_caption",
    ) { shown -> content(shown) }
}

@Composable
private fun MinimalCaption(track: Track, castingDevice: String?, outputMode: OutputMode, classicalTitles: Boolean) {
    val captionStyle = MaterialTheme.typography.bodyMedium
    Row(verticalAlignment = Alignment.CenterVertically) {
        PathBadge(castingDevice, outputMode, Modifier.padding(end = 8.dp))
        Text(
            text = "${track.lineTitle(classicalTitles)} — ${artistLabel(track.artist)}",
            style = captionStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pinnedLine(captionStyle),
        )
    }
}

@Composable
private fun MiniButtons(
    buttons: List<MiniPlayerButton>,
    playbackState: PlaybackState,
    isFavorite: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val largeControls = LocalLargeControls.current
    val playIconSize = if (largeControls) 36.dp else 28.dp
    val skipIconSize = if (largeControls) 32.dp else 24.dp
    buttons.forEach { button ->
        when (button) {
            MiniPlayerButton.PLAY_PAUSE -> MiniPlayPauseButton(
                isPlaying = playbackState.isPlaying,
                onPlayPause = onPlayPause,
                iconSize = playIconSize,
            )

            MiniPlayerButton.NEXT ->
                MiniSkipButton(Lucide.drawable.lucide_ic_skip_forward, R.string.player_next, skipIconSize, onNext)

            MiniPlayerButton.PREVIOUS ->
                MiniSkipButton(Lucide.drawable.lucide_ic_skip_back, R.string.player_previous, skipIconSize, onPrevious)

            MiniPlayerButton.FAVORITE -> IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) {
                        lucideFilled(Lucide.drawable.lucide_ic_heart)
                    } else {
                        lucide(Lucide.drawable.lucide_ic_heart)
                    },
                    contentDescription = stringResource(
                        if (isFavorite) R.string.player_remove_favorite else R.string.player_add_favorite,
                    ),
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    modifier = Modifier.size(skipIconSize),
                )
            }
        }
    }
}

@Composable
private fun MiniPlayPauseButton(isPlaying: Boolean, onPlayPause: () -> Unit, iconSize: Dp) {
    IconButton(onClick = onPlayPause) {
        Crossfade(
            targetState = isPlaying,
            animationSpec = tween(if (currentMotion() == MotionLevel.OFF) 0 else PLAY_PAUSE_FADE_MS),
            label = "mini_play_pause",
        ) { playing ->
            Icon(
                imageVector = lucideFilled(
                    if (playing) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play,
                ),
                contentDescription = stringResource(if (playing) R.string.player_pause else R.string.player_play),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun MiniSkipButton(@DrawableRes icon: Int, @StringRes label: Int, iconSize: Dp, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = lucideFilled(icon),
            contentDescription = stringResource(label),
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Decorative: the adjacent caption names the track. A track without art gets a note glyph. */
@Composable
private fun MiniArtwork(artworkUri: String?, size: Dp, artworkModifier: (corner: Dp) -> Modifier) {
    Crossfade(
        targetState = artworkUri,
        animationSpec = tween(if (currentMotion() == MotionLevel.OFF) 0 else ART_FADE_MS),
        label = "mini_player_art",
    ) { uri ->
        Box(
            modifier = artworkModifier(ART_CORNER)
                .size(size)
                .clip(RoundedCornerShape(ART_CORNER))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (uri == null) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_music),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size / 2),
                )
            } else {
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Both lines are pinned so a fallback font on the title cannot shift the panel's text. */
@Composable
private fun MiniCaption(
    track: Track,
    castingDevice: String?,
    outputMode: OutputMode,
    classicalTitles: Boolean,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit = {},
) {
    val titleStyle = MaterialTheme.typography.bodyMedium
    val artistStyle = MaterialTheme.typography.bodySmall
    Column(modifier = modifier) {
        Text(
            text = track.lineTitle(classicalTitles),
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.pinnedLine(titleStyle),
        )
        Row(modifier = Modifier.pinnedLine(artistStyle), verticalAlignment = Alignment.CenterVertically) {
            PathBadge(castingDevice, outputMode, Modifier.padding(end = 6.dp))
            Text(
                text = artistLabel(track.artist),
                style = artistStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        footer()
    }
}

/** Casting wins over the output mode because the local path is idle then. Sized to the caption line. */
@Composable
private fun PathBadge(castingDevice: String?, outputMode: OutputMode, modifier: Modifier = Modifier) {
    when {
        castingDevice != null -> CaptionBadge(
            icon = Lucide.drawable.lucide_ic_cast,
            text = castingDevice,
            description = stringResource(R.string.cast_playing_on, castingDevice),
            modifier = modifier,
        )

        !outputMode.processes -> {
            val label = outputModeLabel(outputMode)
            CaptionBadge(
                icon = outputModeIcon(outputMode),
                text = label,
                description = stringResource(R.string.output_mode_badge, label),
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun CaptionBadge(@DrawableRes icon: Int, text: String, description: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = BADGE_ALPHA))
            .padding(horizontal = 6.dp),
    ) {
        Icon(
            imageVector = lucide(icon),
            contentDescription = description,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(12.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = BADGE_TEXT_MAX_WIDTH),
        )
    }
}

@Composable
private fun MiniTimeLabel(positionMs: () -> Long, durationMs: Long) {
    // Reads the position here so only this label refreshes on the ~4×/sec ticks.
    Text(
        text = "${positionMs().formatDuration()} / ${durationMs.formatDuration()}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private const val BADGE_ALPHA = 0.16f
private const val PLAY_PAUSE_FADE_MS = 200
private const val ART_FADE_MS = 250
private val BADGE_TEXT_MAX_WIDTH = 96.dp

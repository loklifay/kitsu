package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.classicalTitle
import dev.loklifay.kitsu.ui.FrameSteps
import dev.loklifay.kitsu.ui.components.common.pinnedLine
import dev.loklifay.kitsu.ui.theme.currentMotion
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Fixes the box one line occupies, which `Trim.Both` would leave to the resolved font's raw metrics. */
private val PINNED_LINE_HEIGHT = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/** The album when the track has one, else its folder; label and destination are one value. */
data class TrackOrigin(val label: String, val onClick: (() -> Unit)?)

/** Null lambdas (the carousel's neighbours) give a label without a click. */
fun trackOrigin(
    track: Track?,
    onNavigateToAlbum: ((Long) -> Unit)?,
    onNavigateToFolder: ((Long) -> Unit)?,
    classical: Boolean = false,
): TrackOrigin? {
    track ?: return null
    // Under a movement the line names its work; a tap still opens the album the work is on.
    val work = track.extended.classicalTitle?.takeIf { classical }?.work
    val album = work ?: track.album?.takeIf { it.isNotBlank() }
    if (album != null) return TrackOrigin(album, originClick(track.albumId, onNavigateToAlbum))
    val folder = File(track.filePath).parentFile?.name?.takeIf { it.isNotBlank() } ?: return null
    return TrackOrigin(folder, originClick(track.folderId, onNavigateToFolder))
}

private fun originClick(id: Long?, navigate: ((Long) -> Unit)?): (() -> Unit)? =
    if (id != null && navigate != null) ({ navigate(id) }) else null

@Composable
fun PlayerTrackInfo(
    title: String,
    artist: String,
    origin: TrackOrigin?,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
    onArtistClick: (() -> Unit)? = null,
) {
    val titleStyle = MaterialTheme.typography.headlineSmall.copy(
        fontWeight = FontWeight.Bold,
        lineHeightStyle = PINNED_LINE_HEIGHT,
    )
    val subtitleStyle = MaterialTheme.typography.bodyLarge.copy(lineHeightStyle = PINNED_LINE_HEIGHT)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InfiniteMarquee(
            text = title,
            textColor = textColor,
            textStyle = titleStyle,
            modifier = Modifier.pinnedLine(titleStyle),
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pinnedLine(subtitleStyle),
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = artist,
                style = subtitleStyle,
                color = textColor.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = (
                    if (onArtistClick != null) {
                        Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.action_go_to_artist),
                            onClick = onArtistClick,
                        )
                    } else {
                        Modifier
                    }
                    )
                    .then(if (origin != null) Modifier.weight(1f, fill = false) else Modifier)
                    .alignByBaseline(),
            )
            if (origin != null) {
                Text(
                    text = " \u00B7 ",
                    style = subtitleStyle,
                    color = textColor.copy(alpha = 0.5f),
                    modifier = Modifier.alignByBaseline(),
                )
                Text(
                    text = origin.label,
                    style = subtitleStyle,
                    color = textColor.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = (
                        origin.onClick?.let { Modifier.clickable(role = Role.Button, onClick = it) } ?: Modifier
                        )
                        .alignByBaseline(),
                )
            }
        }
    }
}

/** Offset wrapped into `(-segmentWidth, 0]` so the three copies read as one loop; speed is time-driven. */
internal fun marqueeOffset(offset: Float, speedPxPerSec: Float, frameDeltaNanos: Long, segmentWidth: Float): Float {
    if (segmentWidth <= 0f) return offset
    val moved = offset - speedPxPerSec * (frameDeltaNanos.coerceAtLeast(0L) / NANOS_PER_SECOND)
    if (moved > -segmentWidth) return moved
    val wrapped = moved.mod(segmentWidth)
    return if (wrapped == 0f) 0f else wrapped - segmentWidth
}

private const val NANOS_PER_SECOND = 1_000_000_000f
private const val MARQUEE_START_DELAY_MS = 800L

/** A finger on the text holds it still and a drag takes over; auto-scroll resumes shortly after release. */
@Composable
private fun InfiniteMarquee(
    text: String,
    textColor: Color,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    gapDp: Int = 64,
    speedDpPerSec: Float = 36f,
) {
    val density = LocalDensity.current
    val gapPx = with(density) { gapDp.dp.toPx() }
    val speedPx = with(density) { speedDpPerSec.dp.toPx() }

    var offset by remember { mutableFloatStateOf(0f) }
    var segmentWidth by remember { mutableFloatStateOf(0f) }
    var containerWidth by remember { mutableFloatStateOf(0f) }

    var userScrolling by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var releaseToken by remember { mutableIntStateOf(0) }

    // Reduced motion keeps a long title still and cut short, like any other line.
    val needsScroll = currentMotion().decorates && segmentWidth > 0 && (segmentWidth - gapPx) > containerWidth

    LaunchedEffect(text) {
        offset = 0f
        userScrolling = false
    }

    LaunchedEffect(releaseToken) {
        if (userScrolling && releaseToken > 0) {
            delay(1500L)
            userScrolling = false
        }
    }

    // The frame clock, not delay(16): Compose pauses it with the window's lifecycle, and the real delta keeps the
    // speed independent of refresh rate.
    LaunchedEffect(userScrolling, pressed, segmentWidth, needsScroll) {
        if (userScrolling || pressed || !needsScroll) return@LaunchedEffect
        delay(MARQUEE_START_DELAY_MS)
        var previousFrameNanos = 0L
        var pendingNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (previousFrameNanos != 0L) pendingNanos += frameNanos - previousFrameNanos
                previousFrameNanos = frameNanos
                if (FrameSteps.isStep(frameNanos)) {
                    offset = marqueeOffset(offset, speedPx, pendingNanos, segmentWidth)
                    pendingNanos = 0L
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            // Three moving copies would be read three times by TalkBack.
            .clearAndSetSemantics { contentDescription = text }
            .onGloballyPositioned { containerWidth = it.size.width.toFloat() }
            .then(
                if (needsScroll) {
                    Modifier
                        .pointerInput(Unit) {
                            // Watches without consuming, so the drag below still sees every change.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                pressed = true
                                try {
                                    do {
                                        val event = awaitPointerEvent()
                                    } while (event.changes.any { it.pressed })
                                } finally {
                                    pressed = false
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { userScrolling = true },
                                onDragEnd = { releaseToken++ },
                                onDragCancel = { releaseToken++ },
                                onHorizontalDrag = { _, dragAmount ->
                                    offset += dragAmount
                                    if (segmentWidth > 0) {
                                        while (offset <= -segmentWidth) offset += segmentWidth
                                        while (offset > 0f) offset -= segmentWidth
                                    }
                                },
                            )
                        }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!needsScroll && segmentWidth > 0) {
            Text(
                text = text,
                style = textStyle,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Always composed, so the segment is measured; placed only while it scrolls, by moving a layer.
        Row(
            modifier = Modifier
                .graphicsLayer { translationX = if (needsScroll) offset.roundToInt().toFloat() else 0f }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        constraints.copy(maxWidth = androidx.compose.ui.unit.Constraints.Infinity),
                    )
                    layout(constraints.maxWidth, placeable.height) {
                        if (needsScroll) {
                            placeable.place(0, 0)
                        } else if (segmentWidth == 0f) {
                            // Off-screen until the first pass has measured the segment.
                            placeable.place(-99999, 0)
                        }
                    }
                },
        ) {
            repeat(3) { i ->
                Text(
                    text = text,
                    style = textStyle,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = if (i == 0) {
                        Modifier.onGloballyPositioned {
                            segmentWidth = it.size.width.toFloat() + gapPx
                        }
                    } else {
                        Modifier
                    },
                )
                Spacer(Modifier.width(gapDp.dp))
            }
        }
    }
}

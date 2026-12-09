package dev.loklifay.kitsu.ui.screens.trim

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.TrimEditorState
import dev.loklifay.kitsu.ui.viewmodels.TrimHandle
import dev.loklifay.kitsu.util.formatDuration
import kotlin.math.abs
import kotlin.math.max

private sealed interface Grip {
    data class Edge(val handle: TrimHandle) : Grip
    data object Playhead : Grip
    data object View : Grip
}

/**
 * Two fingers pinch and slide; one finger drags the edge or playhead it landed on (an edge let go beside a pause
 * settles into it). [peaks] is the fine waveform; [state]'s coarse one draws until then.
 */
@Composable
@Suppress("LongParameterList", "LongMethod")
internal fun TrimWaveform(
    state: TrimEditorState,
    peaks: FloatArray?,
    previewing: Boolean,
    playheadMs: () -> Long,
    onSelect: (TrimHandle) -> Unit,
    onMove: (TrimHandle, Long) -> Unit,
    onMoveEnd: (TrimHandle) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationMs = state.durationMs.coerceAtLeast(1)
    var viewport by remember(durationMs) { mutableStateOf(WaveformViewport.whole(durationMs)) }
    val coarseLevels = remember(state.waveform) { state.waveform?.toFloatArray() }
    val levels = peaks ?: coarseLevels
    val colors = MaterialTheme.colorScheme
    val palette = WavePalette(
        kept = colors.primary,
        dimmed = colors.onSurfaceVariant.copy(alpha = DIMMED_ALPHA),
        cut = colors.error,
        handle = colors.onSurface,
    )
    val latestState by rememberUpdatedState(state)
    val callbacks by rememberUpdatedState(WaveCallbacks(onSelect, onMove, onMoveEnd, onSeek))
    val latestPlayhead by rememberUpdatedState(playheadMs)

    // A playing preview is followed when it walks off a zoomed-in view.
    LaunchedEffect(durationMs, previewing) {
        if (!previewing) return@LaunchedEffect
        snapshotFlow { latestPlayhead() }.collect { ms ->
            if (ms >= 0) viewport = viewport.following(ms, durationMs)
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(KitsuRadius.XXL))
            .background(colors.surfaceContainerHigh)
            .padding(top = 12.dp, bottom = 4.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(WAVE_HEIGHT)
                .padding(horizontal = 12.dp)
                .pointerInput(durationMs) {
                    waveGestures(
                        viewport = { viewport },
                        onViewport = { viewport = it },
                        state = { latestState },
                        playheadMs = { latestPlayhead() },
                        callbacks = { callbacks },
                    )
                },
        ) {
            val view = viewport
            fun x(ms: Long) = view.xOf(ms, size.width)
            if (levels != null) drawLevels(levels, durationMs, view, state, palette)
            state.cuts.forEach { cut ->
                drawRect(
                    color = palette.cut.copy(alpha = CUT_FILL_ALPHA),
                    topLeft = Offset(x(cut.first), 0f),
                    size = Size(x(cut.last) - x(cut.first), size.height),
                )
            }
            drawHandle(x(state.startMs), palette.handle, selected = state.selected == TrimHandle.Start)
            drawHandle(x(state.endMs), palette.handle, selected = state.selected == TrimHandle.End)
            state.cuts.forEachIndexed { index, cut ->
                drawHandle(x(cut.first), palette.cut, selected = state.selected == TrimHandle.CutStart(index))
                drawHandle(x(cut.last), palette.cut, selected = state.selected == TrimHandle.CutEnd(index))
            }
            val head = playheadMs()
            if (head >= 0) drawPlayhead(x(head), palette.kept)
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            AxisLabel(viewport.startMs.formatDuration(), Modifier.align(Alignment.CenterStart))
            PreviewClock(positionMs = playheadMs, modifier = Modifier.align(Alignment.Center))
            AxisLabel(viewport.endMs.formatDuration(), Modifier.align(Alignment.CenterEnd))
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            IconButton(onClick = { viewport = viewport.zoomedBy(1 / ZOOM_STEP, playheadMs(), durationMs) }) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_zoom_out),
                    contentDescription = stringResource(R.string.trim_zoom_out),
                    modifier = Modifier.size(18.dp),
                )
            }
            TrackMap(
                levels = coarseLevels,
                state = state,
                viewport = viewport,
                palette = palette,
                onCentre = { viewport = viewport.centredOn(it, durationMs) },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { viewport = viewport.zoomedBy(ZOOM_STEP, playheadMs(), durationMs) }) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_zoom_in),
                    contentDescription = stringResource(R.string.trim_zoom_in),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private class WavePalette(val kept: Color, val dimmed: Color, val cut: Color, val handle: Color)

private class WaveCallbacks(
    val onSelect: (TrimHandle) -> Unit,
    val onMove: (TrimHandle, Long) -> Unit,
    val onMoveEnd: (TrimHandle) -> Unit,
    val onSeek: (Long) -> Unit,
)

private fun WaveformViewport.zoomedBy(factor: Float, playheadMs: Long, durationMs: Long): WaveformViewport {
    val focus = if (playheadMs in startMs..endMs) playheadMs else startMs + spanMs / 2
    return zoomed(factor, focus, durationMs)
}

private suspend fun PointerInputScope.waveGestures(
    viewport: () -> WaveformViewport,
    onViewport: (WaveformViewport) -> Unit,
    state: () -> TrimEditorState,
    playheadMs: () -> Long,
    callbacks: () -> WaveCallbacks,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val current = state()
        if (current.durationMs <= 0) return@awaitEachGesture
        val width = size.width.toFloat()
        val grip = gripAt(down.position.x, width, GRIP_RADIUS.toPx(), viewport(), current, playheadMs())
        val gesture = WaveGesture(grip, down.position.x, width, viewConfiguration.touchSlop, current.durationMs)
        do {
            val event = awaitPointerEvent()
        } while (gesture.onEvent(event, viewport, onViewport, callbacks()))
    }
}

/** One gesture from first touch to last lift: a pinch, a drag of what [grip] holds, a tap, or a vertical scroll. */
private class WaveGesture(
    private val grip: Grip,
    private val downX: Float,
    private val width: Float,
    private val slop: Float,
    private val durationMs: Long,
) {
    private var dragging = false
    private var pinching = false
    private var travelX = 0f
    private var travelY = 0f

    fun onEvent(
        event: PointerEvent,
        viewport: () -> WaveformViewport,
        onViewport: (WaveformViewport) -> Unit,
        callbacks: WaveCallbacks,
    ): Boolean {
        val pressed = event.changes.filter { it.pressed }
        return when {
            pressed.isEmpty() -> {
                lift(event.changes.firstOrNull()?.position?.x ?: downX, viewport(), callbacks)
                false
            }

            pressed.size >= 2 -> {
                pinching = true
                pinch(event, viewport(), onViewport)
                true
            }

            pinching -> true

            else -> move(pressed.first(), viewport(), onViewport, callbacks)
        }
    }

    private fun lift(x: Float, view: WaveformViewport, callbacks: WaveCallbacks) {
        when {
            pinching -> Unit
            dragging -> if (grip is Grip.Edge) callbacks.onMoveEnd(grip.handle)
            grip is Grip.Edge -> callbacks.onSelect(grip.handle)
            else -> callbacks.onSeek(view.msAt(x, width))
        }
    }

    private fun pinch(event: PointerEvent, view: WaveformViewport, onViewport: (WaveformViewport) -> Unit) {
        val focus = view.msAt(event.calculateCentroid().x, width)
        val zoomed = view.zoomed(event.calculateZoom(), focus, durationMs)
        val shift = -(event.calculatePan().x / width * zoomed.spanMs).toLong()
        onViewport(zoomed.panned(shift, durationMs))
        event.changes.forEach { it.consume() }
    }

    /** False when the move turns out to be the screen scrolling. */
    private fun move(
        change: PointerInputChange,
        view: WaveformViewport,
        onViewport: (WaveformViewport) -> Unit,
        callbacks: WaveCallbacks,
    ): Boolean {
        if (!dragging) {
            travelX += change.positionChange().x
            travelY += change.positionChange().y
            if (abs(travelY) > slop && abs(travelY) > abs(travelX)) return false
            dragging = abs(travelX) > slop
        }
        if (dragging) {
            val ms = view.msAt(change.position.x, width)
            when (grip) {
                is Grip.Edge -> callbacks.onMove(grip.handle, ms)

                Grip.Playhead -> callbacks.onSeek(ms)

                Grip.View -> if (view.isZoomedIn(durationMs)) {
                    onViewport(view.panned(-(change.positionChange().x / width * view.spanMs).toLong(), durationMs))
                }
            }
            change.consume()
        }
        return true
    }
}

/** Out of reach of everything, a zoomed view is dragged; at full width the nearest edge is taken. */
@Suppress("LongParameterList")
private fun gripAt(
    x: Float,
    width: Float,
    reach: Float,
    view: WaveformViewport,
    state: TrimEditorState,
    playheadMs: Long,
): Grip {
    val grips = buildList {
        add(Grip.Edge(TrimHandle.Start) to state.startMs)
        add(Grip.Edge(TrimHandle.End) to state.endMs)
        state.cuts.forEachIndexed { index, cut ->
            add(Grip.Edge(TrimHandle.CutStart(index)) to cut.first)
            add(Grip.Edge(TrimHandle.CutEnd(index)) to cut.last)
        }
        if (playheadMs >= 0) add(Grip.Playhead to playheadMs)
    }
    val nearest = grips.minBy { abs(view.xOf(it.second, width) - x) }
    return when {
        abs(view.xOf(nearest.second, width) - x) <= reach -> nearest.first
        view.isZoomedIn(state.durationMs) -> Grip.View
        else -> grips.filter { it.first is Grip.Edge }.minBy { abs(view.xOf(it.second, width) - x) }.first
    }
}

@Suppress("LongParameterList")
private fun DrawScope.drawLevels(
    levels: FloatArray,
    durationMs: Long,
    view: WaveformViewport,
    state: TrimEditorState,
    palette: WavePalette,
) {
    val step = BAR_STEP.toPx()
    val count = (size.width / step).toInt().coerceAtLeast(1)
    val barWidth = step * BAR_FILL
    val middle = size.height / 2
    for (bar in 0 until count) {
        val fromMs = view.startMs + view.spanMs * bar / count
        val toMs = view.startMs + view.spanMs * (bar + 1) / count
        val from = (fromMs * levels.size / durationMs).toInt().coerceIn(0, levels.lastIndex)
        val to = (toMs * levels.size / durationMs).toInt().coerceIn(from, levels.lastIndex)
        var level = 0f
        for (index in from..to) level = max(level, levels[index])
        val centreMs = (fromMs + toMs) / 2
        val color = when {
            centreMs < state.startMs || centreMs > state.endMs -> palette.dimmed
            state.cuts.any { centreMs in it } -> palette.cut.copy(alpha = DIMMED_ALPHA)
            else -> palette.kept
        }
        val half = size.height * BAR_HEIGHT_SHARE * level.coerceIn(MIN_LEVEL, 1f) / 2
        drawRoundRect(
            color = color,
            topLeft = Offset(bar * step + (step - barWidth) / 2, middle - half),
            size = Size(barWidth, half * 2),
            cornerRadius = CornerRadius(barWidth / 2),
        )
    }
}

private fun DrawScope.drawHandle(x: Float, color: Color, selected: Boolean) {
    if (x < -KNOB_OVERHANG.toPx() || x > size.width + KNOB_OVERHANG.toPx()) return
    val width = (if (selected) 3.dp else 2.dp).toPx()
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = width)
    val knob = (if (selected) 8.dp else 6.dp).toPx()
    drawCircle(color, radius = knob, center = Offset(x, size.height - knob))
    drawCircle(color, radius = knob, center = Offset(x, knob))
}

/** The accent-coloured flag keeps the playhead distinct from an edge. */
private fun DrawScope.drawPlayhead(x: Float, color: Color) {
    if (x < 0f || x > size.width) return
    drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
    val flag = 7.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(x - flag, 0f),
        size = Size(flag * 2, flag * 2),
        cornerRadius = CornerRadius(flag / 2),
    )
}

@Composable
@Suppress("LongParameterList")
private fun TrackMap(
    levels: FloatArray?,
    state: TrimEditorState,
    viewport: WaveformViewport,
    palette: WavePalette,
    onCentre: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val frame = MaterialTheme.colorScheme.primary
    val centre by rememberUpdatedState(onCentre)
    val duration = state.durationMs.coerceAtLeast(1)
    Canvas(
        modifier = modifier
            .height(MAP_HEIGHT)
            .clip(RoundedCornerShape(MAP_CORNER))
            .pointerInput(duration) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    centre((down.position.x / size.width * duration).toLong())
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.pressed } ?: break
                        centre((change.position.x / size.width * duration).toLong())
                        change.consume()
                    }
                }
            },
    ) {
        if (levels != null) {
            drawLevels(levels, duration, WaveformViewport.whole(duration), state, palette)
        }
        // Kept half a stroke inside the map: at full width the clip would cut the frame's corners.
        val stroke = FRAME_STROKE.toPx()
        val inset = stroke / 2
        val left = (size.width * viewport.startMs / duration).coerceAtLeast(inset)
        val right = (size.width * viewport.endMs / duration).coerceAtMost(size.width - inset)
        drawRoundRect(
            color = frame,
            topLeft = Offset(left, inset),
            size = Size((right - left).coerceAtLeast(stroke * 2), size.height - stroke),
            cornerRadius = CornerRadius(MAP_CORNER.toPx() - inset),
            style = Stroke(width = stroke),
        )
    }
}

@Composable
private fun AxisLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** A leaf of its own, so the preview's tick recomposes this text and nothing around it. */
@Composable
private fun PreviewClock(positionMs: () -> Long, modifier: Modifier = Modifier) {
    val position = positionMs()
    Text(
        text = if (position >= 0) position.trimTime() else "",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = modifier,
    )
}

private val WAVE_HEIGHT = 168.dp
private val MAP_HEIGHT = 28.dp
private val MAP_CORNER = KitsuRadius.S
private val FRAME_STROKE = 1.5.dp
private val GRIP_RADIUS = 24.dp
private val BAR_STEP = 3.dp
private val KNOB_OVERHANG = 8.dp
private const val ZOOM_STEP = 2f
private const val BAR_FILL = 0.6f
private const val BAR_HEIGHT_SHARE = 0.8f
private const val MIN_LEVEL = 0.04f
private const val DIMMED_ALPHA = 0.3f
private const val CUT_FILL_ALPHA = 0.12f

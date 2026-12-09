package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.ui.components.common.KitsuSwitch
import dev.loklifay.kitsu.ui.components.common.NumberWheelDialog
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Seconds of plain playback drawn on each side of the longest fade, so even it has tracks to join. */
private const val MARGIN_SEC = 2f
private const val GRAPH_SAMPLES = 48
private const val FILL_ALPHA = 0.14f
private val GRAPH_HEIGHT = 132.dp

/** The crossfade card: opens to a graph of the real fade curve; the wheel is the exact and screen-reader path. */
@Composable
@Suppress("LongParameterList")
fun CrossfadeEditor(
    title: String,
    modeTitle: String,
    curveTitle: String,
    seamlessTitle: String,
    durationSec: Int,
    maxDurationSec: Int,
    mode: CrossfadeMode,
    curve: FadeCurve,
    keepsSeamlessJoints: Boolean,
    pausesAfterEachTrack: Boolean,
    onDurationChange: (Int) -> Unit,
    onModeChange: (CrossfadeMode) -> Unit,
    onCurveChange: (FadeCurve) -> Unit,
    onSeamlessJointsChange: (Boolean) -> Unit,
    onStopPausing: () -> Unit,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
    onTick: () -> Unit = {},
) {
    var draft by remember(durationSec) { mutableIntStateOf(durationSec) }
    var showWheel by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val playhead = remember { Animatable(0f) }
    val secLabel = stringResource(R.string.unit_sec)
    val valueText = if (draft == 0) stringResource(R.string.crossfade_off) else "$draft $secLabel"
    val summary = when {
        durationSec == 0 -> stringResource(R.string.crossfade_off)

        pausesAfterEachTrack -> stringResource(R.string.crossfade_paused_summary)

        else ->
            "$durationSec $secLabel · ${stringResource(mode.labelRes)} · ${stringResource(curve.labelRes)}"
    }

    ExpandableSettingsCard(
        title = title,
        summary = summary,
        icon = lucide(Lucide.drawable.lucide_ic_blend),
        innerTitles = listOf(modeTitle, curveTitle, seamlessTitle),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            AnimatedVisibility(
                visible = pausesAfterEachTrack,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                PausedNotice(onStopPausing = onStopPausing, modifier = Modifier.padding(bottom = 12.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.crossfade_length),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(KitsuRadius.S))
                        .clickable(
                            onClickLabel = stringResource(R.string.settings_enter_exact_value),
                            role = Role.Button,
                        ) { showWheel = true }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FadeGraph(
                durationSec = durationSec,
                draft = draft,
                maxDurationSec = maxDurationSec,
                curve = curve,
                playhead = { playhead.value },
                description = "$title: $valueText",
                onDraft = {
                    draft = it
                    onTick()
                },
                onCommit = onDurationChange,
            )
            AnimatedVisibility(
                visible = draft > 0,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    ListTitle(modeTitle)
                    OptionList(
                        options = CrossfadeMode.entries,
                        selected = mode,
                        label = { it.labelRes },
                        description = { it.descriptionRes },
                        onSelect = onModeChange,
                    )
                    AnimatedVisibility(
                        visible = mode == CrossfadeMode.EXCEPT_ALBUM || mode == CrossfadeMode.SMART,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        SeamlessJointsRow(
                            title = seamlessTitle,
                            checked = keepsSeamlessJoints,
                            onCheckedChange = onSeamlessJointsChange,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    ListTitle(curveTitle)
                    CurveList(selected = curve, onSelect = onCurveChange)
                    Spacer(modifier = Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = {
                            onPreview()
                            scope.launch {
                                playhead.snapTo(0f)
                                playhead.animateTo(1f, tween(draft * MILLIS_PER_SECOND, easing = LinearEasing))
                                playhead.snapTo(0f)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_circle_play),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.crossfade_preview))
                    }
                }
            }
        }
    }

    if (showWheel) {
        NumberWheelDialog(
            title = title,
            values = (0..maxDurationSec).toList(),
            initialValue = durationSec,
            confirmText = stringResource(R.string.action_save),
            onConfirm = {
                onDurationChange(it)
                showWheel = false
            },
            onDismiss = { showWheel = false },
            unitLabel = secLabel,
            onTick = onTick,
        )
    }
}

/** The graph with one tap-and-drag detector that leaves vertical moves to the list; [onCommit] fires on release. */
@Composable
@Suppress("LongParameterList")
private fun FadeGraph(
    durationSec: Int,
    draft: Int,
    maxDurationSec: Int,
    curve: FadeCurve,
    playhead: () -> Float,
    description: String,
    onDraft: (Int) -> Unit,
    onCommit: (Int) -> Unit,
) {
    val latestDraft by rememberUpdatedState(draft)
    val drafted by rememberUpdatedState(onDraft)
    val commit by rememberUpdatedState(onCommit)
    val shownDuration by animateFloatAsState(
        targetValue = draft.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "crossfade_width",
    )
    val outgoingColor = MaterialTheme.colorScheme.primary
    val incomingColor = MaterialTheme.colorScheme.tertiary
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    val playheadColor = MaterialTheme.colorScheme.onSurface

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(GRAPH_HEIGHT)
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .semantics { contentDescription = description }
            .pointerInput(maxDurationSec, durationSec) {
                fun secondsAt(x: Float): Int {
                    val secondsPerPx = (maxDurationSec + MARGIN_SEC * 2) / size.width
                    return (abs(x - size.width / 2f) * 2f * secondsPerPx).roundToInt().coerceIn(0, maxDurationSec)
                }
                fun update(x: Float) {
                    val seconds = secondsAt(x)
                    if (seconds != latestDraft) drafted(seconds)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (slop != null) {
                        update(slop.position.x)
                        horizontalDrag(slop.id) { change ->
                            update(change.position.x)
                            change.consume()
                        }
                        commit(latestDraft)
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed) {
                            update(up.position.x)
                            commit(latestDraft)
                        }
                    }
                }
            },
    ) {
        val span = maxDurationSec + MARGIN_SEC * 2
        val fadeWidth = size.width * shownDuration / span
        val fadeStart = (size.width - fadeWidth) / 2f
        drawGuides(guideColor)
        drawFade(curve, fadeStart, fadeWidth, outgoing = true, color = outgoingColor, inset = 14.dp)
        drawFade(curve, fadeStart, fadeWidth, outgoing = false, color = incomingColor, inset = 14.dp)
        val progress = playhead()
        if (progress > 0f && fadeWidth > 0f) {
            val x = fadeStart + fadeWidth * progress
            drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Why nothing fades right now, with the way out of it. */
@Composable
private fun PausedNotice(onStopPausing: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.crossfade_paused_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        TextButton(onClick = onStopPausing) {
            Text(stringResource(R.string.crossfade_paused_action))
        }
    }
}

/** The seamless-joint switch, a row in the same rounded block style as the lists around it. */
@Composable
private fun SeamlessJointsRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .settingsSearchTarget(title)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.crossfade_seamless_joints_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        KitsuSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ListTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.settingsSearchTarget(title).padding(bottom = 6.dp),
    )
}

/** The three curves one under another, each drawn in miniature beside its name and what it sounds like. */
@Composable
private fun CurveList(selected: FadeCurve, onSelect: (FadeCurve) -> Unit) {
    val outgoing = MaterialTheme.colorScheme.primary
    val incoming = MaterialTheme.colorScheme.tertiary
    OptionList(
        options = FadeCurve.entries,
        selected = selected,
        label = { it.labelRes },
        description = { it.descriptionRes },
        onSelect = onSelect,
    ) { entry ->
        Canvas(
            modifier = Modifier
                .size(width = CURVE_ICON_WIDTH, height = CURVE_ICON_HEIGHT)
                .clip(RoundedCornerShape(KitsuRadius.S))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            drawFade(entry, 0f, size.width, outgoing = true, color = outgoing, inset = 4.dp, stroke = 2.dp)
            drawFade(entry, 0f, size.width, outgoing = false, color = incoming, inset = 4.dp, stroke = 2.dp)
        }
        Spacer(modifier = Modifier.width(14.dp))
    }
}

/** A radio group as one rounded block: each row its name and what it means, the chosen one ticked. */
@Composable
@Suppress("LongParameterList")
private fun <T> OptionList(
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    description: (T) -> Int,
    onSelect: (T) -> Unit,
    leading: @Composable (T) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .selectableGroup(),
    ) {
        options.forEach { entry ->
            val isSelected = entry == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(entry) }
                    .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading(entry)
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(label(entry)), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(description(entry)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = lucide(Lucide.drawable.lucide_ic_check),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@get:StringRes
private val CrossfadeMode.labelRes: Int
    get() = when (this) {
        CrossfadeMode.ALWAYS -> R.string.crossfade_mode_always
        CrossfadeMode.SHUFFLE_ONLY -> R.string.crossfade_mode_shuffle
        CrossfadeMode.EXCEPT_ALBUM -> R.string.crossfade_mode_except_album
        CrossfadeMode.SMART -> R.string.crossfade_mode_smart
    }

@get:StringRes
private val CrossfadeMode.descriptionRes: Int
    get() = when (this) {
        CrossfadeMode.ALWAYS -> R.string.crossfade_mode_always_desc
        CrossfadeMode.SHUFFLE_ONLY -> R.string.crossfade_mode_shuffle_desc
        CrossfadeMode.EXCEPT_ALBUM -> R.string.crossfade_mode_except_album_desc
        CrossfadeMode.SMART -> R.string.crossfade_mode_smart_desc
    }

@get:StringRes
private val FadeCurve.labelRes: Int
    get() = when (this) {
        FadeCurve.EQUAL_POWER -> R.string.crossfade_curve_equal_power
        FadeCurve.LINEAR -> R.string.crossfade_curve_linear
        FadeCurve.S_CURVE -> R.string.crossfade_curve_s
    }

@get:StringRes
private val FadeCurve.descriptionRes: Int
    get() = when (this) {
        FadeCurve.EQUAL_POWER -> R.string.crossfade_curve_equal_power_desc
        FadeCurve.LINEAR -> R.string.crossfade_curve_linear_desc
        FadeCurve.S_CURVE -> R.string.crossfade_curve_s_desc
    }

private fun DrawScope.drawGuides(color: Color) {
    val dash = 4.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(color, Offset(x, size.height / 2f), Offset(x + dash, size.height / 2f), 1.dp.toPx())
        x += dash * 2
    }
}

/** One track's volume: flat before the fade, the curve across it, flat after; filled underneath. */
@Suppress("LongParameterList")
private fun DrawScope.drawFade(
    curve: FadeCurve,
    fadeStart: Float,
    fadeWidth: Float,
    outgoing: Boolean,
    color: Color,
    inset: Dp,
    stroke: Dp = 2.5.dp,
) {
    val top = inset.toPx()
    val bottom = size.height - inset.toPx()
    fun y(gain: Float) = bottom - (bottom - top) * gain
    val line = Path().apply {
        moveTo(0f, y(if (outgoing) 1f else 0f))
        lineTo(fadeStart, y(if (outgoing) 1f else 0f))
        for (i in 1..GRAPH_SAMPLES) {
            val progress = i.toFloat() / GRAPH_SAMPLES
            val gains = curve.gains(progress)
            lineTo(fadeStart + fadeWidth * progress, y(if (outgoing) gains.outgoing else gains.incoming))
        }
        lineTo(size.width, y(if (outgoing) 0f else 1f))
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(fill, color.copy(alpha = FILL_ALPHA))
    drawPath(line, color, style = Stroke(width = stroke.toPx(), cap = StrokeCap.Round))
}

private val CURVE_ICON_WIDTH = 44.dp
private val CURVE_ICON_HEIGHT = 30.dp
private const val MILLIS_PER_SECOND = 1000

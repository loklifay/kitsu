package dev.loklifay.kitsu.ui.screens.trim

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberNotificationPermission
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.settings.components.AnchoredSliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SliderAnchor
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.BatchTrimEvent
import dev.loklifay.kitsu.ui.viewmodels.BatchTrimSample
import dev.loklifay.kitsu.ui.viewmodels.BatchTrimViewModel
import dev.loklifay.kitsu.ui.viewmodels.tracksShorterThan
import dev.loklifay.kitsu.ui.viewmodels.tracksTooShort
import dev.loklifay.kitsu.util.formatDuration

/** The same cut for many tracks, run in the background; set in half seconds and previewable on any batch track. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchTrimSheet(
    trackIds: List<Long>,
    onDismiss: () -> Unit,
    viewModel: BatchTrimViewModel = hiltViewModel(key = BATCH_KEY),
) {
    val context = LocalContext.current
    var headSteps by rememberSaveable { mutableIntStateOf(0) }
    var tailSteps by rememberSaveable { mutableIntStateOf(0) }
    // A copy by default: a batch touches many files, so replacing them is opt-in.
    var mode by rememberSaveable { mutableStateOf(TrimMode.COPY) }
    val headMs = headSteps * STEP_MS
    val tailMs = tailSteps * STEP_MS
    val dismiss by rememberUpdatedState(onDismiss)
    val sample by viewModel.sample.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val libraryMinMs by viewModel.libraryMinMs.collectAsStateWithLifecycle()
    val previewing by viewModel.preview.playing.collectAsStateWithLifecycle()
    val playhead = viewModel.preview.positionMs.collectAsStateWithLifecycle()
    val askNotifications = rememberNotificationPermission()
    LaunchedEffect(trackIds) { viewModel.load(trackIds) }
    LaunchedEffect(headMs, tailMs) { viewModel.setCut(headMs, tailMs) }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    val consent = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onConsent(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BatchTrimEvent.NeedsPermission ->
                    consent.launch(IntentSenderRequest.Builder(event.intentSender).build())
                BatchTrimEvent.Started -> {
                    context.showToast(R.string.trim_batch_started, ToastType.SUCCESS)
                    dismiss()
                }
                BatchTrimEvent.NotStarted -> context.showToast(R.string.background_task_not_started, ToastType.ERROR)
            }
        }
    }
    val seconds = stringResource(R.string.unit_sec)
    val format = { steps: Int -> formatSteps(steps, seconds) }
    val anchors = QUICK_SECONDS.map { SliderAnchor(it * STEPS_PER_SECOND, format(it * STEPS_PER_SECOND)) }
    val tooShort = tracksTooShort(tracks, headMs, tailMs)
    val belowMinimum = tracksShorterThan(libraryMinMs, tracks, headMs, tailMs)

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                SheetTitle(stringResource(R.string.trim_batch_title))
                Text(
                    text = pluralStringResource(R.plurals.tracks_count, trackIds.size, trackIds.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            sample?.let {
                SamplePreview(
                    sample = it,
                    count = tracks.size,
                    headMs = headMs,
                    tailMs = tailMs,
                    previewing = previewing,
                    playheadMs = { playhead.value },
                    onPage = viewModel::showSample,
                    onTogglePreview = viewModel.preview::toggle,
                    onListenToEnd = {
                        viewModel.preview.seekToEdge(forward = true)
                        if (!viewModel.preview.playing.value) viewModel.preview.toggle()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            AnchoredSliderSettingsTile(
                title = stringResource(R.string.trim_batch_head),
                icon = lucide(Lucide.drawable.lucide_ic_arrow_right_to_line),
                value = headSteps,
                range = STEPS_RANGE,
                anchors = anchors,
                valueFormat = format,
                onValueChange = { headSteps = it },
            )
            AnchoredSliderSettingsTile(
                title = stringResource(R.string.trim_batch_tail),
                icon = lucide(Lucide.drawable.lucide_ic_arrow_left_to_line),
                value = tailSteps,
                range = STEPS_RANGE,
                anchors = anchors,
                valueFormat = format,
                onValueChange = { tailSteps = it },
            )
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tooShort > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.trim_batch_too_short, tooShort, tooShort),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                SlidingSegmentedControl(
                    options = listOf(
                        stringResource(R.string.trim_mode_copy),
                        stringResource(R.string.trim_mode_replace),
                    ),
                    icons = listOf(
                        lucide(Lucide.drawable.lucide_ic_copy_plus),
                        lucide(Lucide.drawable.lucide_ic_replace),
                    ),
                    selectedIndex = if (mode == TrimMode.COPY) 0 else 1,
                    onSelect = { mode = if (it == 0) TrimMode.COPY else TrimMode.REPLACE },
                )
                Text(
                    text = stringResource(R.string.trim_batch_copies_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                if (belowMinimum > 0) {
                    val seconds = (libraryMinMs / MILLIS_PER_SECOND).toInt()
                    Text(
                        text = pluralStringResource(
                            if (mode == TrimMode.REPLACE) {
                                R.plurals.trim_batch_replace_below_minimum
                            } else {
                                R.plurals.trim_batch_copy_below_minimum
                            },
                            belowMinimum,
                            belowMinimum,
                            seconds,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { askNotifications { viewModel.start(trackIds, headMs, tailMs, mode) } },
                    enabled = (headSteps > 0 || tailSteps > 0) && tooShort < tracks.size.coerceAtLeast(1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_scissors),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.trim_batch_start))
                }
            }
        }
    }
}

private const val BATCH_KEY = "trim-batch"
private const val STEP_MS = 500L
private const val STEPS_PER_SECOND = 2
private val STEPS_RANGE = 0..240
private val QUICK_SECONDS = listOf(3, 5, 10, 30)

private fun formatSteps(steps: Int, seconds: String): String {
    val whole = steps / STEPS_PER_SECOND
    val number = if (steps % STEPS_PER_SECOND == 0) "$whole" else "%.1f".format(steps / STEPS_PER_SECOND.toFloat())
    return "$number $seconds"
}

/** A track no longer than the cut is shown as left alone. */
@Composable
@Suppress("LongParameterList")
private fun SamplePreview(
    sample: BatchTrimSample,
    count: Int,
    headMs: Long,
    tailMs: Long,
    previewing: Boolean,
    playheadMs: () -> Long,
    onPage: (Int) -> Unit,
    onTogglePreview: () -> Unit,
    onListenToEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val kept = colors.primary
    val removed = colors.error
    val playheadColor = colors.onSurface
    val durationMs = sample.track.duration
    val tooShort = headMs + tailMs >= durationMs
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KitsuRadius.XL))
            .background(colors.surfaceContainerHigh)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.trim_batch_sample, sample.track.title),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count > 1) {
                IconButton(onClick = { onPage(sample.index - 1) }, enabled = sample.index > 0) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_chevron_left),
                        contentDescription = stringResource(R.string.trim_batch_previous_sample),
                    )
                }
                Text(
                    text = stringResource(R.string.counter_of, sample.index + 1, count),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                IconButton(onClick = { onPage(sample.index + 1) }, enabled = sample.index < count - 1) {
                    Icon(
                        lucide(Lucide.drawable.lucide_ic_chevron_right),
                        contentDescription = stringResource(R.string.trim_batch_next_sample),
                    )
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(SAMPLE_HEIGHT).padding(end = 8.dp)) {
            val duration = durationMs.coerceAtLeast(1).toFloat()
            val headX = size.width * headMs / duration
            val tailX = size.width * (1 - tailMs / duration)
            val levels = sample.waveform
            if (levels != null && levels.isNotEmpty()) {
                val step = size.width / levels.size
                levels.forEachIndexed { index, level ->
                    val x = index * step + step / 2
                    val half = size.height * SAMPLE_BAR_SHARE * level.coerceIn(SAMPLE_MIN_LEVEL, 1f) / 2
                    val color = if (x < headX || x > tailX) removed.copy(alpha = SAMPLE_REMOVED_ALPHA) else kept
                    val middle = size.height / 2
                    drawLine(color, Offset(x, middle - half), Offset(x, middle + half), step * SAMPLE_BAR_FILL)
                }
            }
            if (headX > 0) drawRect(removed.copy(alpha = SAMPLE_SHADE_ALPHA), size = Size(headX, size.height))
            if (tailX < size.width) {
                drawRect(
                    color = removed.copy(alpha = SAMPLE_SHADE_ALPHA),
                    topLeft = Offset(tailX, 0f),
                    size = Size(size.width - tailX, size.height),
                )
            }
            // Read here, in the draw phase: the preview ticks many times a second.
            val position = playheadMs()
            if (position >= 0) {
                val x = size.width * position / duration
                drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), PLAYHEAD_WIDTH.toPx())
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = if (tooShort) {
                    stringResource(R.string.trim_batch_sample_untouched)
                } else {
                    stringResource(R.string.trim_batch_sample_left, (durationMs - headMs - tailMs).formatDuration())
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (tooShort) colors.error else colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilledTonalIconButton(onClick = onListenToEnd, enabled = !tooShort) {
                Icon(
                    lucide(Lucide.drawable.lucide_ic_arrow_right_to_line),
                    contentDescription = stringResource(R.string.trim_batch_listen_end),
                )
            }
            FilledTonalIconButton(onClick = onTogglePreview, enabled = !tooShort) {
                Icon(
                    lucide(if (previewing) Lucide.drawable.lucide_ic_pause else Lucide.drawable.lucide_ic_play),
                    contentDescription = stringResource(
                        if (previewing) R.string.trim_stop_preview else R.string.trim_preview,
                    ),
                )
            }
        }
    }
}

private val SAMPLE_HEIGHT = 56.dp
private val PLAYHEAD_WIDTH = 2.dp
private const val SAMPLE_BAR_SHARE = 0.9f
private const val SAMPLE_BAR_FILL = 0.6f
private const val SAMPLE_MIN_LEVEL = 0.04f
private const val SAMPLE_REMOVED_ALPHA = 0.35f
private const val SAMPLE_SHADE_ALPHA = 0.12f

private const val MILLIS_PER_SECOND = 1000L

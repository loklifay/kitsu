package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.outputModeIcon
import dev.loklifay.kitsu.ui.components.common.outputModeLabel
import dev.loklifay.kitsu.ui.theme.KitsuRadius

@Composable
private fun outputModeDescription(mode: OutputMode): String = stringResource(
    when (mode) {
        OutputMode.PROCESSING -> R.string.output_mode_processing_desc
        OutputMode.PURE -> R.string.output_mode_pure_desc
        OutputMode.BATTERY -> R.string.output_mode_battery_desc
    },
)

/** The three modes as cards, the chosen one explained under them. */
@Composable
fun OutputModeTile(
    title: String,
    selected: OutputMode,
    onSelect: (OutputMode) -> Unit,
    modifier: Modifier = Modifier,
    footnote: String? = null,
) {
    ChoiceCardsTile(
        title = title,
        cards = OutputMode.entries.map { mode ->
            ChoiceCard(
                key = mode.key,
                title = outputModeLabel(mode),
                description = outputModeDescription(mode),
                icon = outputModeIcon(mode),
            )
        },
        selectedKey = selected.key,
        onSelect = { onSelect(OutputMode.fromKey(it)) },
        modifier = modifier,
        footnote = footnote,
    )
}

@Composable
fun processingOutputLabel(output: ProcessingOutput): String = stringResource(
    when (output) {
        ProcessingOutput.FLOAT -> R.string.processing_output_float
        ProcessingOutput.DITHERED_16 -> R.string.processing_output_dithered
        ProcessingOutput.SHAPED_16 -> R.string.processing_output_shaped
    },
)

/** What the processing hands the system, as cards like the modes above it. */
@Composable
fun ProcessingOutputTile(
    title: String,
    selected: ProcessingOutput,
    onSelect: (ProcessingOutput) -> Unit,
    modifier: Modifier = Modifier,
) {
    ChoiceCardsTile(
        title = title,
        cards = ProcessingOutput.entries.map { output ->
            when (output) {
                ProcessingOutput.FLOAT -> ChoiceCard(
                    key = output.key,
                    title = processingOutputLabel(output),
                    description = stringResource(R.string.processing_output_float_desc),
                    icon = Lucide.drawable.lucide_ic_spline,
                )

                ProcessingOutput.DITHERED_16 -> ChoiceCard(
                    key = output.key,
                    title = processingOutputLabel(output),
                    description = stringResource(R.string.processing_output_dithered_desc),
                    icon = Lucide.drawable.lucide_ic_audio_lines,
                )

                ProcessingOutput.SHAPED_16 -> ChoiceCard(
                    key = output.key,
                    title = processingOutputLabel(output),
                    description = stringResource(R.string.processing_output_shaped_desc),
                    icon = Lucide.drawable.lucide_ic_waves_arrow_up,
                )
            }
        },
        selectedKey = selected.key,
        onSelect = { onSelect(ProcessingOutput.fromKey(it)) },
        modifier = modifier,
    )
}

/** Says why the controls below do nothing and offers the way back. */
@Composable
fun ProcessingOffNotice(mode: OutputMode, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(KitsuRadius.L))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = lucide(outputModeIcon(mode)),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.output_mode_processing_off, outputModeLabel(mode)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FilledTonalButton(onClick = onRestore) {
            Text(stringResource(R.string.output_mode_restore_processing))
        }
    }
}

/** Dims what cannot act and removes its touches and TalkBack nodes, keeping the layout stable on re-enable. */
fun Modifier.inertUnless(active: Boolean): Modifier = if (active) {
    this
} else {
    this
        .alpha(INERT_ALPHA)
        .clearAndSetSemantics {}
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
        }
}

private const val INERT_ALPHA = 0.38f

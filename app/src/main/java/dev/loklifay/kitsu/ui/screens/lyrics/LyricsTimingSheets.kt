package dev.loklifay.kitsu.ui.screens.lyrics

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheet
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.QuickAction
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.HeldLine
import dev.loklifay.kitsu.ui.viewmodels.RetimeScope
import java.util.Locale
import kotlin.math.abs

/** Steps of a tenth and half a second, both ways, and a reset. */
@Composable
internal fun LyricsOffsetSheet(offsetMs: Long, onNudge: (Long) -> Unit, onReset: () -> Unit, onDismiss: () -> Unit) {
    ActionSheet(
        onDismiss = onDismiss,
        header = {
            TimingHeader(title = stringResource(R.string.lyrics_offset_title), subtitle = offsetLabel(offsetMs))
        },
        quickActions = listOf(
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevrons_left),
                label = stringResource(R.string.lyrics_offset_step_earlier, seconds(COARSE_STEP_MS)),
            ) { onNudge(COARSE_STEP_MS) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevron_left),
                label = stringResource(R.string.lyrics_offset_step_earlier, seconds(FINE_STEP_MS)),
            ) { onNudge(FINE_STEP_MS) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevron_right),
                label = stringResource(R.string.lyrics_offset_step_later, seconds(FINE_STEP_MS)),
            ) { onNudge(-FINE_STEP_MS) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevrons_right),
                label = stringResource(R.string.lyrics_offset_step_later, seconds(COARSE_STEP_MS)),
            ) { onNudge(-COARSE_STEP_MS) },
        ),
    ) {
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                stringResource(R.string.lyrics_offset_reset),
                subtitle = stringResource(R.string.lyrics_offset_hint),
                enabled = offsetMs != 0L,
                onClick = onReset,
            )
        }
    }
}

/**
 * Tenth-second steps apply to one line and keep the sheet open.
 * Without [canEdit] only the whole text moves: moved lines need the user's own version.
 */
@Composable
internal fun LyricsLineSheet(
    held: HeldLine,
    canEdit: Boolean,
    onRetime: (RetimeScope) -> Unit,
    onNudge: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    ActionSheet(
        onDismiss = onDismiss,
        header = { TimingHeader(title = held.line.text, subtitle = stringResource(R.string.lyrics_line_held)) },
        quickActions = listOf(
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevron_left),
                label = stringResource(R.string.lyrics_offset_step_earlier, seconds(FINE_STEP_MS)),
            ) { onNudge(-FINE_STEP_MS) },
            QuickAction(
                icon = lucide(Lucide.drawable.lucide_ic_chevron_right),
                label = stringResource(R.string.lyrics_offset_step_later, seconds(FINE_STEP_MS)),
            ) { onNudge(FINE_STEP_MS) },
        ).takeIf { canEdit }.orEmpty(),
    ) {
        ActionGroup {
            ActionRow(
                lucide(Lucide.drawable.lucide_ic_timer_reset),
                stringResource(R.string.lyrics_retime_whole),
                subtitle = stringResource(R.string.lyrics_retime_whole_hint),
                onClick = { onRetime(RetimeScope.WHOLE_TEXT) },
            )
            if (canEdit) {
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_list_end),
                    stringResource(R.string.lyrics_retime_from_here),
                    subtitle = stringResource(R.string.lyrics_retime_from_here_hint),
                    onClick = { onRetime(RetimeScope.FROM_HERE) },
                )
                ActionRow(
                    lucide(Lucide.drawable.lucide_ic_text_cursor_input),
                    stringResource(R.string.lyrics_retime_line),
                    subtitle = stringResource(R.string.lyrics_retime_line_hint),
                    onClick = { onRetime(RetimeScope.ONLY_LINE) },
                )
            }
        }
    }
}

@Composable
private fun TimingHeader(title: String, subtitle: String) {
    ActionSheetHeader(title = title, subtitle = subtitle) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(KitsuRadius.TILE))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_timer_reset),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun offsetLabel(offsetMs: Long): String = offsetText(LocalContext.current, offsetMs)

internal fun offsetText(context: Context, offsetMs: Long): String = when {
    offsetMs > 0 -> context.getString(R.string.lyrics_offset_earlier, seconds(offsetMs))
    offsetMs < 0 -> context.getString(R.string.lyrics_offset_later, seconds(offsetMs))
    else -> context.getString(R.string.lyrics_offset_none)
}

private fun seconds(offsetMs: Long): String =
    String.format(Locale.getDefault(), "%.1f", abs(offsetMs) / MILLIS_PER_SECOND)

private const val FINE_STEP_MS = 100L
private const val COARSE_STEP_MS = 500L
private const val MILLIS_PER_SECOND = 1_000.0

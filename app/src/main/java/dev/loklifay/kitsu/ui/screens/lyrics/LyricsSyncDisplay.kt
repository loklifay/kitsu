package dev.loklifay.kitsu.ui.screens.lyrics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.currentMotion
import dev.loklifay.kitsu.ui.viewmodels.SyncProgress
import java.util.Locale

/**
 * A tap on a line moves the pointer there and plays from just before it. [frozen]: another track plays, so
 * taps are kept but nothing is timed. [onReturn] is null once the queue no longer holds the synced track.
 */
@Composable
internal fun LyricsSyncDisplay(
    lines: List<LyricsLine>,
    progress: SyncProgress,
    frozen: Boolean,
    accentColor: Color,
    onReturn: (() -> Unit)?,
    onTap: () -> Unit,
    onPick: (Int) -> Unit,
    onLineBack: () -> Unit,
    onRewind: () -> Unit,
    onFinish: () -> Unit,
) {
    val listState = rememberLazyListState()
    val motion = currentMotion()
    val pointer = progress.lineIndex.coerceAtMost(lines.lastIndex)

    LaunchedEffect(pointer) {
        if (pointer < 0) return@LaunchedEffect
        val offset = -listState.layoutInfo.viewportSize.height / POINTER_VIEWPORT_SHARE
        if (motion.decorates) {
            listState.animateScrollToItem(pointer, offset)
        } else {
            listState.scrollToItem(pointer, offset)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(if (frozen) R.string.lyrics_sync_other_track else R.string.lyrics_sync_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (frozen) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (frozen && onReturn != null) {
            Spacer(modifier = Modifier.height(8.dp))
            SyncStepButton(
                icon = Lucide.drawable.lucide_ic_skip_back,
                label = stringResource(R.string.lyrics_sync_back_to_track),
                enabled = true,
                onClick = onReturn,
            )
        }
        if (pointer >= 0) {
            Text(
                text = stringResource(R.string.lyrics_sync_line, pointer + 1, lines.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
                SyncLineRow(
                    line = line,
                    time = timeLabel(line, timed = progress.wasTimed || index in progress.tapped),
                    isPointer = index == pointer,
                    tapped = index in progress.tapped,
                    accentColor = accentColor,
                    onClick = { onPick(index) },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(TAP_BUTTON_SIZE)
                .clip(CircleShape)
                .background(if (frozen) accentColor.copy(alpha = DISABLED_ALPHA) else accentColor)
                .clickable(enabled = !frozen, role = Role.Button, onClick = onTap),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.lyrics_tap_button),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SyncStepButton(
                icon = Lucide.drawable.lucide_ic_undo_2,
                label = stringResource(R.string.lyrics_sync_line_back),
                enabled = !frozen && progress.lineIndex > 0,
                onClick = onLineBack,
            )
            SyncStepButton(
                icon = Lucide.drawable.lucide_ic_rewind,
                label = stringResource(R.string.lyrics_sync_rewind),
                enabled = !frozen,
                onClick = onRewind,
            )
            if (progress.wasTimed) {
                SyncStepButton(
                    icon = Lucide.drawable.lucide_ic_check,
                    label = stringResource(R.string.lyrics_sync_done),
                    enabled = progress.canFinishEarly,
                    onClick = onFinish,
                )
            }
        }
    }
}

@Composable
private fun SyncLineRow(
    line: LyricsLine,
    time: String,
    isPointer: Boolean,
    tapped: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pickLabel = stringResource(R.string.lyrics_sync_pick_line)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isPointer) accentColor.copy(alpha = POINTER_ALPHA) else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = pickLabel, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.labelMedium,
            color = if (tapped) accentColor else scheme.onSurfaceVariant,
            modifier = Modifier.width(TIME_WIDTH),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = line.text,
                style = if (isPointer) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = if (isPointer) FontWeight.Bold else FontWeight.Normal,
                color = if (isPointer) accentColor else scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            line.translation?.let { translation ->
                Text(
                    text = translation,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (tapped) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_check),
                contentDescription = stringResource(R.string.lyrics_sync_tapped),
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SyncStepButton(icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else DISABLED_ALPHA)
        Icon(imageVector = lucide(icon), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

/** `m:ss.d`, or a dash for a line without a time. */
private fun timeLabel(line: LyricsLine, timed: Boolean): String {
    if (!timed) return "—"
    val tenths = line.timestampMs / MS_PER_TENTH
    return String.format(
        Locale.ROOT,
        "%d:%02d.%d",
        tenths / TENTHS_PER_MINUTE,
        (tenths % TENTHS_PER_MINUTE) / TENTHS_PER_SECOND,
        tenths % TENTHS_PER_SECOND,
    )
}

private const val POINTER_VIEWPORT_SHARE = 3
private const val POINTER_ALPHA = 0.16f
private const val DISABLED_ALPHA = 0.38f
private const val MS_PER_TENTH = 100L
private const val TENTHS_PER_SECOND = 10L
private const val TENTHS_PER_MINUTE = 600L
private val TAP_BUTTON_SIZE = 88.dp
private val TIME_WIDTH = 64.dp

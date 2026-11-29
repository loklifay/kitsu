package dev.loklifay.kitsu.ui.screens.queue

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.repository.SourceListWindow
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.service.QueueEntry
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.ui.components.common.lucide

internal data class SourceNote(val generation: Long, val count: Int, val source: PlaybackSource)

internal class SourceNotes(val before: Map<Int, SourceNote>, val after: Map<Int, SourceNote>)

/** A list's earlier part sits above its first row and the rest below its last row. */
internal fun sourceNotesOf(rows: List<QueueEntry>, windows: Map<Long, SourceListWindow>): SourceNotes {
    if (windows.isEmpty()) return SourceNotes(emptyMap(), emptyMap())
    val first = HashMap<Long, Int>()
    val last = HashMap<Long, Int>()
    rows.forEachIndexed { row, entry ->
        val generation = entry.mediaItem.sourceGeneration() ?: return@forEachIndexed
        first.putIfAbsent(generation, row)
        last[generation] = row
    }
    fun notes(rowsOf: Map<Long, Int>, count: (SourceListWindow) -> Int) = rowsOf.mapNotNull { (generation, row) ->
        val list = windows[generation] ?: return@mapNotNull null
        count(list).takeIf { it > 0 }?.let { row to SourceNote(generation, it, PlaybackSource.decode(list.source)) }
    }.toMap()
    return SourceNotes(before = notes(first) { it.window.earlier }, after = notes(last) { it.window.remaining })
}

internal fun LazyListScope.earlierNote(note: SourceNote, onOpenSource: ((PlaybackSource) -> Unit)?) {
    item(key = "source_earlier_${note.generation}") {
        SourceWindowNote(
            pluralStringResource(R.plurals.queue_earlier_in_source, note.count, note.count),
            onOpenSource?.let { open -> { open(note.source) } },
        )
    }
}

internal fun LazyListScope.remainingNote(note: SourceNote, onOpenSource: ((PlaybackSource) -> Unit)?) {
    item(key = "source_remaining_${note.generation}") {
        SourceWindowNote(
            pluralStringResource(R.plurals.queue_more_from_source, note.count, note.count),
            onOpenSource?.let { open -> { open(note.source) } },
        )
    }
}

@Composable
private fun SourceWindowNote(text: String, onOpen: (() -> Unit)?) {
    val label = stringResource(R.string.queue_open_source_list)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onOpen != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onOpen)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onOpen != null) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).size(16.dp),
            )
        }
    }
}

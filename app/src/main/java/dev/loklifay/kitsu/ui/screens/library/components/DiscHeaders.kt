package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.WorkSpot
import dev.loklifay.kitsu.domain.model.workStarts

/**
 * The index of each disc's first track mapped to its disc number; one disc needs no header. An untagged track
 * counts as disc 1, where the disc sort puts it.
 */
internal fun discHeaders(tracks: List<Track>): Map<Int, Int> {
    val discs = tracks.map { it.discNumber ?: 1 }
    if (discs.distinct().size < 2) return emptyMap()
    return discs.withIndex()
        .filter { (index, disc) -> index == 0 || discs[index - 1] != disc }
        .associate { (index, disc) -> index to disc }
}

/** Drawn inside the first track's row, so list positions stay track positions. */
@Composable
internal fun DiscHeader(disc: Int, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.album_disc_number, disc),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** [workStarts] over a list held whole. */
internal fun workHeaders(tracks: List<Track>): Map<Int, String> =
    workStarts(tracks.map { WorkSpot(it.extended.work, it.albumId, it.discNumber ?: 1) })

@Composable
internal fun WorkHeader(work: String, modifier: Modifier = Modifier) {
    Text(
        text = work,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
    )
}

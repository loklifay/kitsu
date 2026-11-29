package dev.loklifay.kitsu.ui.screens.trim

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile

/** A cue track is never cut: its file is the whole image. */
@Stable
class TrackTrimmer internal constructor(
    private val openEditor: (Track) -> Unit,
    private val openBatch: (List<Long>) -> Unit,
) {
    fun edit(track: Track) {
        if (track.ownsFile) openEditor(track)
    }

    fun trimMany(tracks: List<Track>) {
        val trackIds = tracks.filter { it.ownsFile }.map(Track::id)
        if (trackIds.isNotEmpty()) openBatch(trackIds)
    }
}

/** Null outside [TrackTrimmerHost], so a list without a host offers no trimming. */
val LocalTrackTrimmer = staticCompositionLocalOf<TrackTrimmer?> { null }

@Composable
fun TrackTrimmerHost(content: @Composable () -> Unit) {
    var editing by remember { mutableStateOf<Track?>(null) }
    var batch by remember { mutableStateOf<List<Long>?>(null) }
    val trimmer = remember { TrackTrimmer(openEditor = { editing = it }, openBatch = { batch = it }) }

    CompositionLocalProvider(LocalTrackTrimmer provides trimmer, content = content)

    editing?.let { track -> TrimEditorDialog(track = track, onDismiss = { editing = null }) }
    batch?.let { ids -> BatchTrimSheet(trackIds = ids, onDismiss = { batch = null }) }
}

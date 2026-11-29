package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.shuffledCopy

/**
 * How a paged track list plays: a row, a track from its menu, the whole list or shuffled. Each reads
 * the order as it stands when tapped, so a list that changed since the screen composed plays as shown.
 */
@Stable
class OrderPlayback internal constructor(
    private val order: State<TrackOrder?>,
    private val source: State<PlaybackSource>,
    private val play: State<(ids: LongArray, row: Int, source: PlaybackSource) -> Unit>,
) {
    fun playRow(row: Int) {
        order.value?.let { play.value(it.ids, row, source.value) }
    }

    fun playTrack(track: Track) {
        order.value?.let { play.value(it.ids, it.rowOf(track.id), source.value) }
    }

    fun playAll() = playRow(0)

    fun shuffle() {
        order.value?.let { play.value(it.ids.shuffledCopy(), 0, source.value) }
    }
}

/** [play] is the player's `playOrder`. */
@Composable
fun rememberOrderPlayback(
    order: TrackOrder?,
    source: PlaybackSource,
    play: (ids: LongArray, row: Int, source: PlaybackSource) -> Unit,
): OrderPlayback {
    val currentOrder = rememberUpdatedState(order)
    val currentSource = rememberUpdatedState(source)
    val currentPlay = rememberUpdatedState(play)
    return remember { OrderPlayback(currentOrder, currentSource, currentPlay) }
}

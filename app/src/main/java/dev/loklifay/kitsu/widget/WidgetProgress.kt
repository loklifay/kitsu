package dev.loklifay.kitsu.widget

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The ticking half of the widget state, held in memory so the store is written on player events only.
 * Snapshot state: a live Glance session recomposes on each write.
 */
internal object WidgetProgress {

    data class Tick(val trackId: Long, val positionMs: Long, val lyricLine: String, val lyricNextLine: String)

    var current: Tick? by mutableStateOf(null)
}

/** The stored state with the latest tick laid over it, when that tick belongs to the same track. */
internal fun WidgetPlaybackState.withLiveProgress(): WidgetPlaybackState {
    val tick = WidgetProgress.current?.takeIf { it.trackId == trackId } ?: return this
    return copy(positionMs = tick.positionMs, lyricLine = tick.lyricLine, lyricNextLine = tick.lyricNextLine)
}

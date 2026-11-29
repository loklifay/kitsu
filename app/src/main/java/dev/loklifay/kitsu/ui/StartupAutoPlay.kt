package dev.loklifay.kitsu.ui

import dev.loklifay.kitsu.domain.model.PlaybackState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** Plays after [delayMs] unless playback started, stopped or changed track meanwhile. A seek does not count. */
internal suspend fun autoPlayAfter(delayMs: Long, playback: Flow<PlaybackState>, play: () -> Unit) {
    val touched = withTimeoutOrNull(delayMs) {
        playback.map { it.isPlaying to it.currentTrack?.id }.distinctUntilChanged().drop(1).first()
    }
    if (touched == null) play()
}

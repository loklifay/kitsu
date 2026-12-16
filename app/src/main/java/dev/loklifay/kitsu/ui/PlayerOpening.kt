package dev.loklifay.kitsu.ui

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.ui.navigation.PlayerRequest
import dev.loklifay.kitsu.ui.navigation.PlayerRequests
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long a cold start waits for the restored queue before dropping a request to open the player or autoplay. */
internal const val STARTUP_QUEUE_WAIT_MS = 5_000L

/** False when nothing was restored in time. */
internal suspend fun awaitRestoredTrack(playback: Flow<PlaybackState>): Boolean =
    withTimeoutOrNull(STARTUP_QUEUE_WAIT_MS) { playback.first { it.currentTrack != null } } != null

/** Runs [open] for each request once a track is loaded; a later request replaces a waiting one. */
internal suspend fun openRequestedPlayer(playback: Flow<PlaybackState>, open: (PlayerRequest) -> Unit) {
    PlayerRequests.requests.collectLatest { request ->
        if (awaitRestoredTrack(playback)) open(request)
        PlayerRequests.consume()
    }
}

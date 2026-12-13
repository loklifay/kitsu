package dev.loklifay.kitsu.service.playback

import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.service.DeletedTracks
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.removeRuns
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Drops every queue entry of a deleted track. */
@UnstableApi
@ServiceScoped
class DeletedTracksRemoval @Inject constructor(
    private val deletedTracks: DeletedTracks,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var job: Job? = null

    override fun attach(host: PlaybackHost) {
        val player = host.sessionPlayer
        job = scope.launch {
            deletedTracks.events.collect { trackIds ->
                val deleted = (0 until player.mediaItemCount).filter { index ->
                    player.getMediaItemAt(index).libraryTrackId() in trackIds
                }
                // Neighbours go in one call: each removal rewrites the queue.
                player.removeRuns(deleted)
            }
        }
    }

    override fun detach() {
        job?.cancel()
        job = null
    }
}

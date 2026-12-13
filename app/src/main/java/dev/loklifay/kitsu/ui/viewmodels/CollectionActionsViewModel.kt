package dev.loklifay.kitsu.ui.viewmodels

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.shuffledCopy
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.SourceListHead
import dev.loklifay.kitsu.ui.components.common.ToastCategory
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What a collection's menu does with all of its tracks at once. */
enum class CollectionAction { PLAY, SHUFFLE, PLAY_NEXT, ADD_TO_QUEUE }

/** The action, how many tracks it queued, and whether they join the queue as it plays. */
typealias QueuedConfirmation = (action: CollectionAction, count: Int, streamed: Boolean) -> Unit

/**
 * Plays or queues a whole album, artist, folder, genre or playlist. A play loads inside the playback replacement,
 * so a newer play cancels it; a queue addition loads in the view model's scope, which closing the menu does not end.
 */
@HiltViewModel
class CollectionActionsViewModel @Inject constructor(private val playbackManager: PlaybackManager) : ViewModel() {

    /**
     * [onQueued] receives the count after [CollectionAction.PLAY_NEXT] or [CollectionAction.ADD_TO_QUEUE],
     * and whether the collection went in as a list that joins the queue as it plays. [onEmpty] hears of a collection
     * with no tracks; a failed load is logged instead.
     */
    fun perform(
        action: CollectionAction,
        source: PlaybackSource,
        load: suspend () -> List<Track>,
        onQueued: QueuedConfirmation,
        onEmpty: () -> Unit,
    ) {
        val queue = playbackManager.queue
        val loadLogged = suspend { loadOr(action, load)?.also { if (it.isEmpty()) onEmpty() }.orEmpty() }
        when (action) {
            CollectionAction.PLAY -> queue.playLoaded(source) { loadLogged() }

            CollectionAction.SHUFFLE -> queue.playLoaded(source) { loadLogged().shuffled() }

            CollectionAction.PLAY_NEXT, CollectionAction.ADD_TO_QUEUE -> viewModelScope.launch {
                val tracks = loadLogged()
                if (tracks.isEmpty()) return@launch
                val confirm = confirmation(action, tracks.size, onQueued)
                if (action == CollectionAction.PLAY_NEXT) {
                    queue.insertions.playNext(tracks, source, confirm)
                } else {
                    queue.insertions.addToQueue(tracks, source, confirm)
                }
            }
        }
    }

    /**
     * The same for a collection that may be the whole library; it is handed on as ids and never read as rows.
     */
    fun performOnIds(
        action: CollectionAction,
        source: PlaybackSource,
        loadIds: suspend () -> LongArray,
        onQueued: QueuedConfirmation,
        onEmpty: () -> Unit,
    ) {
        val queue = playbackManager.queue
        val load = suspend { loadOr(action, loadIds)?.also { if (it.isEmpty()) onEmpty() } ?: LongArray(0) }
        when (action) {
            CollectionAction.PLAY -> queue.playLoadedIds(source) { load() }

            CollectionAction.SHUFFLE -> queue.playLoadedIds(source) { load().shuffledCopy() }

            CollectionAction.PLAY_NEXT, CollectionAction.ADD_TO_QUEUE -> viewModelScope.launch {
                val ids = load()
                if (ids.isEmpty()) return@launch
                val next = action == CollectionAction.PLAY_NEXT
                queue.insertions.queueIds(ids, next, source, confirmation(action, ids.size, onQueued))
            }
        }
    }

    private fun confirmation(action: CollectionAction, count: Int, onQueued: QueuedConfirmation): (Boolean) -> Unit =
        { sent -> if (sent) onQueued(action, count, count > SourceListHead.DIRECT_LIMIT) }

    @Suppress("TooGenericExceptionCaught") // a failed load must not take the app down with it
    private suspend fun <T : Any> loadOr(action: CollectionAction, load: suspend () -> T): T? = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        KitsuLog.e(TAG, "Loading a collection for $action failed", e)
        null
    }

    private companion object {
        const val TAG = "CollectionActions"
    }
}

/** [CollectionActionsViewModel] with its confirmation and no-tracks toasts; hand it to a `CollectionContextMenu`. */
@Stable
class CollectionActions internal constructor(
    private val run: (CollectionAction, PlaybackSource, suspend () -> List<Track>) -> Unit,
    private val runOnIds: (CollectionAction, PlaybackSource, suspend () -> LongArray) -> Unit,
) {
    fun perform(action: CollectionAction, source: PlaybackSource, load: suspend () -> List<Track>) =
        run(action, source, load)

    /** For a collection that may be the whole library; see [CollectionActionsViewModel.performOnIds]. */
    fun performOnIds(action: CollectionAction, source: PlaybackSource, loadIds: suspend () -> LongArray) =
        runOnIds(action, source, loadIds)

    fun perform(action: CollectionAction, source: PlaybackSource, tracks: List<Track>) =
        perform(action, source) { tracks }
}

@Composable
fun rememberCollectionActions(viewModel: CollectionActionsViewModel = hiltViewModel()): CollectionActions {
    val resources = LocalResources.current
    val empty = rememberNoTracksToast()
    return remember(viewModel, resources, empty) {
        val confirm: QueuedConfirmation = { action, count, streamed ->
            val plural = when {
                action == CollectionAction.PLAY_NEXT && streamed -> R.plurals.collection_play_next_streamed
                action == CollectionAction.PLAY_NEXT -> R.plurals.collection_play_next
                streamed -> R.plurals.collection_queued_streamed
                else -> R.plurals.collection_queued
            }
            ToastManager.show(
                message = resources.getQuantityString(plural, count, count),
                type = ToastType.SUCCESS,
                category = ToastCategory.CONFIRMATION,
            )
        }
        CollectionActions(
            run = { action, source, load -> viewModel.perform(action, source, load, confirm, empty) },
            runOnIds = { action, source, ids -> viewModel.performOnIds(action, source, ids, confirm, empty) },
        )
    }
}

/** The toast for an action whose collection or selection turned out to hold no tracks. */
@Composable
fun rememberNoTracksToast(): () -> Unit {
    val message = stringResource(R.string.collection_no_tracks)
    return remember(message) { { ToastManager.show(message) } }
}

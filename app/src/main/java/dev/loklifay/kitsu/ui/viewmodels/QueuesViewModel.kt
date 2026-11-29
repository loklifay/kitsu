package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.QueueSummary
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.domain.service.DeletionKind
import dev.loklifay.kitsu.domain.service.PendingDeletion
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The queues the user keeps side by side. Kept out of `PlayerViewModel`, which the player,
 * the mini-player and the widgets collect.
 */
@HiltViewModel
class QueuesViewModel @Inject constructor(
    private val queues: QueueRepository,
    private val playbackManager: PlaybackManager,
    private val pendingDeletions: PendingDeletions,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    /** Off, the switcher disappears and the app works the single queue it is already on. */
    val multipleQueues: StateFlow<Boolean> = preferences.playbackPreferences
        .map { it.multipleQueues }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), true)

    val summaries: StateFlow<List<QueueSummary>> = queues.observeQueues()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    val activeQueueId: StateFlow<Long> = queues.observeActiveQueueId()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), 0L)

    /** The queue screen folds away what has already played; remembered between openings. */
    val historyCollapsed: StateFlow<Boolean> = preferences
        .preferenceFlow(PreferenceKeys.QUEUE_HISTORY_COLLAPSED, false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), false)

    fun setHistoryCollapsed(collapsed: Boolean) {
        viewModelScope.launch { preferences.updatePreference(PreferenceKeys.QUEUE_HISTORY_COLLAPSED, collapsed) }
    }

    fun switchTo(queueId: Long) = playbackManager.queue.switchQueue(queueId)

    /** A new queue is empty, so it is switched to at once. */
    fun createAndSwitch() {
        viewModelScope.launch { playbackManager.queue.switchQueue(queues.create()) }
    }

    fun edit(queueId: Long, name: String, icon: String) {
        viewModelScope.launch { queues.edit(queueId, name.trim(), icon) }
    }

    /** Hides the queue at once; [onRefused] when it is the only one. */
    fun delete(queueId: Long, onRefused: () -> Unit, onDeleted: (PendingDeletion) -> Unit) {
        viewModelScope.launch {
            // Decided before the delete: the delete itself moves the active id on.
            val wasActive = queues.activeQueueId() == queueId
            val deletion = pendingDeletions.delete(DeletionKind.QUEUE, queueId)
            if (deletion == null) {
                onRefused()
                return@launch
            }
            if (wasActive) playbackManager.queue.switchQueue(queues.activeQueueId())
            onDeleted(deletion)
        }
    }

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

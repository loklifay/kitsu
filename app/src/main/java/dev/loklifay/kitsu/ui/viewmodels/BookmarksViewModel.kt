package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.BookmarkDao
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.domain.service.DeletionKind
import dev.loklifay.kitsu.domain.service.PendingDeletion
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.service.PlaybackManager
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val bookmarkDao: BookmarkDao,
    private val playbackManager: PlaybackManager,
    private val pendingDeletions: PendingDeletions,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val bookmarks: StateFlow<List<AudioBookmarkEntity>> = playbackManager.playbackState
        .distinctUntilChangedBy { it.currentTrack?.id }
        .flatMapLatest { state ->
            val trackId = state.currentTrack?.id
            if (trackId != null && trackId > 0) {
                bookmarkDao.getBookmarksForTrack(trackId)
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * The library track and position at this moment, read from the controller before the dialog opens.
     * Null for a stream or an externally opened file.
     */
    fun captureMark(): BookmarkMark? {
        val live = playbackManager.livePosition()
        val trackId = live?.mediaId?.toLongOrNull() ?: playbackManager.playbackState.value.currentTrack?.id
        val positionMs = live?.positionMs ?: playbackManager.positionMs.value
        return trackId?.takeIf { it > 0 }?.let { BookmarkMark(it, positionMs) }
    }

    /** A point when [endMs] is null, a zone from [positionMs] to [endMs] otherwise. */
    fun addBookmark(
        trackId: Long,
        positionMs: Long,
        endMs: Long? = null,
        label: String = "",
        color: Int = AudioBookmarkEntity.DEFAULT_COLOR,
    ) {
        if (trackId <= 0) return
        viewModelScope.launch {
            bookmarkDao.insertForTrack(
                AudioBookmarkEntity(
                    trackId = trackId,
                    positionMs = positionMs,
                    endPositionMs = endMs,
                    label = label,
                    color = color,
                ),
            )
        }
    }

    /** [onTimeKept] runs when a trim has moved the bookmark and the edited time was not stored. */
    fun updateBookmark(opened: AudioBookmarkEntity, edited: AudioBookmarkEntity, onTimeKept: () -> Unit) {
        viewModelScope.launch {
            if (!bookmarkDao.saveEdit(opened, edited)) onTimeKept()
        }
    }

    /** Hidden at once; [onDeleted] gets the handle the undo toast settles. */
    fun deleteBookmark(bookmark: AudioBookmarkEntity, onDeleted: (PendingDeletion) -> Unit) {
        viewModelScope.launch {
            pendingDeletions.delete(DeletionKind.BOOKMARK, bookmark.id)?.let(onDeleted)
        }
    }

    fun jumpToBookmark(bookmark: AudioBookmarkEntity) {
        playbackManager.seekTo(bookmark.positionMs)
    }
}

/** Where the "+" was pressed, and on which track; the bookmark belongs to that track. */
data class BookmarkMark(val trackId: Long, val positionMs: Long)

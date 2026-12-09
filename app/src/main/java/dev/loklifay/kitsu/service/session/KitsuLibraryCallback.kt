package dev.loklifay.kitsu.service.session

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.playback.QueuePersistence
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withContext

/**
 * The session's front door. Browsing goes to [MediaBrowseTree], search to [BrowseSearch] and every
 * command to [SessionCommandCoordinator]; nothing is decided here.
 */
@UnstableApi
@ServiceScoped
class KitsuLibraryCallback @Inject constructor(
    private val browseTree: MediaBrowseTree,
    private val search: BrowseSearch,
    private val spoken: SpokenPlayback,
    private val queueItems: QueueItems,
    private val commands: SessionCommandCoordinator,
    private val queuePersistence: QueuePersistence,
    private val castCoordinator: CastCoordinator,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {

    @OptIn(UnstableApi::class)
    override fun onMediaButtonEvent(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        intent: Intent,
    ): Boolean {
        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }

        return commands.handleMediaButton(keyEvent)
            ?: super.onMediaButtonEvent(session, controllerInfo, intent)
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult = commands.connectionResult(session, controller)

    override fun onPlayerInteractionFinished(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        playerCommands: Player.Commands,
    ) = commands.onPlayerInteraction(controller, playerCommands)

    /** [isForPlayback] false only wants the item to show, so the queue is not read whole. */
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        commands.onPlaybackResumption(controller)
        return scope.future {
            queuePersistence.storedQueue(wholeQueue = isForPlayback)
                ?: throw NoSuchElementException("No stored queue to resume")
        }
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        val handled = commands.handleCustomCommand(customCommand.customAction, args)
        return Futures.immediateFuture(
            SessionResult(if (handled) SessionResult.RESULT_SUCCESS else SessionError.ERROR_NOT_SUPPORTED),
        )
    }

    /** While casting, a long addition is cut to its first chunk and the rest follows onto the receiver. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> {
        if (!QueueItems.needsResolving(mediaItems)) return Futures.immediateFuture(castCoordinator.addition(mediaItems))
        return scope.future { castCoordinator.addition(resolve(mediaItems)) }
    }

    private suspend fun resolve(mediaItems: List<MediaItem>): List<MediaItem> =
        if (QueueItems.needsResolving(mediaItems)) {
            withContext(Dispatchers.IO) { queueItems.resolve(mediaItems) }
        } else {
            mediaItems
        }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val rootParams = LibraryParams.Builder()
            .setExtras(browseTree.rootExtras())
            .setRecent(params?.isRecent == true)
            .setOffline(params?.isOffline == true)
            .setSuggested(params?.isSuggested == true)
            .build()
        return Futures.immediateFuture(LibraryResult.ofItem(browseTree.root(), rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        if (!carEnabled()) return@future LibraryResult.ofItemList(ImmutableList.of(), params)
        LibraryResult.ofItemList(ImmutableList.copyOf(browseTree.children(parentId, page, pageSize)), params)
    }

    /**
     * Gates browsing, search and voice queries only; resumption and direct item ids stay open because
     * Bluetooth and system media controls use them too.
     */
    private suspend fun carEnabled(): Boolean =
        userPreferencesRepository.integrationPreferences.first().androidAutoEnabled

    /** Car voice search ("play <artist>") arrives as a media item carrying only a search query. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        queuePersistence.queueReplaced()
        // Not through super: its default goes by onAddMediaItems, which would cut a whole queue as an addition.
        val query = mediaItems.firstOrNull()?.requestMetadata?.searchQuery
            ?: return scope.future {
                val resolved = resolve(mediaItems)
                val window = castCoordinator.windowed(resolved, startIndex.takeIf { it != C.INDEX_UNSET } ?: 0)
                if (window.items.size == resolved.size) {
                    MediaSession.MediaItemsWithStartPosition(resolved, startIndex, startPositionMs)
                } else {
                    MediaSession.MediaItemsWithStartPosition(window.items, window.startIndex, startPositionMs)
                }
            }

        return scope.future {
            val results = if (carEnabled()) spoken.items(query) else emptyList()
            MediaSession.MediaItemsWithStartPosition(ImmutableList.copyOf(results), 0, C.TIME_UNSET)
        }
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.Main) {
        val count = withContext(Dispatchers.IO) { if (carEnabled()) search.count(query) else 0 }
        session.notifySearchResultChanged(browser, query, count, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
        val results = if (carEnabled()) search.rows(query, page, pageSize) else emptyList()
        LibraryResult.ofItemList(ImmutableList.copyOf(results), params)
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
        browseTree.item(mediaId)
            ?.let { LibraryResult.ofItem(it, null) }
            ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
    }
}

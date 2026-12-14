package dev.loklifay.kitsu.service.session

import android.app.Service
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.datastore.buttonSettingsFor
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.service.HeadsetButtonHandler
import dev.loklifay.kitsu.service.HeadsetKeyMonitor
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.MediaItemMapper.isFavorite
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.applyShuffleOrder
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.cast.CastSource
import dev.loklifay.kitsu.service.mediaItems
import dev.loklifay.kitsu.service.playback.CrossfadeService
import dev.loklifay.kitsu.service.playback.Favorite
import dev.loklifay.kitsu.service.playback.NowPlayingFavorite
import dev.loklifay.kitsu.service.playback.NowPlayingPublisher
import dev.loklifay.kitsu.service.playback.PlaybackTelemetry
import dev.loklifay.kitsu.service.playback.QueuePersistence
import dev.loklifay.kitsu.service.playback.QueueSourceFeeder
import dev.loklifay.kitsu.service.playback.QueueUndo
import dev.loklifay.kitsu.service.playbackOrder
import dev.loklifay.kitsu.service.playerCommandName
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Custom session commands, multi-press headset keys, and the actions gestures are bound to. */
@UnstableApi
@ServiceScoped
class SessionCommandCoordinator @Inject constructor(
    private val service: Service,
    private val trackStatsDao: TrackStatsDao,
    private val castCoordinator: CastCoordinator,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val nowPlaying: NowPlayingPublisher,
    private val nowPlayingFavorite: NowPlayingFavorite,
    private val telemetry: PlaybackTelemetry,
    private val queuePersistence: QueuePersistence,
    private val queueSourceFeeder: QueueSourceFeeder,
    private val queueUndo: QueueUndo,
    private val headsetKeyMonitor: HeadsetKeyMonitor,
    private val inputEventLog: InputEventLog,
    private val activeAudioOutput: ActiveAudioOutput,
    private val crossfadeService: CrossfadeService,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var headsetButtonHandler: HeadsetButtonHandler? = null
    private var experimentalButtonMode = false
    private var favoriteJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            followFavorite(mediaItem)
            setCustomLayout(nowPlayingFavorite.of(mediaItem))
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        headsetButtonHandler = HeadsetButtonHandler(onAction = ::perform)
        followFavorite(host.sessionPlayer.currentMediaItem)

        scope.launch { nowPlayingFavorite.current.filterNotNull().collect(::showFavorite) }
        scope.launch {
            userPreferencesRepository.bluetoothPreferences.collect { prefs ->
                experimentalButtonMode = prefs.experimentalButtonMode
                if (!prefs.experimentalButtonMode) headsetButtonHandler?.release()
                headsetButtonHandler?.preferences = prefs
            }
        }
        scope.launch {
            castCoordinator.sessionStarted.collect { warnAboutUncastableTracks() }
        }
    }

    override fun detach() {
        favoriteJob?.cancel()
        host?.sessionPlayer?.removeListener(playerListener)
        headsetButtonHandler?.release()
        headsetButtonHandler = null
        host = null
    }

    fun connectionResult(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val builder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        // Untrusted controllers keep Media3's defaults: the custom actions mutate the queue and favourites.
        if (!controller.isTrusted) return builder.build()

        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(SessionCommand(Constants.CUSTOM_ACTION_TOGGLE_FAVORITE, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_STOP, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_DISMISS, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_SET_SHUFFLE_ORDER, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_SWITCH_QUEUE, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_PLAY_NEXT, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_PREVIEW_CROSSFADE, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_QUEUE_SOURCE, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_ADD_QUEUE_SOURCE, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_RESTORE_ENTRIES, Bundle.EMPTY))
            .add(SessionCommand(Constants.CUSTOM_ACTION_RESTORE_QUEUE, Bundle.EMPTY))
            .build()

        return builder
            .setAvailableSessionCommands(sessionCommands)
            .setCustomLayout(customLayout(nowPlayingFavorite.of(host?.sessionPlayer?.currentMediaItem)))
            .build()
    }

    /** False for an action this service does not own. */
    fun handleCustomCommand(action: String, args: Bundle): Boolean {
        when (action) {
            Constants.CUSTOM_ACTION_TOGGLE_FAVORITE -> toggleFavorite()

            Constants.CUSTOM_ACTION_STOP -> stopPlayback()

            Constants.CUSTOM_ACTION_DISMISS -> dismissPlayback()

            Constants.CUSTOM_ACTION_SET_SHUFFLE_ORDER ->
                applyShuffleOrder(args.getIntArray(Constants.EXTRA_SHUFFLE_ORDER))

            Constants.CUSTOM_ACTION_SWITCH_QUEUE ->
                queuePersistence.switchTo(args.getLong(Constants.EXTRA_QUEUE_ID))

            Constants.CUSTOM_ACTION_PLAY_NEXT -> playNext(args.mediaItems())

            Constants.CUSTOM_ACTION_RESTORE_ENTRIES -> queueUndo.restoreEntries(args)

            Constants.CUSTOM_ACTION_RESTORE_QUEUE -> queueUndo.restoreQueue(args)

            Constants.CUSTOM_ACTION_PREVIEW_CROSSFADE -> crossfadeService.preview()

            Constants.CUSTOM_ACTION_QUEUE_SOURCE -> queueSourceFeeder.sourceChanged()

            Constants.CUSTOM_ACTION_ADD_QUEUE_SOURCE -> queueSourceFeeder.addSource(
                args.getLong(Constants.EXTRA_SOURCE_GENERATION),
                queueId = args.getLong(Constants.EXTRA_QUEUE_ID),
                next = args.getBoolean(Constants.EXTRA_PLAY_NEXT),
            )

            else -> return false
        }
        return true
    }

    /**
     * Compatibility mode claims PLAY_PAUSE and HEADSETHOOK unless the user recorded other keys (some
     * headsets send PLAY and PAUSE apart, or NEXT). Null leaves the key to Media3.
     */
    fun handleMediaButton(keyEvent: KeyEvent?): Boolean? {
        if (keyEvent == null) return null
        inputEventLog.recordKey(keyEvent, InputSource.SESSION)
        if (headsetKeyMonitor.offer(keyEvent)) return true
        val handler = headsetButtonHandler?.takeIf { experimentalButtonMode }
        val address = activeAudioOutput.bluetooth()?.address
        val settings = handler?.preferences?.buttonSettingsFor(address)
            ?.takeIf { keyEvent.keyCode in it.keys.ifEmpty { DEFAULT_BUTTON_KEYS } }
        return settings?.let { handler.handleMediaButton(keyEvent, it, address ?: "input:${keyEvent.deviceId}") }
    }

    /** Only the input monitor records these. */
    fun onPlayerInteraction(controller: MediaSession.ControllerInfo, playerCommands: Player.Commands) {
        for (index in 0 until playerCommands.size()) {
            val name = playerCommandName(playerCommands.get(index))
            inputEventLog.record(InputSource.CONTROLLER, name, controller.packageName)
        }
    }

    /** The system asked a stopped session to play: a media key with no service running. */
    fun onPlaybackResumption(controller: MediaSession.ControllerInfo) {
        inputEventLog.record(InputSource.CONTROLLER, "PLAYBACK_RESUMPTION", controller.packageName)
    }

    /**
     * Ends playback and the notification but keeps the queue: [Player.stop] keeps the playlist and position,
     * and `Util.handlePlayButtonAction` prepares the idle player again on the next play.
     */
    private fun stopPlayback() {
        val player = host?.sessionPlayer ?: return
        telemetry.saveCurrentPosition()
        player.stop()
        nowPlaying.publish()
        service.stopSelf()
    }

    /**
     * Also drops the track's resume point, or it stays in Home's "Continue" row. The queue is cleared
     * before the stop so the pause listener's position save finds no item to write back.
     */
    private fun dismissPlayback() {
        val player = host?.sessionPlayer ?: return
        val trackId = player.currentMediaItem?.libraryTrackId()
        queueSourceFeeder.dismiss()
        // Clearing an empty player sends no change event.
        queuePersistence.queueReplaced()
        player.clearMediaItems()
        player.stop()
        if (trackId != null) {
            scope.launch(Dispatchers.IO) { trackStatsDao.clearSavedPosition(trackId) }
        }
        nowPlaying.publish()
    }

    fun toggleFavorite() {
        val currentItem = host?.sessionPlayer?.currentMediaItem ?: return
        val trackId = currentItem.libraryTrackId() ?: return
        nowPlayingFavorite.set(trackId, !nowPlayingFavorite.of(currentItem))
    }

    private fun followFavorite(item: MediaItem?) {
        favoriteJob?.cancel()
        favoriteJob = scope.launch { nowPlayingFavorite.follow(item?.libraryTrackId()) }
    }

    private fun showFavorite(favorite: Favorite) {
        val player = host?.sessionPlayer ?: return
        val currentItem = player.currentMediaItem?.takeIf { it.libraryTrackId() == favorite.trackId } ?: return
        // A Cast queue replaces an item by removing and re-adding it, restarting the track, so while
        // casting only [NowPlayingFavorite] carries the heart.
        if (!castCoordinator.isCasting && currentItem.isFavorite() != favorite.isFavorite) {
            val updatedExtras = Bundle(currentItem.mediaMetadata.extras ?: Bundle.EMPTY).apply {
                putBoolean(Constants.EXTRA_IS_FAVORITE, favorite.isFavorite)
            }
            val updatedItem = currentItem.buildUpon()
                .setMediaMetadata(currentItem.mediaMetadata.buildUpon().setExtras(updatedExtras).build())
                .build()
            player.replaceMediaItem(player.currentMediaItemIndex, updatedItem)
        }

        setCustomLayout(favorite.isFavorite)
        nowPlaying.publish()
    }

    fun perform(action: GestureAction) {
        val player = host?.sessionPlayer ?: return
        when (action) {
            GestureAction.NONE -> Unit
            GestureAction.NEXT -> player.seekToNextMediaItem()
            GestureAction.PREVIOUS -> player.seekToPreviousMediaItem()
            GestureAction.PLAY_PAUSE -> Util.handlePlayPauseButtonAction(player)
            GestureAction.PAUSE -> player.pause()
            GestureAction.SEEK_BACK -> player.seekBack()
            GestureAction.SEEK_FORWARD -> player.seekForward()
            GestureAction.FAVORITE -> toggleFavorite()
            GestureAction.SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
        }
    }

    /** A stored action key: a [GestureAction]'s, or the headset's voice assistant. */
    fun perform(key: String) {
        if (key == ASSISTANT_ACTION) {
            startVoiceAssistant()
        } else {
            GestureAction.entries.firstOrNull { it.key == key }?.let(::perform)
        }
    }

    /** Keeps [items] in their own order right after the current track even with shuffle on. */
    private fun playNext(items: List<MediaItem>) {
        val host = host ?: return
        if (items.isEmpty()) return
        val player = host.sessionPlayer
        val index = if (player.mediaItemCount == 0) 0 else player.currentMediaItemIndex + 1
        player.addMediaItems(index, items)
        val exoPlayer = host.exoPlayer
        if (castCoordinator.isCasting || !exoPlayer.shuffleModeEnabled) return
        val playing = playbackOrder(exoPlayer.currentTimeline, shuffled = true)
        val order = orderWithNext(playing, exoPlayer.currentMediaItemIndex, index until index + items.size)
        exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
    }

    /** [order] is timeline indices in playback order; a MediaController cannot call `setShuffleOrder` itself. */
    private fun applyShuffleOrder(order: IntArray?) {
        if (castCoordinator.isCasting) return
        if (order != null) host?.exoPlayer?.applyShuffleOrder(order)
    }

    /** The queue is read on the looper, the files probed on IO. */
    private suspend fun warnAboutUncastableTracks() {
        val host = host ?: return
        val sources = (0 until host.sessionPlayer.mediaItemCount).mapNotNull { index ->
            CastSource.of(host.sessionPlayer.getMediaItemAt(index))
        }
        val unsupported = withContext(Dispatchers.IO) {
            val verdicts = sources.distinct().associateWith(castCoordinator::canPlay)
            sources.count { verdicts[it] == false }
        }
        if (unsupported == 0) return

        host.session.broadcastCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_CAST_FORMAT_WARNING, Bundle.EMPTY),
            Bundle().apply { putInt(Constants.EXTRA_UNSUPPORTED_COUNT, unsupported) },
        )
    }

    @OptIn(UnstableApi::class)
    private fun setCustomLayout(isFavorite: Boolean) {
        host?.session?.setCustomLayout(customLayout(isFavorite))
    }

    private fun customLayout(isFavorite: Boolean): List<CommandButton> {
        val favoriteButton = CommandButton.Builder(
            if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setDisplayName(service.getString(R.string.player_favorite))
            .setCustomIconResId(
                if (isFavorite) R.drawable.ic_widget_favorite else R.drawable.ic_widget_favorite_border,
            )
            .setSessionCommand(SessionCommand(Constants.CUSTOM_ACTION_TOGGLE_FAVORITE, Bundle.EMPTY))
            .build()

        val stopButton = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(service.getString(R.string.action_stop))
            .setCustomIconResId(R.drawable.ic_widget_close)
            .setSessionCommand(SessionCommand(Constants.CUSTOM_ACTION_STOP, Bundle.EMPTY))
            .build()

        return listOf(favoriteButton, stopButton)
    }

    // From the background Android may refuse the activity start without throwing; logcat says so.
    private fun startVoiceAssistant() {
        try {
            service.startActivity(Intent(Intent.ACTION_VOICE_COMMAND).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
        } catch (e: ActivityNotFoundException) {
            KitsuLog.w(TAG, "No voice assistant to start", e, ErrorCategory.PLAYBACK)
        }
    }

    internal companion object {
        private const val TAG = "SessionCommands"

        /** The headset's long-press choice that is not a [GestureAction]. */
        const val ASSISTANT_ACTION = "assistant"

        private val DEFAULT_BUTTON_KEYS = setOf(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)

        /** [order] with the timeline indices [inserted] moved, in timeline order, to play right after [current]. */
        fun orderWithNext(order: List<Int>, current: Int, inserted: IntRange): IntArray {
            val rest = order.filter { it !in inserted }.toMutableList()
            rest.addAll(rest.indexOf(current) + 1, inserted.toList())
            return rest.toIntArray()
        }
    }
}

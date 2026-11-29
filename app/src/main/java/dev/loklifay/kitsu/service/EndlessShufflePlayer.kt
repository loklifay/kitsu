package dev.loklifay.kitsu.service

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import dev.loklifay.kitsu.util.Constants
import kotlin.random.Random

/**
 * Keeps "next" available at the end of a shuffled queue under endless shuffle; it sits on the session because
 * a MediaController drops seek-to-next locally when the player reports no next item.
 */
@UnstableApi
class EndlessShufflePlayer(private val exoPlayer: ExoPlayer) : ForwardingPlayer(exoPlayer) {

    var endlessEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            notifyAvailableCommandsChanged()
        }

    /** Receives the volume controllers ask for; while set, the player's own volume belongs to its owner. */
    var volumeRequests: ((Float) -> Unit)? = null

    private var requestedVolume = 1f
    private var volumeBeforeMute = 1f

    var seekBackIncrementMs: Long = Constants.SEEK_BACK_INCREMENT_MS
        set(value) {
            if (field == value) return
            field = value
            emit(Player.EVENT_SEEK_BACK_INCREMENT_CHANGED) { it.onSeekBackIncrementChanged(value) }
        }

    var seekForwardIncrementMs: Long = Constants.SEEK_FORWARD_INCREMENT_MS
        set(value) {
            if (field == value) return
            field = value
            emit(Player.EVENT_SEEK_FORWARD_INCREMENT_CHANGED) { it.onSeekForwardIncrementChanged(value) }
        }

    /**
     * While set, the session presents itself as remote playback, so the system hands the phone's
     * volume keys to [RemoteVolume] instead of changing the stream (AOSP `MediaSessionRecord.adjustVolume`).
     */
    var remoteVolume: RemoteVolume? = null
        set(value) {
            if (field === value) return
            field = value
            val info = deviceInfo
            val commands = availableCommands
            emit(Player.EVENT_DEVICE_INFO_CHANGED, Player.EVENT_AVAILABLE_COMMANDS_CHANGED) {
                it.onDeviceInfoChanged(info)
                it.onAvailableCommandsChanged(commands)
            }
            notifyDeviceVolumeChanged()
        }

    /** Reports the stream's new level to the session while [remoteVolume] stands in for it. */
    fun notifyDeviceVolumeChanged() {
        if (remoteVolume == null) return
        val volume = deviceVolume
        val muted = isDeviceMuted
        emit(Player.EVENT_DEVICE_VOLUME_CHANGED) { it.onDeviceVolumeChanged(volume, muted) }
    }

    // ForwardingPlayer relays the delegate's own command set verbatim, which would undo the
    // override below, so every listener is wrapped so it sees the corrected set instead.
    private val listenerWrappers = mutableMapOf<Player.Listener, Player.Listener>()

    override fun addListener(listener: Player.Listener) {
        super.addListener(listenerWrappers.getOrPut(listener) { CommandOverridingListener(listener) })
    }

    override fun removeListener(listener: Player.Listener) {
        super.removeListener(listenerWrappers.remove(listener) ?: listener)
    }

    override fun getAvailableCommands(): Player.Commands = withWrapCommands(super.getAvailableCommands())

    override fun isCommandAvailable(command: Int): Boolean =
        (remoteVolume != null && command in DEVICE_VOLUME_COMMANDS) ||
            (canWrap() && command in WRAP_COMMANDS) ||
            (canWrapBack() && command in WRAP_BACK_COMMANDS) ||
            super.isCommandAvailable(command)

    override fun hasNextMediaItem(): Boolean = canWrap() || super.hasNextMediaItem()

    override fun hasPreviousMediaItem(): Boolean = canWrapBack() || super.hasPreviousMediaItem()

    override fun seekToNextMediaItem() {
        if (!reshuffleAndAdvance()) super.seekToNextMediaItem()
    }

    override fun seekToNext() {
        if (!reshuffleAndAdvance()) super.seekToNext()
    }

    override fun seekToPreviousMediaItem() {
        if (!wrapBack()) super.seekToPreviousMediaItem()
    }

    // Late in a track "previous" restarts it, at the head of the order as anywhere else.
    override fun seekToPrevious() {
        if (currentPosition > maxSeekToPreviousPosition || !wrapBack()) super.seekToPrevious()
    }

    override fun getSeekBackIncrement(): Long = seekBackIncrementMs

    override fun getSeekForwardIncrement(): Long = seekForwardIncrementMs

    override fun seekBack() = seekBy(-seekBackIncrementMs)

    override fun seekForward() = seekBy(seekForwardIncrementMs)

    private fun seekBy(offsetMs: Long) {
        val target = currentPosition + offsetMs
        val end = duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        seekTo(target.coerceAtMost(end).coerceAtLeast(0L))
    }

    override fun getDeviceInfo(): DeviceInfo = remoteVolume?.let { remote ->
        DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMinVolume(remote.minVolume)
            .setMaxVolume(remote.maxVolume)
            .build()
    } ?: super.getDeviceInfo()

    override fun getDeviceVolume(): Int = remoteVolume?.volume ?: super.getDeviceVolume()

    override fun isDeviceMuted(): Boolean = remoteVolume?.muted ?: super.isDeviceMuted()

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun setDeviceVolume(volume: Int) {
        remoteVolume?.set(volume, 0) ?: super.setDeviceVolume(volume)
    }

    override fun setDeviceVolume(volume: Int, flags: Int) {
        remoteVolume?.set(volume, flags) ?: super.setDeviceVolume(volume, flags)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun increaseDeviceVolume() {
        remoteVolume?.adjust(1, 0) ?: super.increaseDeviceVolume()
    }

    override fun increaseDeviceVolume(flags: Int) {
        remoteVolume?.adjust(1, flags) ?: super.increaseDeviceVolume(flags)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun decreaseDeviceVolume() {
        remoteVolume?.adjust(-1, 0) ?: super.decreaseDeviceVolume()
    }

    override fun decreaseDeviceVolume(flags: Int) {
        remoteVolume?.adjust(-1, flags) ?: super.decreaseDeviceVolume(flags)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun setDeviceMuted(muted: Boolean) {
        remoteVolume?.setMuted(muted, 0) ?: super.setDeviceMuted(muted)
    }

    override fun setDeviceMuted(muted: Boolean, flags: Int) {
        remoteVolume?.setMuted(muted, flags) ?: super.setDeviceMuted(muted, flags)
    }

    override fun getVolume(): Float = if (volumeRequests != null) requestedVolume else super.getVolume()

    override fun setVolume(volume: Float) {
        val sink = volumeRequests ?: return super.setVolume(volume)
        requestedVolume = volume.coerceIn(0f, 1f)
        sink(requestedVolume)
        emit(Player.EVENT_VOLUME_CHANGED) { it.onVolumeChanged(requestedVolume) }
    }

    override fun mute() {
        if (volumeRequests == null) return super.mute()
        if (requestedVolume > 0f) volumeBeforeMute = requestedVolume
        setVolume(0f)
    }

    override fun unmute() {
        if (volumeRequests == null) return super.unmute()
        setVolume(volumeBeforeMute)
    }

    /** Reshuffles with the finished track first, so "previous" returns to it; false if a next item exists. */
    fun reshuffleAndAdvance(): Boolean {
        if (!canWrap()) return false
        val finished = exoPlayer.currentMediaItemIndex
        val random = Random(System.nanoTime())
        val rest = (0 until exoPlayer.mediaItemCount).filter { it != finished }.shuffled(random)
        val order = intArrayOf(finished) + rest
        exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, random.nextLong()))
        exoPlayer.seekToDefaultPosition(order.getOrElse(1) { finished })
        return true
    }

    private fun wrapBack(): Boolean {
        if (!canWrapBack()) return false
        val tail = exoPlayer.currentTimeline.getLastWindowIndex(true)
        if (tail == C.INDEX_UNSET) return false
        exoPlayer.seekToDefaultPosition(tail)
        return true
    }

    private fun canWrap(): Boolean = endlessEnabled &&
        exoPlayer.shuffleModeEnabled &&
        exoPlayer.mediaItemCount > 0 &&
        !exoPlayer.hasNextMediaItem()

    private fun canWrapBack(): Boolean = endlessEnabled &&
        exoPlayer.shuffleModeEnabled &&
        exoPlayer.mediaItemCount > 0 &&
        !exoPlayer.hasPreviousMediaItem()

    private fun withWrapCommands(commands: Player.Commands): Player.Commands {
        val wrap = canWrap()
        val wrapBack = canWrapBack()
        val remote = remoteVolume != null
        if (!wrap && !wrapBack && !remote) return commands
        return commands.buildUpon()
            .apply { if (wrap) addAll(*WRAP_COMMANDS) }
            .apply { if (wrapBack) addAll(*WRAP_BACK_COMMANDS) }
            .apply { if (remote) addAll(*DEVICE_VOLUME_COMMANDS) }
            .build()
    }

    private fun notifyAvailableCommandsChanged() {
        val commands = availableCommands
        emit(Player.EVENT_AVAILABLE_COMMANDS_CHANGED) { it.onAvailableCommandsChanged(commands) }
    }

    // A ForwardingSimpleBasePlayer above (CastPlayer) refreshes its state only in onEvents.
    private fun emit(vararg events: Int, callback: (Player.Listener) -> Unit) {
        val flags = Player.Events(FlagSet.Builder().addAll(*events).build())
        listenerWrappers.keys.toList().forEach { listener ->
            callback(listener)
            listener.onEvents(this, flags)
        }
    }

    /**
     * Forwards every callback, patching the command set as [getAvailableCommands] does. Written by hand: Kotlin's
     * `by` generates no forwarders for a Java interface's default methods and would swallow events.
     */
    @Suppress("TooManyFunctions")
    private inner class CommandOverridingListener(private val delegate: Player.Listener) : Player.Listener {
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
            delegate.onAvailableCommandsChanged(withWrapCommands(availableCommands))

        override fun onEvents(player: Player, events: Player.Events) = delegate.onEvents(player, events)

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = delegate.onTimelineChanged(timeline, reason)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
            delegate.onMediaItemTransition(mediaItem, reason)

        override fun onTracksChanged(tracks: Tracks) = delegate.onTracksChanged(tracks)

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) =
            delegate.onMediaMetadataChanged(mediaMetadata)

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) =
            delegate.onPlaylistMetadataChanged(mediaMetadata)

        override fun onIsLoadingChanged(isLoading: Boolean) = delegate.onIsLoadingChanged(isLoading)

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onLoadingChanged(isLoading: Boolean) = delegate.onLoadingChanged(isLoading)

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
            delegate.onTrackSelectionParametersChanged(parameters)

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) =
            delegate.onPlayerStateChanged(playWhenReady, playbackState)

        override fun onPlaybackStateChanged(playbackState: Int) = delegate.onPlaybackStateChanged(playbackState)

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            delegate.onPlayWhenReadyChanged(playWhenReady, reason)

        override fun onPlaybackSuppressionReasonChanged(reason: Int) =
            delegate.onPlaybackSuppressionReasonChanged(reason)

        override fun onIsPlayingChanged(isPlaying: Boolean) = delegate.onIsPlayingChanged(isPlaying)

        override fun onRepeatModeChanged(repeatMode: Int) = delegate.onRepeatModeChanged(repeatMode)

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
            delegate.onShuffleModeEnabledChanged(shuffleModeEnabled)

        override fun onPlayerError(error: PlaybackException) = delegate.onPlayerError(error)

        override fun onPlayerErrorChanged(error: PlaybackException?) = delegate.onPlayerErrorChanged(error)

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onPositionDiscontinuity(reason: Int) = delegate.onPositionDiscontinuity(reason)

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = delegate.onPositionDiscontinuity(oldPosition, newPosition, reason)

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
            delegate.onPlaybackParametersChanged(playbackParameters)

        // The increments are this player's own; the delegate's never change.
        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = Unit

        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) = Unit

        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
            delegate.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)

        override fun onAudioSessionIdChanged(audioSessionId: Int) = delegate.onAudioSessionIdChanged(audioSessionId)

        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) =
            delegate.onAudioAttributesChanged(audioAttributes)

        // The owner's mix is not what a controller set; [setVolume] reports that one itself.
        override fun onVolumeChanged(volume: Float) {
            if (volumeRequests == null) delegate.onVolumeChanged(volume)
        }

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) =
            delegate.onSkipSilenceEnabledChanged(skipSilenceEnabled)

        // While [remoteVolume] stands in, the delegate's own reports describe the wrong device.
        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            if (remoteVolume == null) delegate.onDeviceInfoChanged(deviceInfo)
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            if (remoteVolume == null) delegate.onDeviceVolumeChanged(volume, muted)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) = delegate.onVideoSizeChanged(videoSize)

        override fun onSurfaceSizeChanged(width: Int, height: Int) = delegate.onSurfaceSizeChanged(width, height)

        override fun onRenderedFirstFrame() = delegate.onRenderedFirstFrame()

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCues(cues: MutableList<Cue>) = delegate.onCues(cues)

        override fun onCues(cueGroup: CueGroup) = delegate.onCues(cueGroup)

        override fun onMetadata(metadata: Metadata) = delegate.onMetadata(metadata)
    }

    private companion object {
        val WRAP_COMMANDS = intArrayOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        val WRAP_BACK_COMMANDS = intArrayOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)

        // Without an adjust command the platform session is FIXED and refuses volume keys.
        @Suppress("DEPRECATION")
        val DEVICE_VOLUME_COMMANDS = intArrayOf(
            Player.COMMAND_GET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME,
            Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
            Player.COMMAND_ADJUST_DEVICE_VOLUME,
            Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        )
    }
}

/** The phone's volume keys, handed over by the system while the session presents itself as remote. */
interface RemoteVolume {
    val minVolume: Int
    val maxVolume: Int
    val volume: Int
    val muted: Boolean

    /** [direction] is +1 or −1; [flags] are the `AudioManager` flags the system passed on. */
    fun adjust(direction: Int, flags: Int)

    fun set(volume: Int, flags: Int)

    fun setMuted(muted: Boolean, flags: Int)
}

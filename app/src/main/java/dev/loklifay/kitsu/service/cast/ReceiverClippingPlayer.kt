@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service.cast

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.AdPlaybackState
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.source.ForwardingTimeline
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Applies clipping the receiver does not know (`CastTimeline` reports a cue track's whole image); seeks resolve
 * here because `RemoteCastPlayer` sends a default position as an explicit 0, which beats the item's start time.
 */
@UnstableApi
class ReceiverClippingPlayer(player: Player, private val isRemote: () -> Boolean) :
    ForwardingSimpleBasePlayer(player) {

    private val handler = Handler(player.applicationLooper)
    private val endCheck = Runnable { enforceClipEnd() }

    private var sourceTimeline: Timeline? = null
    private var clippedTimeline: Timeline = Timeline.EMPTY

    init {
        addListener(
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = scheduleEndCheck()
            },
        )
    }

    override fun getState(): State {
        val state = super.getState()
        if (!isRemote() || state.timeline.isEmpty) return state
        val builder = state.buildUpon().setPlaylist(clipped(state.timeline), state.currentTracks, state.currentMetadata)
        val clip = receiverClip(state.timeline, state.currentMediaItemIndex) ?: return builder.build()
        val positions = state.contentPositionMsSupplier
        val buffered = state.contentBufferedPositionMsSupplier
        builder
            .setContentPositionMs { clip.trackPositionMs(positions.get()) }
            .setContentBufferedPositionMs { clip.trackPositionMs(buffered.get()) }
        if (state.hasPositionDiscontinuity) {
            builder.setPositionDiscontinuity(
                state.positionDiscontinuityReason,
                clip.trackPositionMs(state.discontinuityPositionMs),
            )
        }
        return builder.build()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val clip = if (mediaItemIndex == C.INDEX_UNSET || !isRemote()) {
            null
        } else {
            receiverClip(player.currentTimeline, mediaItemIndex)
        }
        if (clip == null || !player.isCommandAvailable(COMMAND_SEEK_TO_MEDIA_ITEM)) {
            return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        }
        player.seekTo(mediaItemIndex, clip.imagePositionMs(positionMs))
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        val clip = mediaItems.getOrNull(startIndex)?.takeIf { isRemote() }?.let(ClipSpan::of)
            ?: return super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
        player.setMediaItems(mediaItems, startIndex, clip.imagePositionMs(startPositionMs))
        return Futures.immediateVoidFuture()
    }

    /** Stops the end watch; the player itself is released by whoever built the players under it. */
    fun detach() {
        handler.removeCallbacks(endCheck)
    }

    private fun clipped(timeline: Timeline): Timeline {
        if (timeline !== sourceTimeline) {
            sourceTimeline = timeline
            clippedTimeline = ReceiverClippedTimeline(timeline)
        }
        return clippedTimeline
    }

    /** A receiver may ignore an item's playback duration (`QueueItem` documents none), so the end is watched here. */
    private fun scheduleEndCheck() {
        handler.removeCallbacks(endCheck)
        val remainingMs = remainingInClipMs() ?: return
        val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        handler.postDelayed(endCheck, (remainingMs / speed).toLong().coerceAtLeast(0L) + END_GRACE_MS)
    }

    private fun enforceClipEnd() {
        val remainingMs = remainingInClipMs() ?: return
        if (remainingMs > 0L) {
            scheduleEndCheck()
            return
        }
        when {
            repeatMode == REPEAT_MODE_ONE -> seekTo(currentMediaItemIndex, 0L)
            hasNextMediaItem() -> seekToNextMediaItem()
            else -> pause()
        }
    }

    private fun remainingInClipMs(): Long? {
        if (!isRemote() || !player.isPlaying) return null
        val clip = receiverClip(player.currentTimeline, player.currentMediaItemIndex) ?: return null
        if (clip.endMs == C.TIME_END_OF_SOURCE) return null
        return clip.endMs - player.currentPosition
    }

    private companion object {
        const val END_GRACE_MS = 1_000L
    }
}

/** An item's stretch of its file, in the file's time; [endMs] is `TIME_END_OF_SOURCE` when it runs to the end. */
internal data class ClipSpan(val startMs: Long, val endMs: Long) {

    private val lengthMs: Long? = endMs.takeIf { it != C.TIME_END_OF_SOURCE }?.minus(startMs)

    fun trackPositionMs(imagePositionMs: Long): Long {
        val positionMs = (imagePositionMs - startMs).coerceAtLeast(0L)
        return lengthMs?.let(positionMs::coerceAtMost) ?: positionMs
    }

    fun imagePositionMs(trackPositionMs: Long): Long {
        val positionMs = if (trackPositionMs == C.TIME_UNSET) 0L else trackPositionMs.coerceAtLeast(0L)
        return startMs + (lengthMs?.let(positionMs::coerceAtMost) ?: positionMs)
    }

    companion object {
        fun of(item: MediaItem): ClipSpan? {
            val clipping = item.clippingConfiguration
            if (clipping.startPositionMs == 0L && clipping.endPositionMs == C.TIME_END_OF_SOURCE) return null
            return ClipSpan(clipping.startPositionMs, clipping.endPositionMs)
        }
    }
}

/** The clip of the window at [index] when the window ignores it, as a receiver's does. */
internal fun receiverClip(timeline: Timeline, index: Int): ClipSpan? {
    if (index !in 0 until timeline.windowCount) return null
    return timeline.getWindow(index, Timeline.Window()).receiverClip()
}

private fun Timeline.Window.receiverClip(): ClipSpan? =
    if (isPlaceholder || positionInFirstPeriodUs != 0L) null else ClipSpan.of(mediaItem)

/** Shapes a receiver's windows and periods the way `ClippingMediaSource.ClippingTimeline` shapes local ones. */
@UnstableApi
private class ReceiverClippedTimeline(timeline: Timeline) : ForwardingTimeline(timeline) {

    override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window {
        timeline.getWindow(windowIndex, window, defaultPositionProjectionUs)
        val clip = window.receiverClip() ?: return window
        val startUs = Util.msToUs(clip.startMs)
        window.durationUs = clippedDurationUs(clip, window.durationUs)
        window.positionInFirstPeriodUs = startUs
        window.defaultPositionUs = 0L
        return window
    }

    override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period {
        timeline.getPeriod(periodIndex, period, setIds)
        val window = timeline.getWindow(period.windowIndex, Window())
        val clip = window.receiverClip() ?: return period
        val startUs = Util.msToUs(clip.startMs)
        val durationUs = clippedDurationUs(clip, window.durationUs)
        val periodDurationUs = if (durationUs == C.TIME_UNSET) C.TIME_UNSET else durationUs + startUs
        return period.set(
            period.id,
            period.uid,
            period.windowIndex,
            periodDurationUs,
            -startUs,
            AdPlaybackState.NONE,
            period.isPlaceholder,
        )
    }

    private fun clippedDurationUs(clip: ClipSpan, imageDurationUs: Long): Long = when {
        clip.endMs != C.TIME_END_OF_SOURCE -> Util.msToUs(clip.endMs - clip.startMs)
        imageDurationUs == C.TIME_UNSET -> C.TIME_UNSET
        else -> imageDurationUs - Util.msToUs(clip.startMs)
    }
}

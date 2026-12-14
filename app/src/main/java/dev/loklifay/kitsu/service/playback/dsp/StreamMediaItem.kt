package dev.loklifay.kitsu.service.playback.dsp

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi

/**
 * The item a flushed stream belongs to; the sink flushes its processors with each new stream's timeline
 * and period, and after a seek. [period] and [window] are the caller's to reuse.
 */
@UnstableApi
internal fun AudioProcessor.StreamMetadata.mediaItem(period: Timeline.Period, window: Timeline.Window): MediaItem? =
    periodUid?.let { timeline.mediaItemOf(it, period, window) }

/** The uid of the window [mediaItem] was read from; stable while the queue is edited. */
@UnstableApi
internal fun AudioProcessor.StreamMetadata.windowUid(period: Timeline.Period, window: Timeline.Window): Any? {
    val index = periodUid?.let(timeline::getIndexOfPeriod) ?: return null
    if (index == C.INDEX_UNSET) return null
    return timeline.getWindow(timeline.getPeriod(index, period).windowIndex, window).uid
}

/** The item whose window holds the period [periodUid]; null when this timeline does not know the period. */
internal fun Timeline.mediaItemOf(periodUid: Any, period: Timeline.Period, window: Timeline.Window): MediaItem? {
    val index = getIndexOfPeriod(periodUid)
    if (index == C.INDEX_UNSET) return null
    return getWindow(getPeriod(index, period).windowIndex, window).mediaItem
}

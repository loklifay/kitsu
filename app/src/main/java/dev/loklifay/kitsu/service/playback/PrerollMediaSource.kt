@file:OptIn(UnstableApi::class, ExperimentalApi::class)

package dev.loklifay.kitsu.service.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.source.WrappingMediaSource
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Loads a cue image [PREROLL_US] early: Media3 1.11's `SampleQueue` drops all-sync samples (FLAC, PCM) before the
 * load position, including the frame holding a cue track's first sample, which the sample-exact sink then cuts.
 */
@UnstableApi
class PrerollMediaSource(source: MediaSource) : WrappingMediaSource(source) {

    override fun createPeriod(id: MediaSource.MediaPeriodId, allocator: Allocator, startPositionUs: Long): MediaPeriod =
        PrerollMediaPeriod(mediaSource.createPeriod(id, allocator, earlier(startPositionUs)))

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        require(mediaPeriod is PrerollMediaPeriod)
        mediaSource.releasePeriod(mediaPeriod.period)
    }

    internal companion object {
        /** Several FLAC frames of the largest size a subset stream may use, and a PCM chunk. */
        const val PREROLL_US = 500_000L

        fun earlier(positionUs: Long): Long = (positionUs - PREROLL_US).coerceAtLeast(0L)
    }
}

/** Every position goes to [period] [PrerollMediaSource.PREROLL_US] earlier, and comes back as it was asked. */
@UnstableApi
internal class PrerollMediaPeriod(val period: MediaPeriod) :
    MediaPeriod,
    MediaPeriod.Callback {

    private var callback: MediaPeriod.Callback? = null

    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        this.callback = callback
        period.prepare(this, PrerollMediaSource.earlier(positionUs))
    }

    override fun maybeThrowPrepareError() = period.maybeThrowPrepareError()

    override fun getTrackGroups(): TrackGroupArray = period.trackGroups

    override fun selectTracks(
        selections: Array<out ExoTrackSelection?>,
        mayRetainStreamFlags: BooleanArray,
        streams: Array<SampleStream?>,
        streamResetFlags: BooleanArray,
        positionUs: Long,
    ): Long = askedFor(
        positionUs,
        period.selectTracks(selections, mayRetainStreamFlags, streams, streamResetFlags, earlier(positionUs)),
    )

    override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) =
        period.discardBuffer(earlier(positionUs), toKeyframe)

    override fun readDiscontinuity(): Long = period.readDiscontinuity()

    override fun setUsesStreamPrerollFlags() = period.setUsesStreamPrerollFlags()

    override fun seekToUs(positionUs: Long): Long = askedFor(positionUs, period.seekToUs(earlier(positionUs)))

    override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long =
        period.getAdjustedSeekPositionUs(positionUs, seekParameters)

    override fun getBufferedPositionUs(): Long = period.bufferedPositionUs

    override fun getNextLoadPositionUs(): Long = period.nextLoadPositionUs

    override fun continueLoading(loadingInfo: LoadingInfo): Boolean = period.continueLoading(loadingInfo)

    override fun isLoading(): Boolean = period.isLoading

    override fun reevaluateBuffer(positionUs: Long) = period.reevaluateBuffer(positionUs)

    override fun setEndPositionUs(endPositionUs: Long): Long = period.setEndPositionUs(endPositionUs)

    override fun onPrepared(mediaPeriod: MediaPeriod) {
        callback?.onPrepared(this)
    }

    override fun onContinueLoadingRequested(source: MediaPeriod) {
        callback?.onContinueLoadingRequested(this)
    }

    private fun earlier(positionUs: Long): Long = PrerollMediaSource.earlier(positionUs)

    /** The position the player asked for when [period] went where it was sent, else wherever it went. */
    private fun askedFor(positionUs: Long, actualUs: Long): Long =
        if (actualUs == earlier(positionUs)) positionUs else actualUs
}

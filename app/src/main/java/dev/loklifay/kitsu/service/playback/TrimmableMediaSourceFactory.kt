@file:OptIn(UnstableApi::class, ExperimentalApi::class)

package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import dev.loklifay.kitsu.service.MediaItemMapper.cue
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId

/**
 * Media3's default sources, but every library track is a [ClippingMediaSource] even unclipped: only that takes
 * a new end through `replaceMediaItems` while playing, a plain progressive source silently ignores it (1.11).
 */
@UnstableApi
class TrimmableMediaSourceFactory(context: Context) : MediaSource.Factory {

    private val delegate = DefaultMediaSourceFactory(context).setEnableClippingInMediaPeriod(true)
    private val progressive = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        if (mediaItem.cue() != null) {
            return ClippingMediaSource.Builder(PrerollMediaSource(progressive.createMediaSource(mediaItem)))
                .setClippingConfiguration(mediaItem.clippingConfiguration)
                .setEnableClippingInMediaPeriod(true)
                .build()
        }
        val source = delegate.createMediaSource(mediaItem)
        if (source is ClippingMediaSource || mediaItem.libraryTrackId() == null) return source
        return ClippingMediaSource.Builder(source).setEnableClippingInMediaPeriod(true).build()
    }

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply {
        delegate.setDrmSessionManagerProvider(provider)
        progressive.setDrmSessionManagerProvider(provider)
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
        delegate.setLoadErrorHandlingPolicy(policy)
        progressive.setLoadErrorHandlingPolicy(policy)
    }

    override fun getSupportedTypes(): IntArray = delegate.supportedTypes
}

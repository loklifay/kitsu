package dev.loklifay.kitsu.service.cast

import androidx.core.net.toUri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaQueueItem
import dev.loklifay.kitsu.util.Constants
import java.io.File

/**
 * Republishes the track and cover through [CastMediaServer] (the default sends `file://` verbatim) and
 * carries clipping, which the default drops, as start time and duration for [ReceiverClippingPlayer].
 */
@UnstableApi
class CastMediaItemConverter(private val server: CastMediaServer) : MediaItemConverter {

    private val delegate = DefaultMediaItemConverter()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val queueItem = delegate.toMediaQueueItem(mediaItem.forCasting())
        val startMs = mediaItem.clippingConfiguration.startPositionMs
        val endMs = mediaItem.clippingConfiguration.endPositionMs
        if (startMs == 0L && endMs == C.TIME_END_OF_SOURCE) return queueItem
        val builder = MediaQueueItem.Builder(queueItem)
        if (startMs > 0L) builder.setStartTime(startMs / MILLIS_PER_SECOND)
        if (endMs != C.TIME_END_OF_SOURCE) builder.setPlaybackDuration((endMs - startMs) / MILLIS_PER_SECOND)
        return builder.build()
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val item = delegate.toMediaItem(mediaQueueItem)
        val startMs = (mediaQueueItem.startTime.takeIf { it.isFinite() && it > 0.0 } ?: 0.0) * MILLIS_PER_SECOND
        val playbackDuration = mediaQueueItem.playbackDuration
        val endMs = if (playbackDuration.isFinite() && playbackDuration > 0.0) {
            (startMs + playbackDuration * MILLIS_PER_SECOND).toLong()
        } else {
            C.TIME_END_OF_SOURCE
        }
        if (startMs == 0.0 && endMs == C.TIME_END_OF_SOURCE) return item
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs.toLong())
            .setEndPositionMs(endMs)
            .build()
        return item.buildUpon().setClippingConfiguration(clipping).build()
    }

    private fun MediaItem.forCasting(): MediaItem {
        val filePath = mediaMetadata.extras?.getString(Constants.EXTRA_FILE_PATH)
        val mediaUrl = filePath?.let { server.urlFor(File(it)) } ?: return this
        val coverUrl = mediaMetadata.artworkUri
            ?.takeIf { it.scheme == "file" }
            ?.path
            ?.let { server.urlFor(File(it)) }

        return buildUpon()
            .setUri(mediaUrl)
            .setMimeType(castContentType(File(filePath)).toString())
            .setMediaMetadata(
                mediaMetadata.buildUpon()
                    .setArtworkUri(coverUrl?.toUri() ?: mediaMetadata.artworkUri)
                    .build(),
            )
            .build()
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1000.0
    }
}

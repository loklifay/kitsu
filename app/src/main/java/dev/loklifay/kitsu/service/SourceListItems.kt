package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.util.Constants

// A long queue's items name their place in the queue's source list, and which list that is.

/** Where a long queue's item stands in the queue's source list; null for one added by hand. */
fun MediaItem.sourcePosition(): Int? = mediaMetadata.extras?.takeIf { it.containsKey(Constants.EXTRA_SOURCE_POSITION) }
    ?.getInt(Constants.EXTRA_SOURCE_POSITION)

fun MediaItem.sourceGeneration(): Long? =
    mediaMetadata.extras?.takeIf { it.containsKey(Constants.EXTRA_SOURCE_GENERATION) }
        ?.getLong(Constants.EXTRA_SOURCE_GENERATION)

fun MediaItem.fromSource(position: Int, generation: Long): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        putInt(Constants.EXTRA_SOURCE_POSITION, position)
        putLong(Constants.EXTRA_SOURCE_GENERATION, generation)
    }
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}

/** The stored row of a library item, keeping its place in a source list; null for anything else. */
fun MediaItem.toQueueRow(): QueueRow? = libraryTrackId()?.let { QueueRow(it, sourcePosition(), sourceGeneration()) }

/** [this], rebuilt from its row, keeping the place in a source list held by [entry], the queue entry it replaces. */
fun MediaItem.inPlaceOf(entry: MediaItem): MediaItem {
    val position = entry.sourcePosition() ?: return this
    val generation = entry.sourceGeneration() ?: return this
    return fromSource(position, generation)
}

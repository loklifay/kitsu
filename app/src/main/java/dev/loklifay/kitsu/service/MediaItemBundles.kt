package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.os.BundleCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import dev.loklifay.kitsu.util.Constants

/** [items] as a custom command argument, URIs included. */
@OptIn(UnstableApi::class)
fun Bundle.putMediaItems(items: List<MediaItem>) = putParcelableArrayList(
    Constants.EXTRA_MEDIA_ITEMS,
    items.mapTo(ArrayList()) { it.toBundleIncludeLocalConfiguration(MediaLibraryInfo.INTERFACE_VERSION) },
)

@OptIn(UnstableApi::class)
fun Bundle.mediaItems(): List<MediaItem> =
    BundleCompat.getParcelableArrayList(this, Constants.EXTRA_MEDIA_ITEMS, Bundle::class.java)
        .orEmpty()
        .map { MediaItem.fromBundle(it, MediaLibraryInfo.INTERFACE_VERSION) }

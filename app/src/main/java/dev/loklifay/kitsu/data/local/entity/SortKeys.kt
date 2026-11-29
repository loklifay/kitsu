package dev.loklifay.kitsu.data.local.entity

import dev.loklifay.kitsu.data.search.toSortKey

// The DAOs apply these on every insert and update, so a `copy` that changes a name cannot leave its key stale.

// A sort tag replaces the name it sorts, so "The Beatles" tagged "Beatles, The" sorts under B.

fun TrackEntity.withSortKeys(): TrackEntity = copy(
    titleKey = (titleSort ?: title).toSortKey(),
    artistKey = (artistSort ?: artist).toSortKey(),
    albumKey = album?.let { albumSort ?: it }?.toSortKey(),
    fileNameKey = fileName.toSortKey(),
)

fun AlbumEntity.withSortKeys(): AlbumEntity =
    copy(nameKey = (nameSort ?: name).toSortKey(), artistKey = artist?.let { artistSort ?: it }?.toSortKey())

fun ArtistEntity.withSortKeys(): ArtistEntity = copy(nameKey = (nameSort ?: name).toSortKey())

fun FolderEntity.withSortKeys(): FolderEntity = copy(nameKey = name.toSortKey())

fun PlaylistEntity.withSortKeys(): PlaylistEntity = copy(nameKey = name.toSortKey())

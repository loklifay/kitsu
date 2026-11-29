package dev.loklifay.kitsu.data.local.entity

import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackStats

fun TrackEntity.toDomain() = Track(
    id = id, title = title, artist = artist, albumArtist = albumArtist,
    album = album, albumId = albumId, genre = genre, year = year,
    trackNumber = trackNumber, discNumber = discNumber, duration = duration,
    filePath = filePath, fileName = fileName, fileSize = fileSize,
    mimeType = mimeType, bitrate = bitrate, sampleRate = sampleRate, bitsPerSample = bitsPerSample,
    artworkUri = artworkUri, folderId = folderId, isFavorite = isFavorite,
    isHidden = isHidden, hiddenFromLibrary = hiddenFromLibrary, dateAdded = dateAdded, cue = cue,
    extended = extendedTags,
)

fun TrackWithStats.toDomain() = track.toDomain().copy(
    stats = TrackStats(
        playCount = playCount ?: 0,
        lastPlayedAt = lastPlayedAt,
        savedPosition = savedPosition ?: 0,
    ),
)

fun AlbumEntity.toDomain() = Album(
    id = id,
    name = name,
    artist = artist,
    albumArtist = albumArtist,
    year = year,
    artworkUri = artworkUri,
    trackCount = trackCount,
    totalDuration = totalDuration,
    sortName = nameSort,
    artistSortName = artistSort,
)

fun ArtistEntity.toDomain() = Artist(
    id = id,
    name = name,
    artworkUri = artworkUri,
    trackCount = trackCount,
    albumCount = albumCount,
    sortName = nameSort,
)

fun FolderEntity.toDomain() = Folder(
    id = id,
    path = path,
    name = name,
    parentPath = parentPath,
    trackCount = trackCount,
    isHidden = isHidden,
    isExcluded = isExcluded,
)

fun PlaylistEntity.toDomain(): Playlist {
    val rules = smartRules?.let(SmartRulesJson::decode)
    return Playlist(
        id = id, name = name, description = description, coverUri = coverUri,
        isSmart = isSmart,
        smartRules = rules, hasUnreadableRules = smartRules != null && rules == null,
        trackCount = trackCount, totalDuration = totalDuration,
        isPinned = isPinned, sortOrder = sortOrder,
        createdAt = createdAt, updatedAt = updatedAt,
        icon = icon, sortMode = sortMode,
    )
}

fun RadioStationEntity.toDomain() = RadioStation(id = id, name = name, url = url, lastPlayedAt = lastPlayedAt)

package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.domain.service.tags.AudioTags
import java.io.File

/**
 * Overlays a raw AAC file's own ID3 tag on what MediaStore or the retriever report (file name as title, folder as
 * album), as neither reads that tag. Other files are returned unchanged.
 */
internal fun ScannedTrackData.withHiddenTags(): ScannedTrackData {
    val tags = AudioTags.readHiddenFromPlatform(File(filePath)) ?: return this
    return copy(
        title = tags.title ?: title,
        artist = tags.artist ?: artist,
        albumArtist = tags.albumArtist ?: albumArtist,
        album = tags.album ?: album,
        genre = tags.genre ?: genre,
        year = parseTagYear(tags.year) ?: year,
        trackNumber = tags.trackNumber ?: trackNumber,
        discNumber = tags.discNumber ?: discNumber,
        composer = tags.composer ?: composer,
        albumMayBeFolderName = albumMayBeFolderName && tags.album == null,
    )
}

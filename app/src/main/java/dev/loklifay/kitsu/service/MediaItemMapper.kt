@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.util.Constants
import java.io.File

object MediaItemMapper {

    /**
     * The notification, the lock screen and Android Auto read the artist straight off the item,
     * so [unknownArtist] fills an empty tag.
     */
    fun Track.toMediaItem(unknownArtist: String): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { unknownArtist })
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setGenre(genre)
            .setTrackNumber(trackNumber)
            .setDiscNumber(discNumber)
            .setRecordingYear(year)
            .setComposer(extended.composer)
            // Survives IPC, so the queue screen can show a length for rows that are not playing.
            .setDurationMs(duration)
            .setArtworkUri(artworkUri?.let { Uri.parse(it) })
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(
                Bundle().apply {
                    putLong(Constants.EXTRA_TRACK_ID, id)
                    putString(Constants.EXTRA_FILE_PATH, filePath)
                    // A document's URI has no extension to derive the type from.
                    if (filePath.startsWith("content://")) putString(Constants.EXTRA_MIME_TYPE, mimeType)
                    putBoolean(Constants.EXTRA_IS_FAVORITE, isFavorite)
                    if (folderId != null) putLong(Constants.EXTRA_FOLDER_ID, folderId)
                    if (albumId != null) putLong(Constants.EXTRA_ALBUM_ID, albumId)
                    // The artist field carries a placeholder; this flag marks the tag as empty.
                    if (artist.isBlank()) putBoolean(Constants.EXTRA_ARTIST_UNKNOWN, true)
                    cue?.let { putCue(it) }
                    putClassical(extended)
                },
            )
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(filePath.toMediaUri())
            .setClippingConfiguration(cue.clipping())
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * A cue track plays its stretch of the image as a clipped item, so position zero is the start of
     * the track: lyrics, bookmarks, resume points and the seek bar all count from there.
     */
    fun TrackCue?.clipping(): MediaItem.ClippingConfiguration = this?.let { cue ->
        MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(cue.startUs)
            .setEndPositionUs(cue.endUs ?: C.TIME_END_OF_SOURCE)
            .build()
    } ?: MediaItem.ClippingConfiguration.UNSET

    /** Carried in the extras as well: the clipping alone cannot tell a cue track from a trimmed end. */
    fun Bundle.putCue(cue: TrackCue) {
        putInt(Constants.EXTRA_CUE_TRACK, cue.number)
        putLong(Constants.EXTRA_CUE_START_US, cue.startUs)
        cue.endUs?.let { putLong(Constants.EXTRA_CUE_END_US, it) }
        putString(Constants.EXTRA_CUE_SHEET, cue.sheetPath)
    }

    fun MediaItem.cue(): TrackCue? = mediaMetadata.extras?.cue()

    private fun Bundle.cue(): TrackCue? {
        val number = getInt(Constants.EXTRA_CUE_TRACK).takeIf { it > 0 } ?: return null
        val sheet = getString(Constants.EXTRA_CUE_SHEET) ?: return null
        val endUs = if (containsKey(Constants.EXTRA_CUE_END_US)) getLong(Constants.EXTRA_CUE_END_US) else null
        return TrackCue(number, getLong(Constants.EXTRA_CUE_START_US), endUs, sheet)
    }

    /**
     * A saved stream as a queue item. The non-numeric media id tells queue persistence not to write it down, and
     * `MEDIA_TYPE_RADIO_STATION` tells downstream the title may be replaced as it plays.
     */
    fun RadioStation.toRadioMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(RADIO_MEDIA_ID_PREFIX + id)
        .setUri(Uri.parse(url))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build(),
        )
        .build()

    fun MediaItem.isRadioStation(): Boolean = mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_RADIO_STATION

    fun MediaItem.radioStationId(): Long? = radioStationIdOf(mediaId)

    fun radioStationIdOf(mediaId: String?): Long? =
        mediaId?.takeIf { it.startsWith(RADIO_MEDIA_ID_PREFIX) }?.removePrefix(RADIO_MEDIA_ID_PREFIX)?.toLongOrNull()

    /**
     * ICY metadata carries the song while the queue item holds the station: the song becomes the
     * title and the station moves to the artist line.
     */
    fun Track.withStreamTitle(streamTitle: CharSequence?): Track {
        val song = streamTitle?.toString()?.trim().orEmpty()
        return if (song.isEmpty() || song == title) this else copy(title = song, artist = title)
    }

    /** Plain paths go through [Uri.fromFile]: [Uri.parse] reads `#` and `?` as delimiters and opens the wrong file. */
    fun String.toMediaUri(): Uri = when {
        startsWith("content://") ||
            startsWith("file://") ||
            startsWith("http://") ||
            startsWith("https://") -> Uri.parse(this)

        else -> Uri.fromFile(File(this))
    }

    /**
     * Rebuilds a [Track] from what a session carries (file size is unknown after IPC). [durationMs], the playable
     * length that trimmed silence shortens, stands in only when the item has none: LRCLIB matches by the file's.
     */
    fun MediaItem.toTrack(durationMs: Long = 0L, favoriteOverride: Boolean? = null): Track {
        val extras = mediaMetadata.extras
        val filePath = extras?.getString(Constants.EXTRA_FILE_PATH).orEmpty()
        return Track(
            id = mediaId.toLongOrNull() ?: 0L,
            // The file name needs no localized placeholder.
            title = mediaMetadata.title?.toString() ?: filePath.substringAfterLast('/').substringBeforeLast('.'),
            artist = if (extras?.getBoolean(Constants.EXTRA_ARTIST_UNKNOWN) == true) {
                ""
            } else {
                mediaMetadata.artist?.toString().orEmpty()
            },
            albumArtist = mediaMetadata.albumArtist?.toString(),
            album = mediaMetadata.albumTitle?.toString(),
            genre = mediaMetadata.genre?.toString(),
            year = mediaMetadata.recordingYear,
            trackNumber = mediaMetadata.trackNumber,
            discNumber = mediaMetadata.discNumber,
            duration = mediaMetadata.durationMs?.takeIf { it > 0 } ?: durationMs,
            filePath = filePath,
            fileName = filePath.substringAfterLast('/'),
            fileSize = 0,
            mimeType = extras?.getString(Constants.EXTRA_MIME_TYPE),
            artworkUri = mediaMetadata.artworkUri?.toString(),
            folderId = extras?.getLong(Constants.EXTRA_FOLDER_ID)?.takeIf { it != 0L },
            albumId = extras?.getLong(Constants.EXTRA_ALBUM_ID)?.takeIf { it != 0L },
            isFavorite = favoriteOverride ?: extras?.getBoolean(Constants.EXTRA_IS_FAVORITE) ?: false,
            extended = extendedTags(),
            cue = extras?.cue(),
        )
    }

    fun MediaItem.trackId(): Long? = mediaId.toLongOrNull()

    /** The library row this item plays; null for a stream or an externally opened file, whose ids are not rows. */
    fun MediaItem.libraryTrackId(): Long? = mediaId.toLongOrNull()?.takeIf { it > 0 }

    fun MediaItem.albumId(): Long? = mediaMetadata.extras?.getLong(Constants.EXTRA_ALBUM_ID)?.takeIf { it > 0 }

    fun MediaItem.folderId(): Long? = mediaMetadata.extras?.getLong(Constants.EXTRA_FOLDER_ID)?.takeIf { it > 0 }

    fun MediaItem.isFavorite(): Boolean = mediaMetadata.extras?.getBoolean(Constants.EXTRA_IS_FAVORITE) ?: false

    fun List<Track>.toMediaItems(unknownArtist: String): List<MediaItem> = map { it.toMediaItem(unknownArtist) }

    /** Not a number, so `mediaId.toLongOrNull()` keeps meaning "a track in the library". */
    private const val RADIO_MEDIA_ID_PREFIX = "radio:"
}

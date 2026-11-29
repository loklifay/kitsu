package dev.loklifay.kitsu.data.scanner

import android.media.MediaMetadataRetriever
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What a file's own album tag says, as opposed to what MediaStore reports for it. */
sealed interface AlbumTag {
    data class Present(val album: String) : AlbumTag

    data object Absent : AlbumTag

    data object Unreadable : AlbumTag
}

/**
 * MediaStore reports the folder name as the album of an untagged file and does not mark it as such.
 * Only the file itself can tell the two apart.
 */
@Singleton
class AlbumTagProbe @Inject constructor() {

    // MediaMetadataRetriever throws on files it cannot open; reported as Unreadable.
    @Suppress("TooGenericExceptionCaught")
    fun read(filePath: String): AlbumTag {
        AudioTags.readHiddenFromPlatform(File(filePath))?.let { tags ->
            return tags.album?.let(AlbumTag::Present) ?: AlbumTag.Absent
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            cleanMetadata(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), default = null)
                ?.let(AlbumTag::Present)
                ?: AlbumTag.Absent
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Cannot read the album tag of $filePath", e, category = ErrorCategory.SCANNER)
            AlbumTag.Unreadable
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val TAG = "AlbumTagProbe"
    }
}

/** Replaces a possibly folder-named album with the file's own tag; kept as is when the file is unreadable. */
fun ScannedTrackData.withVerifiedAlbum(probe: AlbumTagProbe): ScannedTrackData {
    if (!albumMayBeFolderName) return this
    return when (val tag = probe.read(filePath)) {
        is AlbumTag.Present -> copy(album = tag.album, albumMayBeFolderName = false)
        AlbumTag.Absent -> copy(album = null, albumMayBeFolderName = false)
        AlbumTag.Unreadable -> this
    }
}

package dev.loklifay.kitsu.domain.service

import android.media.MediaMetadataRetriever
import android.net.Uri
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys.putExtended
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys.putMusicBrainz
import dev.loklifay.kitsu.domain.service.tags.FileExtendedTags
import dev.loklifay.kitsu.domain.service.tags.ReplayGainTagKeys.putReplayGain
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentFieldKey
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.jaudiotagger.tag.vorbiscomment.util.Base64Coder

/**
 * Writes tags into the audio container itself: a full scan overwrites anything held only in MediaStore.
 * Tags go into a copy that [FileReplacer] swaps in once it reads back, so a failure leaves no half-written file.
 */
@Singleton
class FileTagWriter @Inject constructor(private val fileReplacer: FileReplacer) {

    /**
     * Rewrites the tags of [filePath]. [mediaUri] is the route for a file that is not directly writable
     * (on Android 11+ without all-files access the only one) and needs the caller's consent already granted.
     */
    suspend fun write(
        filePath: String,
        mediaUri: Uri?,
        updates: TrackMetadataUpdate,
        artwork: ByteArray? = null,
        removeArtwork: Boolean = false,
    ): FileTagWriteResult = rewrite(filePath, mediaUri) { _, tag ->
        updates.applyTo(tag)
        when {
            artwork != null -> tag.putArtwork(artwork)
            removeArtwork -> tag.deleteArtworkField()
        }
    }

    /**
     * Writes [sheet] as the `CUESHEET` comment of a FLAC image, replacing any such comment whatever its case.
     * The format's own CUESHEET block is carried over untouched.
     */
    suspend fun writeCueSheet(filePath: String, mediaUri: Uri?, sheet: String): FileTagWriteResult =
        rewrite(filePath, mediaUri) { _, tag ->
            require(tag is FlacTag) { "Only a FLAC image carries a cue sheet comment" }
            val names = tag.fields.asSequence().map { it.id }.filter { it.equals(CUESHEET_FIELD, ignoreCase = true) }
            names.toSet().forEach(tag::deleteField)
            tag.setField(CUESHEET_FIELD, sheet)
        }

    /** Puts Kitsu's measurement into the file as its ReplayGain tags, replacing any gains it carried. */
    suspend fun writeReplayGain(filePath: String, mediaUri: Uri?, values: ReplayGainValues): FileTagWriteResult =
        rewrite(filePath, mediaUri) { copy, tag -> tag.putReplayGain(values, opus = AudioTags.isOpus(copy)) }

    // jaudiotagger throws any of six checked exceptions on a malformed container, plus IO and security ones;
    // every one means "this file was not rewritten".
    @Suppress("TooGenericExceptionCaught")
    private suspend fun rewrite(filePath: String, mediaUri: Uri?, edit: (File, Tag) -> Unit): FileTagWriteResult {
        val file = File(filePath)
        return when {
            !AudioTags.isWritable(file.extension) -> FileTagWriteResult.Unsupported

            !file.exists() -> FileTagWriteResult.Failed("File not found")

            !file.canWrite() && mediaUri == null -> FileTagWriteResult.Failed("File not found in MediaStore")

            else -> try {
                fileReplacer.edit(file, mediaUri) { copy ->
                    AudioTags.edit(copy) { tag -> edit(copy, tag) }
                    AudioTags.read(copy)
                }
                FileTagWriteResult.Written
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Failed to write tags into ${file.name}", e, category = ErrorCategory.FILE_SYSTEM)
                FileTagWriteResult.Failed(e.message ?: "Tag write failed")
            }
        }
    }

    /**
     * Carries the tags Kitsu keeps and the front cover of [source] over to [target].
     * False unless [target] reads back with the extended tags and MusicBrainz ids of [source].
     */
    @Suppress("TooGenericExceptionCaught") // same boundary as [rewrite]
    suspend fun copyTags(source: File, target: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val fields = readFields(source)
            AudioTags.edit(target) { tag ->
                fields.values.forEach { (key, value) -> tag.put(key, value) }
                fields.extended?.let { extended ->
                    extended.tags.toMap().forEach { (field, value) -> tag.putExtended(field, value) }
                    tag.putMusicBrainz(extended.musicBrainz)
                }
                fields.artwork?.let { tag.putArtwork(it.first, it.second) }
            }
            fields.extended == null || holdsExtended(target, fields.extended)
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Failed to copy tags into ${target.name}", e, category = ErrorCategory.FILE_SYSTEM)
            false
        }
    }

    private fun holdsExtended(target: File, expected: FileExtendedTags): Boolean {
        val written = AudioTags.read(target)?.let(ExtendedTagKeys::read)
        val complete = written?.tags == expected.tags && written.musicBrainz == expected.musicBrainz
        if (!complete) {
            KitsuLog.w(TAG, "${target.name} did not take every tag", category = ErrorCategory.FILE_SYSTEM)
        }
        return complete
    }

    private class CopiedFields(
        val values: List<Pair<FieldKey, String>>,
        val artwork: Pair<ByteArray, String>?,
        val extended: FileExtendedTags? = null,
    )

    @Suppress("TooGenericExceptionCaught") // jaudiotagger's checked exceptions all mean "use the retriever"
    private fun readFields(source: File): CopiedFields = try {
        val tag = AudioTags.read(source) ?: throw IllegalStateException("No tag Kitsu can read")
        val artwork = tag.firstArtwork
        CopiedFields(
            values = COPIED_KEYS.mapNotNull { key ->
                tag.getFirst(key)?.takeIf { it.isNotBlank() }?.let { key to it }
            },
            artwork = artwork?.binaryData?.let { bytes ->
                bytes to (artwork.mimeType?.takeIf { it.isNotBlank() } ?: JPEG_MIME_TYPE)
            },
            extended = ExtendedTagKeys.read(tag),
        )
    } catch (e: Exception) {
        KitsuLog.i(TAG, "Reading ${source.name} through the platform: ${e.message}")
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(source.path)
            CopiedFields(
                values = RETRIEVER_KEYS.mapNotNull { (key, metadata) ->
                    retriever.extractMetadata(metadata)?.takeIf { it.isNotBlank() }?.let { key to it }
                },
                artwork = retriever.embeddedPicture?.let { it to JPEG_MIME_TYPE },
            )
        } finally {
            retriever.release()
        }
    }

    private fun TrackMetadataUpdate.applyTo(tag: Tag) {
        tag.put(FieldKey.TITLE, title)
        tag.put(FieldKey.ARTIST, artist)
        tag.put(FieldKey.ALBUM, album)
        tag.put(FieldKey.ALBUM_ARTIST, albumArtist)
        tag.put(FieldKey.GENRE, genre)
        tag.put(FieldKey.YEAR, if (clearYear) "" else year?.toString())
        tag.put(FieldKey.TRACK, trackNumber?.toString())
        tag.put(FieldKey.DISC_NO, discNumber?.toString())
        extended.forEach { (field, value) -> tag.putExtended(field, value) }
        musicBrainz?.let { tag.putMusicBrainz(it) }
    }

    /** Null means the editor left the field alone; blank means the user cleared it. */
    private fun Tag.put(key: FieldKey, value: String?) = when {
        value == null -> Unit
        value.isBlank() -> deleteField(key)
        else -> setField(key, value)
    }

    /**
     * The generic `setField(Artwork)` asks an image handler to measure the picture; which one depends on a global flag.
     * The container-specific calls below need no decoder.
     */
    private fun Tag.putArtwork(bytes: ByteArray, mime: String = JPEG_MIME_TYPE) {
        deleteArtworkField()
        when (this) {
            is FlacTag -> setField(createArtworkField(bytes, FRONT_COVER, mime, "", 0, 0, 0, 0))

            is VorbisCommentTag -> setField(
                VorbisCommentFieldKey.METADATA_BLOCK_PICTURE.fieldName,
                String(Base64Coder.encode(picture(bytes, mime).rawContent)),
            )

            else -> setField(
                AndroidArtwork().apply {
                    binaryData = bytes
                    mimeType = mime
                    pictureType = FRONT_COVER
                    description = ""
                },
            )
        }
    }

    /** Dimensions are informational in a FLAC picture block, and 0 is how it says "unknown". */
    private fun picture(bytes: ByteArray, mime: String) =
        MetadataBlockDataPicture(bytes, FRONT_COVER, mime, "", 0, 0, 0, 0)

    companion object {
        private const val TAG = "FileTagWriter"
        private const val CUESHEET_FIELD = "CUESHEET"

        private val COPIED_KEYS = listOf(
            FieldKey.TITLE, FieldKey.ARTIST, FieldKey.ALBUM, FieldKey.ALBUM_ARTIST, FieldKey.GENRE, FieldKey.YEAR,
            FieldKey.TRACK, FieldKey.TRACK_TOTAL, FieldKey.DISC_NO, FieldKey.DISC_TOTAL,
            FieldKey.COMMENT, FieldKey.LYRICS,
        )

        private val RETRIEVER_KEYS = listOf(
            FieldKey.TITLE to MediaMetadataRetriever.METADATA_KEY_TITLE,
            FieldKey.ARTIST to MediaMetadataRetriever.METADATA_KEY_ARTIST,
            FieldKey.ALBUM to MediaMetadataRetriever.METADATA_KEY_ALBUM,
            FieldKey.ALBUM_ARTIST to MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
            FieldKey.GENRE to MediaMetadataRetriever.METADATA_KEY_GENRE,
            FieldKey.YEAR to MediaMetadataRetriever.METADATA_KEY_YEAR,
            FieldKey.COMPOSER to MediaMetadataRetriever.METADATA_KEY_COMPOSER,
        )

        /** ID3 picture type 3: the front cover. */
        private const val FRONT_COVER = 3

        /** The editor re-encodes whatever the user picked as JPEG before it gets here. */
        private const val JPEG_MIME_TYPE = "image/jpeg"
    }
}

sealed interface FileTagWriteResult {
    data object Written : FileTagWriteResult

    /** The container has no tag writer; the library and the index still carry the edit. */
    data object Unsupported : FileTagWriteResult

    data class Failed(val message: String) : FileTagWriteResult
}

package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag

/** Picks the tag code per container: jaudiotagger, [OggOpusTags] (chosen by stream, not extension), [AdtsId3Tags]. */
object AudioTags {

    fun isWritable(extension: String): Boolean = extension.lowercase() in WRITABLE_EXTENSIONS

    /**
     * The tags of [file], or null when it has none or its container is not one Kitsu reads. Throws
     * whatever the parser throws on a malformed file, as jaudiotagger does.
     */
    fun read(file: File): Tag? = when (containerOf(file)) {
        Container.JAUDIOTAGGER -> AudioFileIO.read(file).tag
        Container.OGG_OPUS -> OggOpusTags.read(file)
        Container.ADTS_ID3 -> AdtsId3Tags.read(file)
        null -> null
    }

    /**
     * The tags MediaStore and `MediaMetadataRetriever` never see, so Kitsu reads them itself: only raw AAC's.
     * Null for every other file, and for one whose tag cannot be parsed.
     */
    // ID3 parsing throws checked and unchecked alike; a tag that cannot be read is simply not there.
    @Suppress("TooGenericExceptionCaught")
    fun readHiddenFromPlatform(file: File): CommonTags? {
        if (!isHiddenFromPlatform(file.extension)) return null
        return try {
            AdtsId3Tags.read(file)?.let(::CommonTags)
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Unreadable ID3 tag in ${file.name}", e, category = ErrorCategory.FILE_SYSTEM)
            null
        }
    }

    /** Whether [file] is Ogg Opus, whose gains are R128 comments rather than ReplayGain ones. */
    fun isOpus(file: File): Boolean = containerOf(file) == Container.OGG_OPUS

    /** Whether a file of this extension keeps its tags where MediaStore and other players never look. */
    fun isHiddenFromPlatform(extension: String): Boolean = extension.equals("aac", ignoreCase = true)

    /** Rewrites the tags of [file] with [edit], creating a tag where the file had none. */
    fun edit(file: File, edit: (Tag) -> Unit) {
        when (containerOf(file)) {
            Container.JAUDIOTAGGER -> {
                val audio = AudioFileIO.read(file)
                edit(audio.tagOrCreateAndSetDefault)
                AudioFileIO.write(audio)
            }

            Container.OGG_OPUS -> rewrite(file) { target ->
                val tag = OggOpusTags.read(file).also(edit)
                OggOpusTags.write(file, target, tag)
            }

            Container.ADTS_ID3 -> rewrite(file) { target ->
                val tag = AdtsId3Tags.readForEdit(file).also(edit)
                AdtsId3Tags.write(file, target, tag)
            }

            null -> throw IOException("No tag writer for ${file.name}")
        }
    }

    private enum class Container { JAUDIOTAGGER, OGG_OPUS, ADTS_ID3 }

    private fun containerOf(file: File): Container? = when (file.extension.lowercase()) {
        "opus" -> Container.OGG_OPUS
        "ogg" -> if (OggOpusTags.isOpus(file)) Container.OGG_OPUS else Container.JAUDIOTAGGER
        "aac" -> Container.ADTS_ID3
        in JAUDIOTAGGER_EXTENSIONS -> Container.JAUDIOTAGGER
        else -> null
    }

    /** The formats written whole: into a sibling first, so a failure leaves [file] as it was. */
    private fun rewrite(file: File, write: (File) -> Unit) {
        val target = File.createTempFile(".kitsu-tags", ".${file.extension}", file.absoluteFile.parentFile)
        try {
            write(target)
            Files.move(target.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            target.delete()
        }
    }

    private const val TAG = "AudioTags"
    private val JAUDIOTAGGER_EXTENSIONS = setOf("mp3", "flac", "m4a", "wav")
    private val WRITABLE_EXTENSIONS = JAUDIOTAGGER_EXTENSIONS + setOf("ogg", "opus", "aac")
}

/** The fields the library keeps, read off any tag; blank ones are null, numbers as written ("4/12"). */
class CommonTags(tag: Tag) {
    val title = tag.text(FieldKey.TITLE)
    val artist = tag.text(FieldKey.ARTIST)
    val album = tag.text(FieldKey.ALBUM)
    val albumArtist = tag.text(FieldKey.ALBUM_ARTIST)
    val genre = tag.text(FieldKey.GENRE)
    val year = tag.text(FieldKey.YEAR)
    val trackNumber = tag.text(FieldKey.TRACK)?.substringBefore('/')?.trim()?.toIntOrNull()
    val discNumber = tag.text(FieldKey.DISC_NO)?.substringBefore('/')?.trim()?.toIntOrNull()
    val composer = tag.text(FieldKey.COMPOSER)
    val picture: ByteArray? = tag.firstArtwork?.binaryData

    private fun Tag.text(key: FieldKey): String? = getFirst(key)?.takeIf { it.isNotBlank() }
}

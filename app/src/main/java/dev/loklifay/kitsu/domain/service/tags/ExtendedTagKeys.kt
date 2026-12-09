package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.data.scanner.parseTagYear
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagTextField
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag

/** What a file's tag holds beyond what MediaStore reads, and the [year] it leaves empty for a Vorbis `DATE`. */
data class FileExtendedTags(val tags: ExtendedTags, val musicBrainz: MusicBrainzIds, val year: Int? = null)

/**
 * Where each extended tag lives in a container. jaudiotagger's names match Picard's except Vorbis movements
 * (it uses `MOVEMENT`/`MOVEMENT_NO`, Picard `MOVEMENTNAME`/`MOVEMENT`/`MOVEMENTTOTAL`), so those are handled by name.
 */
object ExtendedTagKeys {

    fun read(tag: Tag): FileExtendedTags {
        val vorbis = tag.vorbisComments()
        val values = ExtendedTag.entries.mapNotNull { field ->
            val name = vorbis?.let { VORBIS_NAMES[field] }
            val read = if (name != null) vorbis.textOf(name) else tag.textOf(FIELD_KEYS.getValue(field))
            read?.let { field to it }
        }.toMap()
        return FileExtendedTags(
            ExtendedTags.of(values),
            musicBrainzOf(tag),
            year = tag.valuesOf(FieldKey.YEAR).firstNotNullOfOrNull(::parseTagYear),
        )
    }

    /** Sets [field] to [value]; a blank value removes the tag. */
    fun Tag.putExtended(field: ExtendedTag, value: String) {
        val vorbis = vorbisComments()
        val name = vorbis?.let { VORBIS_NAMES[field] }
        when {
            name != null -> {
                vorbis.fields.asSequence().map { it.id }.filter { it.equals(name, ignoreCase = true) }
                    .toSet().forEach(vorbis::deleteField)
                if (value.isNotBlank()) vorbis.setField(name, value.trim())
            }

            value.isBlank() -> deleteField(FIELD_KEYS.getValue(field))

            else -> setField(FIELD_KEYS.getValue(field), value.trim())
        }
    }

    /** Writes the ids [ids] holds and leaves every other id in the file as it is. */
    fun Tag.putMusicBrainz(ids: MusicBrainzIds) {
        ids.recordingId?.let { setField(FieldKey.MUSICBRAINZ_TRACK_ID, it) }
        ids.releaseTrackId?.let { setField(FieldKey.MUSICBRAINZ_RELEASE_TRACK_ID, it) }
        ids.releaseId?.let { setField(FieldKey.MUSICBRAINZ_RELEASEID, it) }
        ids.releaseGroupId?.let { setField(FieldKey.MUSICBRAINZ_RELEASE_GROUP_ID, it) }
        putIds(FieldKey.MUSICBRAINZ_ARTISTID, ids.artistIds)
        putIds(FieldKey.MUSICBRAINZ_RELEASEARTISTID, ids.albumArtistIds)
        putIds(FieldKey.MUSICBRAINZ_WORK_ID, ids.workIds)
    }

    /**
     * Several ids of one kind: Vorbis repeats the field; ID3 and MP4 get them "/"-joined in one value, as
     * Picard writes ID3v2.3: jaudiotagger keeps only the first of several values there.
     */
    private fun Tag.putIds(key: FieldKey, ids: List<String>) {
        if (ids.isEmpty()) return
        val vorbis = vorbisComments()
        if (vorbis == null) {
            setField(key, ids.joinToString(ID_SEPARATOR))
            return
        }
        vorbis.setField(key, ids.first())
        ids.drop(1).forEach { vorbis.addField(key, it) }
    }

    private fun musicBrainzOf(tag: Tag) = MusicBrainzIds(
        recordingId = tag.idsOf(FieldKey.MUSICBRAINZ_TRACK_ID).firstOrNull(),
        releaseTrackId = tag.idsOf(FieldKey.MUSICBRAINZ_RELEASE_TRACK_ID).firstOrNull(),
        releaseId = tag.idsOf(FieldKey.MUSICBRAINZ_RELEASEID).firstOrNull(),
        releaseGroupId = tag.idsOf(FieldKey.MUSICBRAINZ_RELEASE_GROUP_ID).firstOrNull(),
        artistIds = tag.idsOf(FieldKey.MUSICBRAINZ_ARTISTID),
        albumArtistIds = tag.idsOf(FieldKey.MUSICBRAINZ_RELEASEARTISTID),
        workIds = tag.idsOf(FieldKey.MUSICBRAINZ_WORK_ID),
    )

    /**
     * Every UUID the field holds, whatever joins them: ID3v2.4 separates values with a NUL, v2.3 with
     * "/", Vorbis repeats the field, and a value that is not an MBID at all is dropped.
     */
    private fun Tag.idsOf(key: FieldKey): List<String> =
        valuesOf(key).flatMap { value -> MBID.findAll(value).map { it.value.lowercase() } }.distinct()

    /** Several values of one tag, as Vorbis repeats a field for a second composer, joined as one. */
    private fun Tag.textOf(key: FieldKey): String? = joined(valuesOf(key))

    private fun VorbisCommentTag.textOf(name: String): String? = joined(
        fields.asSequence()
            .filter { it.id.equals(name, ignoreCase = true) }
            .mapNotNull { (it as? TagTextField)?.content }
            .toList(),
    )

    // jaudiotagger throws for a key a format has no mapping for; that container simply has no such tag.
    @Suppress("SwallowedException")
    private fun Tag.valuesOf(key: FieldKey): List<String> = try {
        getAll(key)
    } catch (e: UnsupportedOperationException) {
        emptyList()
    }

    private fun joined(values: List<String>): String? =
        values.flatMap { it.split(NUL) }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            .ifEmpty { null }?.joinToString(VALUE_SEPARATOR)

    private fun Tag.vorbisComments(): VorbisCommentTag? = when (this) {
        is FlacTag -> vorbisCommentTag
        is VorbisCommentTag -> this
        else -> null
    }

    private const val NUL = '\u0000'
    private const val VALUE_SEPARATOR = "; "
    private const val ID_SEPARATOR = "/"
    private val MBID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")

    private val FIELD_KEYS: Map<ExtendedTag, FieldKey> = mapOf(
        ExtendedTag.COMPOSER to FieldKey.COMPOSER,
        ExtendedTag.LYRICIST to FieldKey.LYRICIST,
        ExtendedTag.CONDUCTOR to FieldKey.CONDUCTOR,
        ExtendedTag.ORCHESTRA to FieldKey.ORCHESTRA,
        ExtendedTag.WORK to FieldKey.WORK,
        ExtendedTag.MOVEMENT to FieldKey.MOVEMENT,
        ExtendedTag.MOVEMENT_NUMBER to FieldKey.MOVEMENT_NO,
        ExtendedTag.MOVEMENT_COUNT to FieldKey.MOVEMENT_TOTAL,
        ExtendedTag.BPM to FieldKey.BPM,
        ExtendedTag.TITLE_SORT to FieldKey.TITLE_SORT,
        ExtendedTag.ARTIST_SORT to FieldKey.ARTIST_SORT,
        ExtendedTag.ALBUM_SORT to FieldKey.ALBUM_SORT,
        ExtendedTag.ALBUM_ARTIST_SORT to FieldKey.ALBUM_ARTIST_SORT,
        ExtendedTag.COMPOSER_SORT to FieldKey.COMPOSER_SORT,
    )

    private val VORBIS_NAMES: Map<ExtendedTag, String> = mapOf(
        ExtendedTag.MOVEMENT to "MOVEMENTNAME",
        ExtendedTag.MOVEMENT_NUMBER to "MOVEMENT",
        ExtendedTag.MOVEMENT_COUNT to "MOVEMENTTOTAL",
    )
}

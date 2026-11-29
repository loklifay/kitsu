package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.model.parseTagNumber
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate

/** The tag editor's fields as typed, in the form they are compared and restored in. */
data class TagValues(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val year: String = "",
    val genre: String = "",
    val trackNumber: String = "",
    val discNumber: String = "",
    val extended: Map<ExtendedTag, String> = emptyMap(),
)

/** Only what differs from [initial] is written; a title or artist cannot be emptied, other fields clear the tag. */
fun TagValues.updateFrom(initial: TagValues): TrackMetadataUpdate = TrackMetadataUpdate(
    title = title.trim().takeIf { it != initial.title.trim() && it.isNotEmpty() },
    artist = artist.trim().takeIf { it != initial.artist.trim() && it.isNotEmpty() },
    album = album.trim().takeIf { it != initial.album.trim() },
    albumArtist = albumArtist.trim().takeIf { it != initial.albumArtist.trim() },
    year = changedNumber(year, initial.year),
    clearYear = year.isBlank() && initial.year.isNotBlank(),
    genre = genre.trim().takeIf { it != initial.genre.trim() },
    trackNumber = changedNumber(trackNumber, initial.trackNumber),
    discNumber = changedNumber(discNumber, initial.discNumber),
    extended = ExtendedTag.entries.mapNotNull { tag ->
        changedExtended(tag, extended[tag].orEmpty(), initial.extended[tag].orEmpty())?.let { tag to it }
    }.toMap(),
)

/** Blank when an existing tag was emptied; a number is written as the number it reads as. */
private fun changedExtended(tag: ExtendedTag, value: String, initial: String): String? {
    val typed = value.trim()
    val before = initial.trim()
    return when {
        typed.isEmpty() -> "".takeIf { before.isNotEmpty() }
        !tag.numeric -> typed.takeIf { it != before }
        else -> parseTagNumber(typed)?.takeIf { it != parseTagNumber(before) }?.toString()
    }
}

private fun changedNumber(value: String, initial: String): Int? =
    value.trim().toIntOrNull()?.takeIf { it != initial.trim().toIntOrNull() }

/** How many tags a save would write, which is what "Save (N)" counts. */
val TrackMetadataUpdate.fieldCount: Int
    get() = listOf(title, artist, album, albumArtist, year, genre, trackNumber, discNumber, musicBrainz)
        .count { it != null } + extended.size + (if (clearYear) 1 else 0)

/** One field of a batch edit: left as each track has it, set to one value for all, or emptied. */
sealed interface BatchFieldEdit {
    data object Keep : BatchFieldEdit

    data class Set(val value: String) : BatchFieldEdit

    data object Clear : BatchFieldEdit
}

/**
 * The fields a batch edit offers. Title and numbers are per track; of the extended tags
 * only those an album usually shares are offered.
 */
enum class BatchTagField(val clearable: Boolean, val extended: ExtendedTag? = null) {
    ARTIST(clearable = false),
    ALBUM(clearable = true),
    ALBUM_ARTIST(clearable = true),
    GENRE(clearable = true),
    YEAR(clearable = true),
    COMPOSER(clearable = true, ExtendedTag.COMPOSER),
    CONDUCTOR(clearable = true, ExtendedTag.CONDUCTOR),
    ORCHESTRA(clearable = true, ExtendedTag.ORCHESTRA),
    WORK(clearable = true, ExtendedTag.WORK),
    ALBUM_SORT(clearable = true, ExtendedTag.ALBUM_SORT),
    ALBUM_ARTIST_SORT(clearable = true, ExtendedTag.ALBUM_ARTIST_SORT),
}

/** A blank "set" means keep; a year that is not a number is refused as a whole by [batchYearValid]. */
fun batchUpdateOf(edits: Map<BatchTagField, BatchFieldEdit>): TrackMetadataUpdate {
    fun text(field: BatchTagField): String? = when (val edit = edits[field] ?: BatchFieldEdit.Keep) {
        BatchFieldEdit.Keep -> null
        BatchFieldEdit.Clear -> "".takeIf { field.clearable }
        is BatchFieldEdit.Set -> edit.value.trim().ifEmpty { null }
    }
    return TrackMetadataUpdate(
        artist = text(BatchTagField.ARTIST),
        album = text(BatchTagField.ALBUM),
        albumArtist = text(BatchTagField.ALBUM_ARTIST),
        genre = text(BatchTagField.GENRE),
        year = text(BatchTagField.YEAR)?.toIntOrNull(),
        clearYear = edits[BatchTagField.YEAR] == BatchFieldEdit.Clear,
        extended = BatchTagField.entries.mapNotNull { field ->
            field.extended?.let { tag -> text(field)?.let { tag to it } }
        }.toMap(),
    )
}

fun batchYearValid(edit: BatchFieldEdit): Boolean =
    edit !is BatchFieldEdit.Set || edit.value.isBlank() || edit.value.trim().toIntOrNull() in YEAR_RANGE

/** The edits as strings, so a sheet can keep them through a configuration change. */
fun encodeBatchEdits(edits: Map<BatchTagField, BatchFieldEdit>): ArrayList<String> =
    edits.mapNotNullTo(ArrayList()) { (field, edit) ->
        when (edit) {
            BatchFieldEdit.Keep -> null
            BatchFieldEdit.Clear -> "${field.name}$EDIT_SEPARATOR$CLEAR_MARK"
            is BatchFieldEdit.Set -> "${field.name}$EDIT_SEPARATOR$SET_MARK${edit.value}"
        }
    }

fun decodeBatchEdits(encoded: List<String>): Map<BatchTagField, BatchFieldEdit> = encoded.mapNotNull { entry ->
    val field = BatchTagField.entries.firstOrNull { it.name == entry.substringBefore(EDIT_SEPARATOR) }
    val body = entry.substringAfter(EDIT_SEPARATOR, "")
    when {
        field == null -> null
        body == CLEAR_MARK -> field to BatchFieldEdit.Clear
        body.startsWith(SET_MARK) -> field to BatchFieldEdit.Set(body.removePrefix(SET_MARK))
        else -> null
    }
}.toMap()

/** Bytes a batch edit of [tracks] rewrites (cue sheets ignored, shared images once); null below the warning size. */
fun batchRewriteWorthWarning(tracks: List<Track>): Long? = tracks.filter { it.ownsFile }
    .distinctBy { it.filePath }
    .sumOf { it.fileSize }
    .takeIf { it >= REWRITE_WARNING_BYTES }

/** About a minute of writing on a phone, and far past what a single album costs. */
const val REWRITE_WARNING_BYTES = 500L * 1024 * 1024

private const val EDIT_SEPARATOR = '|'
private const val CLEAR_MARK = "C"
private const val SET_MARK = "S"

private val YEAR_RANGE = 1..9999

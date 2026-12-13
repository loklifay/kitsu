package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ExtendedTag
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** A tag edit read from the public API, or why it was refused and at which [field]. */
sealed interface ApiTagEdit {
    data class Valid(val update: TrackMetadataUpdate) : ApiTagEdit

    data class Invalid(val code: String, val field: String) : ApiTagEdit
}

/**
 * The public API's tag fields, by JSON name. A field left out stays and `null` clears it, which a blank in the
 * web editor cannot do. The title, the artist and the numbers cannot be cleared, as in the app's editor.
 */
internal object WifiApiTags {

    private val TEXT_FIELDS = setOf(TITLE, ARTIST, ALBUM, ALBUM_ARTIST, GENRE)
    private val CLEARABLE = setOf(ALBUM, ALBUM_ARTIST, GENRE, YEAR)
    private val NUMBER_FIELDS = setOf(YEAR, TRACK_NUMBER, DISC_NUMBER)

    /** Every name the API takes, in the order the help lists them. */
    val FIELDS: List<String> =
        listOf(TITLE, ARTIST, ALBUM, ALBUM_ARTIST, GENRE, YEAR, TRACK_NUMBER, DISC_NUMBER, EXTENDED)

    fun parse(fields: JsonObject): ApiTagEdit {
        for ((name, value) in fields) {
            fieldError(name, value)?.let { return ApiTagEdit.Invalid(it, name) }
        }
        val extended = (fields[EXTENDED] as? JsonObject).orEmpty()
        for ((name, value) in extended) {
            val code = when {
                ExtendedTag.entries.none { it.name == name } -> ApiErrorCode.UNKNOWN_FIELD
                value !is JsonNull && (value as? JsonPrimitive)?.isString != true -> ApiErrorCode.BAD_VALUE
                else -> null
            }
            code?.let { return ApiTagEdit.Invalid(it, "$EXTENDED.$name") }
        }
        return ApiTagEdit.Valid(
            TrackMetadataUpdate(
                title = fields.text(TITLE),
                artist = fields.text(ARTIST),
                album = fields.text(ALBUM),
                albumArtist = fields.text(ALBUM_ARTIST),
                genre = fields.text(GENRE),
                year = fields.number(YEAR),
                clearYear = fields[YEAR] is JsonNull,
                trackNumber = fields.number(TRACK_NUMBER),
                discNumber = fields.number(DISC_NUMBER),
                extended = extended.mapNotNull { (name, value) ->
                    val tag = ExtendedTag.entries.first { it.name == name }
                    tag to ((value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim().orEmpty())
                }.toMap(),
            ),
        )
    }

    private fun fieldError(name: String, value: JsonElement): String? = when {
        name == EXTENDED -> ApiErrorCode.BAD_VALUE.takeIf { value !is JsonObject }

        name !in TEXT_FIELDS && name !in NUMBER_FIELDS -> ApiErrorCode.UNKNOWN_FIELD

        value is JsonNull -> ApiErrorCode.NOT_CLEARABLE.takeIf { name !in CLEARABLE }

        value !is JsonPrimitive -> ApiErrorCode.BAD_VALUE

        name in TEXT_FIELDS -> when {
            !value.isString -> ApiErrorCode.BAD_VALUE
            value.content.isBlank() && name !in CLEARABLE -> ApiErrorCode.NOT_CLEARABLE
            else -> null
        }

        else -> ApiErrorCode.BAD_VALUE.takeIf { value.isString || (value.intOrNull ?: -1) < 0 }
    }

    /** A blank or null clearable field becomes the editor's blank, which removes the tag. */
    private fun JsonObject.text(name: String): String? = when (val value = this[name]) {
        null -> null
        is JsonNull -> ""
        else -> (value as? JsonPrimitive)?.content?.trim()
    }

    private fun JsonObject.number(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull

    private const val TITLE = "title"
    private const val ARTIST = "artist"
    private const val ALBUM = "album"
    private const val ALBUM_ARTIST = "albumArtist"
    private const val GENRE = "genre"
    private const val YEAR = "year"
    private const val TRACK_NUMBER = "trackNumber"
    private const val DISC_NUMBER = "discNumber"
    private const val EXTENDED = "extended"
}

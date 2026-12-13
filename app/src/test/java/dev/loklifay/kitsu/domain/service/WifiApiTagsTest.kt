package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.ExtendedTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A field left out stays, `null` clears it where the editor can, and anything else names the field it broke at. */
class WifiApiTagsTest {

    @Test
    fun `fields left out are left alone`() {
        assertEquals(ApiTagEdit.Valid(TrackMetadataUpdate(year = 1999)), parse("""{"year":1999}"""))
    }

    @Test
    fun `null clears the album, the album artist, the genre and the year`() {
        val expected = TrackMetadataUpdate(album = "", albumArtist = "", genre = "", clearYear = true)

        assertEquals(
            ApiTagEdit.Valid(expected),
            parse("""{"album":null,"albumArtist":null,"genre":null,"year":null}"""),
        )
    }

    @Test
    fun `the title, the artist and the numbers cannot be cleared`() {
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.NOT_CLEARABLE, "title"), parse("""{"title":null}"""))
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.NOT_CLEARABLE, "artist"), parse("""{"artist":"  "}"""))
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.NOT_CLEARABLE, "trackNumber"), parse("""{"trackNumber":null}"""))
    }

    @Test
    fun `an extended tag is set by name and cleared by null`() {
        val expected = TrackMetadataUpdate(extended = mapOf(ExtendedTag.COMPOSER to "Bach", ExtendedTag.LYRICIST to ""))

        assertEquals(
            ApiTagEdit.Valid(expected),
            parse("""{"extended":{"COMPOSER":" Bach ","LYRICIST":null}}"""),
        )
    }

    @Test
    fun `a misspelled field is refused, not dropped`() {
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.UNKNOWN_FIELD, "albumartist"), parse("""{"albumartist":"X"}"""))
        assertEquals(
            ApiTagEdit.Invalid(ApiErrorCode.UNKNOWN_FIELD, "extended.COMPOSR"),
            parse("""{"extended":{"COMPOSR":"X"}}"""),
        )
    }

    @Test
    fun `a value of the wrong kind is refused`() {
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.BAD_VALUE, "year"), parse("""{"year":"1999"}"""))
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.BAD_VALUE, "trackNumber"), parse("""{"trackNumber":-1}"""))
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.BAD_VALUE, "title"), parse("""{"title":5}"""))
        assertEquals(ApiTagEdit.Invalid(ApiErrorCode.BAD_VALUE, "genre"), parse("""{"genre":["Rock"]}"""))
    }

    private fun parse(json: String) = WifiApiTags.parse(Json.parseToJsonElement(json) as JsonObject)
}

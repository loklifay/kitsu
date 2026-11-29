package dev.loklifay.kitsu.data.remote.api

import com.squareup.moshi.Moshi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** No `KotlinJsonAdapterFactory` fallback exists, so a DTO without a KSP adapter throws on its first response. */
class GeneratedJsonAdaptersTest {

    private val moshi = Moshi.Builder().build()

    @Test
    fun `every response type is served by a generated adapter`() {
        val types = listOf(
            ITunesSearchResponse::class.java,
            ITunesAlbum::class.java,
            DeezerSearchResponse::class.java,
            DeezerAlbum::class.java,
            DeezerArtist::class.java,
            DeezerArtistSearchResponse::class.java,
            DeezerArtistResult::class.java,
            MusicBrainzReleaseResponse::class.java,
            MusicBrainzRelease::class.java,
            MusicBrainzArtistCredit::class.java,
            MusicBrainzEntityRef::class.java,
            LrclibResponse::class.java,
            ListenBrainzValidateResponse::class.java,
            ListenBrainzSubmission::class.java,
            ListenBrainzListen::class.java,
            ListenBrainzTrackMetadata::class.java,
            ListenBrainzAdditionalInfo::class.java,
            ListenBrainzSubmitResponse::class.java,
        )

        types.forEach { type ->
            val adapter = moshi.adapter(type).toString()
            assertTrue(adapter.contains("GeneratedJsonAdapter("), "${type.simpleName}: $adapter")
        }
    }

    @Test
    fun `Deezer snake_case fields land on the right properties`() {
        val json = """
            {"data":[{"title":"Blackwater Park","cover_xl":"https://example/xl.jpg",
            "cover_big":"https://example/big.jpg","artist":{"name":"Opeth"}}]}
        """.trimIndent()

        val album = checkNotNull(moshi.adapter(DeezerSearchResponse::class.java).fromJson(json)).data.single()

        assertEquals("https://example/xl.jpg", album.coverXl)
        assertEquals("https://example/big.jpg", album.coverBig)
        assertEquals("Opeth", album.artist?.name)
    }

    @Test
    fun `the hyphenated MusicBrainz key maps to the artist credit`() {
        val json = """{"releases":[{"id":"mbid-1","title":"Blackwater Park","artist-credit":[{"name":"Opeth"}]}]}"""

        val response = checkNotNull(moshi.adapter(MusicBrainzReleaseResponse::class.java).fromJson(json))
        val release = response.releases.single()

        assertEquals("mbid-1", release.id)
        assertEquals("Opeth", release.artistCredit.single().name)
    }

    @Test
    fun `a listen is written with the names ListenBrainz expects`() {
        val submission = ListenBrainzSubmission(
            listenType = "single",
            payload = listOf(
                ListenBrainzListen(
                    listenedAt = 1_700_000_000,
                    trackMetadata = ListenBrainzTrackMetadata(artistName = "Opeth", trackName = "Windowpane"),
                ),
            ),
        )

        assertEquals(
            """{"listen_type":"single","payload":[{"listened_at":1700000000,""" +
                """"track_metadata":{"artist_name":"Opeth","track_name":"Windowpane"}}]}""",
            moshi.adapter(ListenBrainzSubmission::class.java).toJson(submission),
        )
    }

    @Test
    fun `an LRCLIB hit keeps its camelCase lyrics fields`() {
        val json = """
            {"id":42,"trackName":"Windowpane","artistName":"Opeth","albumName":"Damnation",
            "duration":328.0,"instrumental":false,"plainLyrics":"line","syncedLyrics":"[00:01.00] line"}
        """.trimIndent()

        val hit = checkNotNull(moshi.adapter(LrclibResponse::class.java).fromJson(json))

        assertEquals("Windowpane", hit.trackName)
        assertEquals("[00:01.00] line", hit.syncedLyrics)
    }
}

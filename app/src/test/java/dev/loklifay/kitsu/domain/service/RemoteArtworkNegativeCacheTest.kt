package dev.loklifay.kitsu.domain.service

import android.content.Context
import dev.loklifay.kitsu.data.remote.api.DeezerApi
import dev.loklifay.kitsu.data.remote.api.DeezerArtistSearchResponse
import dev.loklifay.kitsu.data.remote.api.ITunesAlbum
import dev.loklifay.kitsu.data.remote.api.ITunesApi
import dev.loklifay.kitsu.data.remote.api.ITunesSearchResponse
import dev.loklifay.kitsu.data.remote.api.MusicBrainzApi
import dev.loklifay.kitsu.util.MusicBrainzThrottle
import dev.loklifay.kitsu.util.WallClock
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** "No source has a cover" is cached, or every pass re-asks all sources (MusicBrainz allows one request a second). */
class RemoteArtworkNegativeCacheTest {

    private var now = MARKED_AT

    private val iTunesApi = mockk<ITunesApi>()
    private val deezerApi = mockk<DeezerApi>()
    private val musicBrainzApi = mockk<MusicBrainzApi>()

    @Test
    fun `a source that found nothing is not asked again`(@TempDir dir: File) = runTest {
        val service = service(dir)
        coEvery { iTunesApi.searchAlbums(any(), any(), any()) } returns ITunesSearchResponse()

        assertNull(service.fetchAlbumCover(ALBUM, ARTIST, ITUNES))
        assertNull(service.fetchAlbumCover(ALBUM, ARTIST, ITUNES))

        coVerify(exactly = 1) { iTunesApi.searchAlbums(any(), any(), any()) }
    }

    @Test
    fun `a day-old marker sends the pass back to the source`(@TempDir dir: File) = runTest {
        val service = service(dir)
        coEvery { iTunesApi.searchAlbums(any(), any(), any()) } returns ITunesSearchResponse()

        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)
        now = MARKED_AT + DAY_MS + 1
        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)

        coVerify(exactly = 2) { iTunesApi.searchAlbums(any(), any(), any()) }
    }

    @Test
    fun `a source that failed is asked again instead of being taken at its word`(@TempDir dir: File) = runTest {
        val service = service(dir)
        coEvery { iTunesApi.searchAlbums(any(), any(), any()) } throws IOException("rate limited")

        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)
        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)

        coVerify(exactly = 2) { iTunesApi.searchAlbums(any(), any(), any()) }
    }

    /** The search found the cover; only the image host was busy, which says nothing about the cover. */
    @Test
    fun `an image host that answered with a limit is asked again`(@TempDir dir: File) = runTest {
        val http = mockk<OkHttpClient> {
            every { newCall(any()) } answers {
                val request = firstArg<Request>()
                mockk<Call> {
                    every { execute() } returns Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(TOO_MANY_REQUESTS).message("slow down").body("".toResponseBody()).build()
                }
            }
        }
        val service = service(dir, http)
        coEvery { iTunesApi.searchAlbums(any(), any(), any()) } returns ITunesSearchResponse(
            listOf(ITunesAlbum(collectionName = ALBUM, artistName = ARTIST, artworkUrl100 = COVER_URL)),
        )

        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)
        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)

        coVerify(exactly = 2) { iTunesApi.searchAlbums(any(), any(), any()) }
    }

    @Test
    fun `the marker expires exactly a day after it was written`() {
        assertFalse(isStaleNotFound(MARKED_AT, MARKED_AT + DAY_MS))
        assertTrue(isStaleNotFound(MARKED_AT, MARKED_AT + DAY_MS + 1))
    }

    @Test
    fun `an artist Deezer has no photo of is not looked up again`(@TempDir dir: File) = runTest {
        val service = service(dir)
        coEvery { deezerApi.searchArtists(any(), any()) } returns DeezerArtistSearchResponse()

        assertNull(service.fetchArtistImage(ARTIST, DEEZER))
        assertNull(service.fetchArtistImage(ARTIST, DEEZER))

        coVerify(exactly = 1) { deezerApi.searchArtists(any(), any()) }
    }

    @Test
    fun `clearing the downloaded covers forgets the markers too`(@TempDir dir: File) = runTest {
        val service = service(dir)
        coEvery { iTunesApi.searchAlbums(any(), any(), any()) } returns ITunesSearchResponse()

        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)
        service.clearDownloaded()
        service.fetchAlbumCover(ALBUM, ARTIST, ITUNES)

        coVerify(exactly = 2) { iTunesApi.searchAlbums(any(), any(), any()) }
    }

    private fun service(dir: File, http: OkHttpClient = mockk()): RemoteArtworkService {
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns dir
        return RemoteArtworkService(
            context = context,
            iTunesApi = iTunesApi,
            deezerApi = deezerApi,
            musicBrainzApi = musicBrainzApi,
            musicBrainzThrottle = MusicBrainzThrottle(WallClock { now }),
            httpClient = http,
            clock = WallClock { now },
        )
    }

    private companion object {
        const val ALBUM = "Master of Puppets"
        const val ARTIST = "Metallica"
        const val MARKED_AT = 1_700_000_000_000L
        const val DAY_MS = 24 * 60 * 60 * 1000L
        val ITUNES = listOf("itunes")
        val DEEZER = listOf("deezer")
        const val COVER_URL = "https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.jpg"
        const val TOO_MANY_REQUESTS = 429
    }
}

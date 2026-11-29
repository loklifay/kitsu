package dev.loklifay.kitsu.domain.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.remote.api.DeezerApi
import dev.loklifay.kitsu.data.remote.api.ITunesApi
import dev.loklifay.kitsu.data.remote.api.MusicBrainzApi
import dev.loklifay.kitsu.data.search.foldForMatching
import dev.loklifay.kitsu.data.search.nameContains
import dev.loklifay.kitsu.data.search.sameName
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.util.KeyedMutex
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.MusicBrainzThrottle
import dev.loklifay.kitsu.util.WallClock
import dev.loklifay.kitsu.util.compressWebp
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.md5Hex
import dev.loklifay.kitsu.util.musicBrainzQuery
import dev.loklifay.kitsu.util.scaleToMax
import dev.loklifay.kitsu.util.toArtworkUri
import dev.loklifay.kitsu.util.writeAtomically
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okio.Buffer

internal data class Candidate(val url: String, val album: String?, val artist: String?)

internal data class ArtistCandidate(val url: String, val name: String?)

/**
 * Covers from the enabled sources. Their search answers fuzzily, so a candidate is matched before
 * download; covers go to `filesDir` because the database points at them, misses are remembered.
 */
@Singleton
class RemoteArtworkService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val iTunesApi: ITunesApi,
    private val deezerApi: DeezerApi,
    private val musicBrainzApi: MusicBrainzApi,
    private val musicBrainzThrottle: MusicBrainzThrottle,
    private val httpClient: OkHttpClient,
    private val clock: WallClock,
) {
    private val fetching = KeyedMutex<String>()

    private val coverDir: File by lazy { File(context.filesDir, COVER_DIR).also { it.mkdirs() } }
    private val artistDir: File by lazy { File(context.filesDir, ARTIST_DIR).also { it.mkdirs() } }

    /**
     * Finds a cover for [album] by [artist] from [sources] in order; null without a convincing match. An album naming
     * its release ([musicBrainz]) asks the Cover Art Archive for that release, then its group, before any search.
     */
    suspend fun fetchAlbumCover(
        album: String,
        artist: String?,
        sources: List<String>,
        musicBrainz: MusicBrainzIds? = null,
    ): String? {
        if (album.isBlank() || sources.isEmpty()) return null

        val target = coverFile(album, artist)
        // Two passes asking for one cover wait for each other, and the second finds the first one's file.
        return fetching.withLock(target.path) { fetchAlbumCoverInto(target, album, artist, sources, musicBrainz) }
    }

    private suspend fun fetchAlbumCoverInto(
        target: File,
        album: String,
        artist: String?,
        sources: List<String>,
        musicBrainz: MusicBrainzIds?,
    ): String? {
        when (val cached = lookUp(target)) {
            is CacheLookup.Hit -> return cached.value
            // Trusted until it goes stale: the three sources are rate-limited.
            CacheLookup.NotFound -> return null
            CacheLookup.Unknown -> Unit
        }

        val failures = SourceFailures()
        val exact = if (SOURCE_MUSICBRAINZ in sources) coverArtArchiveUrls(musicBrainz) else emptyList()
        val stored = exact.firstNotNullOfOrNull { url -> download(url, failures)?.let { store(it, target, failures) } }
            ?: sources.firstNotNullOfOrNull { source ->
                val candidate = search(source, album, artist, failures)
                val bytes = candidate?.let { download(it.url, failures) }
                bytes?.let { store(it, target, failures) }
            }
        if (stored == null && !failures.occurred) markNotFound(target)
        return stored
    }

    private fun coverArtArchiveUrls(ids: MusicBrainzIds?): List<String> = listOfNotNull(
        ids?.releaseId?.let { "https://coverartarchive.org/release/$it/front-$COVER_ART_SIZE" },
        ids?.releaseGroupId?.let { "https://coverartarchive.org/release-group/$it/front-$COVER_ART_SIZE" },
    )

    /**
     * Finds a photo of [artist]; null when nothing convincing. Only Deezer is asked: iTunes' `musicArtist`
     * carries no image and MusicBrainz stores none.
     */
    suspend fun fetchArtistImage(artist: String, sources: List<String>): String? {
        if (artist.isBlank() || !canFetchArtistImages(sources)) return null

        val target = artistFile(artist)
        return fetching.withLock(target.path) {
            when (val cached = lookUp(target)) {
                is CacheLookup.Hit -> return@withLock cached.value
                CacheLookup.NotFound -> return@withLock null
                CacheLookup.Unknown -> Unit
            }
            val failures = SourceFailures()
            val candidate = searchDeezerArtist(artist, failures)
            val bytes = candidate?.let { download(it.url, failures) }
            val stored = bytes?.let { store(it, target, failures) }
            if (stored == null && !failures.occurred) markNotFound(target)
            stored
        }
    }

    private suspend fun search(source: String, album: String, artist: String?, failures: SourceFailures): Candidate? =
        when (source) {
            SOURCE_ITUNES -> searchITunes(album, artist, failures)
            SOURCE_DEEZER -> searchDeezer(album, artist, failures)
            SOURCE_MUSICBRAINZ -> searchMusicBrainz(album, artist, failures)
            else -> null
        }

    fun canFetchArtistImages(sources: List<String>): Boolean = SOURCE_DEEZER in sources

    fun clearDownloaded() {
        coverDir.listFiles()?.forEach { it.delete() }
        artistDir.listFiles()?.forEach { it.delete() }
    }

    private suspend fun searchITunes(album: String, artist: String?, failures: SourceFailures): Candidate? =
        runSource(SOURCE_ITUNES, failures) {
            val term = listOfNotNull(artist?.takeIf { it.isNotBlank() }, album).joinToString(" ")
            iTunesApi.searchAlbums(term).results
                .mapNotNull { result ->
                    val url = result.artworkUrl100?.replace(ITUNES_SMALL, ITUNES_LARGE) ?: return@mapNotNull null
                    Candidate(url, result.collectionName, result.artistName)
                }
                .firstOrNull { it.matches(album, artist) }
        }

    private suspend fun searchDeezer(album: String, artist: String?, failures: SourceFailures): Candidate? =
        runSource(SOURCE_DEEZER, failures) {
            val query = if (artist.isNullOrBlank()) album else "artist:\"$artist\" album:\"$album\""
            deezerApi.searchAlbums(query).data
                .mapNotNull { result ->
                    val url = result.coverXl ?: result.coverBig ?: return@mapNotNull null
                    Candidate(url, result.title, result.artist?.name)
                }
                .firstOrNull { it.matches(album, artist) }
        }

    private suspend fun searchDeezerArtist(artist: String, failures: SourceFailures): ArtistCandidate? =
        runSource(SOURCE_DEEZER, failures) {
            deezerApi.searchArtists(artist).data
                .mapNotNull { result ->
                    val url = result.pictureXl ?: result.pictureBig ?: return@mapNotNull null
                    // Deezer answers 200 with a grey silhouette for artists it has no photo of; the
                    // MD5 of the empty string in the path is what marks one.
                    if (EMPTY_PICTURE_HASH in url) return@mapNotNull null
                    ArtistCandidate(url, result.name)
                }
                .firstOrNull { it.matches(artist) }
        }

    private suspend fun searchMusicBrainz(album: String, artist: String?, failures: SourceFailures): Candidate? =
        runSource(SOURCE_MUSICBRAINZ, failures) {
            val query = musicBrainzQuery("release" to album, "artist" to artist)
            musicBrainzThrottle.throttled { musicBrainzApi.searchReleases(query) }.releases
                .map { release ->
                    Candidate(
                        url = "https://coverartarchive.org/release/${release.id}/front-$COVER_ART_SIZE",
                        album = release.title,
                        artist = release.artistCredit.firstOrNull()?.name,
                    )
                }
                .firstOrNull { it.matches(album, artist) }
        }

    // A source that is down, rate-limited or answering nonsense must not fail the whole pass.
    @Suppress("TooGenericExceptionCaught")
    private suspend inline fun <T> runSource(name: String, failures: SourceFailures, block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failures.occurred = true
        KitsuLog.w(TAG, "Artwork source $name failed", e, category = ErrorCategory.NETWORK)
        null
    }

    @Suppress("TooGenericExceptionCaught") // Cover Art Archive 404s for most releases; that is normal
    private suspend fun download(url: String, failures: SourceFailures): ByteArray? = withContext(Dispatchers.IO) {
        if (!isAllowedArtworkUrl(url)) {
            KitsuLog.w(TAG, "Refused an artwork URL outside the known sources: $url", category = ErrorCategory.NETWORK)
            return@withContext null
        }
        try {
            httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) {
                    // Only "no such image" says the cover is missing; a limit or a server error says nothing.
                    if (response.code !in ABSENT_CODES) failures.occurred = true
                    return@withContext null
                }
                // Redirects are followed, so the host that actually answered has to pass too.
                val answered = response.request.url.toString()
                if (!isAllowedArtworkUrl(answered)) {
                    KitsuLog.w(TAG, "Artwork download redirected to $answered", category = ErrorCategory.NETWORK)
                    return@withContext null
                }
                readCapped(response.body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failures.occurred = true
            KitsuLog.w(TAG, "Could not download $url", e, category = ErrorCategory.NETWORK)
            null
        }
    }

    /** A chunked answer reports no length, so the cap has to be enforced while the body is read. */
    private fun readCapped(body: ResponseBody): ByteArray? {
        if (body.contentLength() > MAX_DOWNLOAD_BYTES) return null

        val source = body.source()
        val buffer = Buffer()
        do {
            val read = source.read(buffer, DOWNLOAD_CHUNK_BYTES)
        } while (read != -1L && buffer.size <= MAX_DOWNLOAD_BYTES)

        if (buffer.size > MAX_DOWNLOAD_BYTES) {
            KitsuLog.w(TAG, "Artwork download exceeded $MAX_DOWNLOAD_BYTES bytes", category = ErrorCategory.NETWORK)
            return null
        }
        return buffer.readByteArray()
    }

    /**
     * Written beside [target] and renamed into place: [lookUp] takes any file there for a finished cover.
     * A cover that could not be stored is a failure, not an answer that there is none.
     */
    @Suppress("TooGenericExceptionCaught") // a truncated or non-image download must not crash the pass
    private suspend fun store(bytes: ByteArray, target: File, failures: SourceFailures): String? =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeSampledBitmap(bytes, MAX_COVER_SIZE) ?: return@withContext null
                val scaled = scaleToMax(bitmap, MAX_COVER_SIZE)
                val written = writeAtomically(target) { out ->
                    scaled.compressWebp(COVER_QUALITY, out)
                }
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()
                if (!written) {
                    failures.occurred = true
                    return@withContext null
                }
                notFoundMarker(target).delete()
                target.toArtworkUri()
            } catch (e: Exception) {
                failures.occurred = true
                KitsuLog.w(TAG, "Could not store the downloaded cover", e, category = ErrorCategory.NETWORK)
                null
            }
        }

    private fun lookUp(target: File): CacheLookup<String> {
        if (target.exists()) return CacheLookup.Hit(target.toArtworkUri())
        val markedAt = markedAtMs(notFoundMarker(target)) ?: return CacheLookup.Unknown
        return notFoundSince(markedAt, clock.nowMs())
    }

    private fun markedAtMs(marker: File): Long? = try {
        if (marker.exists()) marker.readText().trim().toLongOrNull() else null
    } catch (e: IOException) {
        KitsuLog.w(TAG, "Unreadable not-found marker ${marker.name}", e)
        null
    }

    private fun markNotFound(target: File) {
        val marker = notFoundMarker(target)
        try {
            marker.writeText(clock.nowMs().toString())
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Could not write the not-found marker ${marker.name}", e)
        }
    }

    private fun notFoundMarker(target: File): File =
        File(target.parentFile, target.nameWithoutExtension + NOT_FOUND_EXT)

    private fun coverFile(album: String, artist: String?): File =
        File(coverDir, "${artist.orEmpty()}|$album".md5Hex() + ".webp")

    private fun artistFile(artist: String): File = File(artistDir, artist.md5Hex() + ".webp")

    /**
     * Whether anything went wrong while asking. A source that is down or rate-limited is no evidence
     * the cover is missing, so no not-found marker is written.
     */
    private class SourceFailures {
        var occurred = false
    }

    private companion object {
        const val TAG = "RemoteArtwork"

        /** What an image host answers for an image that is not there; anything else is no answer. */
        val ABSENT_CODES = setOf(404, 410)
        const val COVER_DIR = "album_art"
        const val ARTIST_DIR = "artist_art"
        const val NOT_FOUND_EXT = ".miss"
        const val EMPTY_PICTURE_HASH = "d41d8cd98f00b204e9800998ecf8427e"
        const val COVER_QUALITY = 88
        const val MAX_COVER_SIZE = 1000
        const val MAX_DOWNLOAD_BYTES = 8L * 1024 * 1024
        const val DOWNLOAD_CHUNK_BYTES = 64L * 1024
        const val COVER_ART_SIZE = 500
        const val ITUNES_SMALL = "100x100bb"
        const val ITUNES_LARGE = "600x600bb"

        const val SOURCE_ITUNES = "itunes"
        const val SOURCE_DEEZER = "deezer"
        const val SOURCE_MUSICBRAINZ = "musicbrainz"
    }
}

/**
 * Whether a URL from a search answer may be downloaded. The answer is third-party data, so only
 * [ARTWORK_HOSTS] are allowed.
 */
internal fun isAllowedArtworkUrl(url: String): Boolean {
    val parsed = url.toHttpUrlOrNull() ?: return false
    if (parsed.scheme != "https") return false
    return ARTWORK_HOSTS.any { parsed.host == it || parsed.host.endsWith(".$it") }
}

/**
 * Hosts the three sources serve images from. The Cover Art Archive URL from MusicBrainz redirects to
 * the Internet Archive, so that host is listed too.
 */
private val ARTWORK_HOSTS = setOf(
    "mzstatic.com",
    "dzcdn.net",
    "deezer.com",
    "coverartarchive.org",
    "archive.org",
)

/**
 * Whether a search hit is the album asked for: folded token containment, so "Master of Puppets (Remastered)"
 * counts and "Ride the Lightning" does not.
 */
internal fun Candidate.matches(album: String, artist: String?): Boolean {
    if (!nameContains(this.album, album)) return false
    if (artist.isNullOrBlank()) return true
    // "Various Artists" and compilation credits differ constantly; a missing artist is no evidence.
    return this.artist.orEmpty().foldForMatching().isEmpty() || nameContains(this.artist, artist)
}

/**
 * Whether a search hit is the artist asked for. Containment must hold both ways, so "Metallica Tribute"
 * does not match "Metallica".
 */
internal fun ArtistCandidate.matches(artist: String): Boolean = sameName(name, artist)

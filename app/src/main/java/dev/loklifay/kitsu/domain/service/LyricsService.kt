package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.remote.api.LrclibApi
import dev.loklifay.kitsu.data.remote.api.LrclibPublishRequest
import dev.loklifay.kitsu.data.remote.api.LrclibResponse
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

/** LRCLIB lookups (exact, then search) behind a cache that also remembers misses for a day. */
@Singleton
class LyricsService @Inject constructor(
    private val lrclibApi: LrclibApi,
    private val lyricsCacheDao: LyricsCacheDao,
    private val clock: WallClock,
) {
    /** While LRCLIB is down every lookup (two per track in a library pass) fails the same way. */
    @Volatile
    private var outageReported = false

    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long? = null,
    ): LyricsResult? = when (val cached = findInCache(title, artist, durationMs ?: 0L)) {
        is CacheLookup.Hit -> cached.value
        CacheLookup.NotFound -> null
        CacheLookup.Unknown -> fetchFromProviders(title, artist, album, durationMs)
    }

    /**
     * Asks LRCLIB and writes down whatever came back, including nothing. A marker is only written
     * when every request was answered: an offline attempt must not poison the cache for a day.
     *
     * The album is tried first and then dropped, because LRCLIB matches it letter for letter. An exact match
     * with only plain text is checked against the search too: another upload may be synced.
     */
    private suspend fun fetchFromProviders(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long?,
    ): LyricsResult? {
        val durationSec = durationMs?.let { lrclibDurationSeconds(it) }
        val answers = mutableListOf<ProviderAnswer>()
        suspend fun attempt(call: suspend () -> ProviderAnswer): LyricsResult? =
            call().also(answers::add).let { (it as? ProviderAnswer.Found)?.result }

        val exact = album?.takeIf { it.isNotBlank() }
            ?.let { attempt { tryLrclibExact(title, artist, it, durationSec) } }
            ?: attempt { tryLrclibExact(title, artist, album = null, durationSec) }
        val found = if (exact == null || exact.isPlainOnly) {
            attempt { tryLrclibSearch(title, artist, durationSec) }?.takeUnless { exact != null && it.isPlainOnly }
                ?: exact
        } else {
            exact
        }

        when {
            found != null -> cacheResult(title, artist, album, durationMs ?: 0L, found)
            answers.all { it == ProviderAnswer.Absent } -> cacheNotFound(title, artist, album, durationMs ?: 0L)
        }
        return found
    }

    /** Free-text LRCLIB search, bypassing the cache. */
    suspend fun searchLyrics(query: String): List<LyricsSearchResult> =
        lrclibApi.searchLyrics(query = query).map { it.toSearchResult() }

    suspend fun searchLyrics(
        title: String? = null,
        artist: String? = null,
        album: String? = null,
    ): List<LyricsSearchResult> = lrclibApi.searchLyrics(
        trackName = title,
        artistName = artist,
        albumName = album,
    ).map { it.toSearchResult() }

    /** The user's pick for the track of [durationMs]: it replaces that version's answer, not another's. */
    suspend fun selectSearchResult(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long,
        result: LyricsSearchResult,
    ): PickedLyrics {
        val lyricsResult = LyricsResult(
            syncedLyrics = result.syncedLyrics,
            plainLyrics = result.plainLyrics,
            provider = result.provider,
            isInstrumental = result.isInstrumental,
        )
        return PickedLyrics(lyricsResult, replaced = cacheResult(title, artist, album, durationMs, lyricsResult))
    }

    /** Undoes a pick: the version holds what it held before it, even if something cached another answer since. */
    suspend fun restoreVersion(version: CachedLyricsVersion) {
        // Fresh ids: an old one may belong to another row by now.
        lyricsCacheDao.restoreVersion(
            version.titleKey,
            version.artistKey,
            version.fromMs,
            version.toMs,
            version.rows.map { it.copy(id = 0) },
        )
    }

    /**
     * Shares a text the user synced by hand. LRCLIB guards publishing with a proof of work, solved here first
     * (a few seconds). What was accepted is cached as this track's answer.
     */
    suspend fun publish(submission: LyricsSubmission): PublishOutcome {
        val durationSec = lrclibDurationSeconds(submission.durationMs) ?: return PublishOutcome.Rejected
        return try {
            val challenge = lrclibApi.requestChallenge()
            val nonce = solveLrclibChallenge(challenge.prefix, challenge.target)
            val response = lrclibApi.publish(
                publishToken = "${challenge.prefix}:$nonce",
                request = LrclibPublishRequest(
                    trackName = submission.title,
                    artistName = submission.artist,
                    albumName = submission.album.orEmpty(),
                    duration = durationSec,
                    plainLyrics = submission.plainLyrics,
                    syncedLyrics = submission.syncedLyrics,
                ),
            )
            if (response.isSuccessful) {
                cacheResult(
                    submission.title,
                    submission.artist,
                    submission.album,
                    submission.durationMs,
                    LyricsResult(submission.syncedLyrics, submission.plainLyrics, PROVIDER_LRCLIB),
                )
                PublishOutcome.Published
            } else {
                KitsuLog.w(TAG, "LRCLIB refused to publish: HTTP ${response.code()}", category = ErrorCategory.NETWORK)
                PublishOutcome.Rejected
            }
        } catch (e: HttpException) {
            KitsuLog.w(TAG, "LRCLIB gave no publish challenge", e, category = ErrorCategory.NETWORK)
            PublishOutcome.Unreachable
        } catch (e: IOException) {
            KitsuLog.w(TAG, "LRCLIB unreachable for publishing", e, category = ErrorCategory.NETWORK)
            PublishOutcome.Unreachable
        }
    }

    /**
     * The lengths of the versions whose answer is known, by folded title and artist; a stale "not
     * found" is not one. A track is answered when [pickLyricsVersion] finds it a length here.
     */
    suspend fun answeredVersions(): Map<Pair<String, String>, List<Long>> {
        val now = clock.nowMs()
        return lyricsCacheDao.getAnswers()
            .filterNot { it.isNotFound && isStaleNotFound(it.cachedAt, now) }
            .groupBy({ it.titleKey to it.artistKey }, { it.durationMs })
    }

    /** Drops what the track of [durationMs] would read: its own version's answer and a versionless one. */
    suspend fun clearCache(title: String, artist: String, durationMs: Long) {
        val titleKey = cacheKey(title)
        val artistKey = cacheKey(artist)
        lyricsCacheDao.deleteVersion(titleKey, artistKey, 0L, 0L)
        if (durationMs > 0) {
            val from = durationMs - VERSION_TOLERANCE_MS
            lyricsCacheDao.deleteVersion(titleKey, artistKey, from, durationMs + VERSION_TOLERANCE_MS)
        }
    }

    /**
     * Cache-only lookup for the widget, which cannot reach the network. LRC comes back as stored: the widget
     * follows the timestamps.
     */
    suspend fun cachedLyrics(title: String, artist: String, durationMs: Long): LyricsResult? =
        when (val cached = findInCache(title, artist, durationMs)) {
            is CacheLookup.Hit -> cached.value
            CacheLookup.NotFound, CacheLookup.Unknown -> null
        }

    /** [cachedLyrics] for many tracks in a few reads, by track id; tracks without cached text are left out. */
    suspend fun cachedLyricsOf(tracks: Collection<TrackEntity>): Map<Long, LyricsResult> {
        val versions = tracks.mapTo(LinkedHashSet()) { cacheKey(it.title) }
            .chunked(SQL_BIND_CHUNK)
            .flatMap { lyricsCacheDao.findVersionsOf(it) }
            .groupBy { it.titleKey to it.artistKey }
        return buildMap {
            for (track in tracks) {
                val own = versions[cacheKey(track.title) to cacheKey(track.artist)] ?: continue
                (answerIn(own, track.duration) as? CacheLookup.Hit)?.let { put(track.id, it.value) }
            }
        }
    }

    /** Emits whenever the answer the track of [durationMs] would read is written, replaced or dropped. */
    fun cachedAnswerChanges(title: String, artist: String, durationMs: Long): Flow<Unit> =
        lyricsCacheDao.observeVersions(cacheKey(title), cacheKey(artist))
            .map { rows -> pickLyricsVersion(rows, durationMs) { it.durationMs }?.let { it.id to it.cachedAt } }
            .distinctUntilChanged()
            .drop(1)
            .map { }

    /** A row recording that no provider has the text differs from no row at all. */
    private suspend fun findInCache(title: String, artist: String, durationMs: Long): CacheLookup<LyricsResult> =
        answerIn(lyricsCacheDao.findVersions(cacheKey(title), cacheKey(artist)), durationMs)

    private fun answerIn(versions: List<LyricsCacheEntity>, durationMs: Long): CacheLookup<LyricsResult> {
        val cached = pickLyricsVersion(versions, durationMs) { it.durationMs } ?: return CacheLookup.Unknown

        if (cached.syncedLyrics == null && cached.plainLyrics == null && !cached.isInstrumental) {
            return notFoundSince(cached.cachedAt, clock.nowMs())
        }

        return CacheLookup.Hit(
            LyricsResult(
                syncedLyrics = cached.syncedLyrics,
                plainLyrics = cached.plainLyrics,
                provider = cached.provider,
                isInstrumental = cached.isInstrumental,
            ),
        )
    }

    private suspend fun tryLrclibExact(
        title: String,
        artist: String,
        album: String?,
        durationSec: Int?,
    ): ProviderAnswer = ask("exact match for $artist — $title") {
        lrclibApi.getLyrics(
            trackName = title,
            artistName = artist,
            albumName = album,
            durationSeconds = durationSec,
        ).toLyricsResult()
    }

    private suspend fun tryLrclibSearch(title: String, artist: String, durationSec: Int?): ProviderAnswer =
        ask("search for $artist — $title") {
            pickSearchMatch(lrclibApi.searchLyrics(trackName = title, artistName = artist), durationSec)
        }

    /**
     * Separates "the provider has no such text" from "the provider could not be reached"; only the
     * first is worth remembering.
     */
    private suspend fun ask(what: String, call: suspend () -> LyricsResult?): ProviderAnswer = try {
        (call()?.let(ProviderAnswer::Found) ?: ProviderAnswer.Absent).also { outageReported = false }
    } catch (e: HttpException) {
        if (e.code() == HTTP_NOT_FOUND) {
            outageReported = false
            ProviderAnswer.Absent
        } else {
            reportFailure("LRCLIB refused the $what", e)
            ProviderAnswer.Unreachable
        }
    } catch (e: IOException) {
        reportFailure("LRCLIB unreachable for the $what", e)
        ProviderAnswer.Unreachable
    }

    private fun reportFailure(message: String, error: Exception) {
        if (outageReported) {
            KitsuLog.d(TAG, "$message: $error")
        } else {
            outageReported = true
            KitsuLog.w(TAG, "$message; the next failures go unlogged until it answers", error, ErrorCategory.NETWORK)
        }
    }

    private sealed interface ProviderAnswer {
        data class Found(val result: LyricsResult) : ProviderAnswer

        /** The provider answered, and it has nothing. */
        data object Absent : ProviderAnswer

        data object Unreachable : ProviderAnswer
    }

    private suspend fun cacheResult(
        title: String,
        artist: String,
        album: String?,
        durationMs: Long,
        result: LyricsResult,
    ) = cacheVersion(
        LyricsCacheEntity(
            titleKey = cacheKey(title),
            artistKey = cacheKey(artist),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs.coerceAtLeast(0L),
            syncedLyrics = result.syncedLyrics,
            plainLyrics = result.plainLyrics,
            provider = result.provider,
            isInstrumental = result.isInstrumental,
        ),
    )

    private suspend fun cacheNotFound(title: String, artist: String, album: String?, durationMs: Long) = cacheVersion(
        LyricsCacheEntity(
            titleKey = cacheKey(title),
            artistKey = cacheKey(artist),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs.coerceAtLeast(0L),
            syncedLyrics = null,
            plainLyrics = null,
            provider = "none",
            isInstrumental = false,
        ),
    )

    /** A versionless answer replaces only the versionless one; a version's, every row within its tolerance. */
    private suspend fun cacheVersion(entity: LyricsCacheEntity): CachedLyricsVersion {
        val tolerance = if (entity.durationMs > 0) VERSION_TOLERANCE_MS else 0L
        val fromMs = entity.durationMs - tolerance
        val toMs = entity.durationMs + tolerance
        val replaced = lyricsCacheDao.replaceVersion(entity, fromMs, toMs)
        return CachedLyricsVersion(entity.titleKey, entity.artistKey, fromMs, toMs, replaced)
    }

    private fun cacheKey(value: String) = lyricsCacheKey(value)

    private fun LrclibResponse.toSearchResult() = LyricsSearchResult(
        id = id,
        trackName = trackName,
        artistName = artistName,
        albumName = albumName,
        duration = duration,
        syncedLyrics = syncedLyrics,
        plainLyrics = plainLyrics,
        isInstrumental = instrumental,
        provider = PROVIDER_LRCLIB,
    )

    companion object {
        const val PROVIDER_LRCLIB = "lrclib"
        private const val TAG = "LyricsService"
        private const val HTTP_NOT_FOUND = 404
    }
}

/** How the lyrics cache folds a title or an artist; Kotlin's, since SQLite's `LOWER` leaves Cyrillic alone. */
fun lyricsCacheKey(value: String): String = value.lowercase().trim()

/** Two lengths this close are one version of a song, as LRCLIB itself matches a duration. */
internal const val VERSION_TOLERANCE_MS = 2_000L

/**
 * The cached version a track of [durationMs] reads: the closest within [VERSION_TOLERANCE_MS], else one
 * stored before versions were told apart (length 0). A stream of unknown length takes any.
 */
internal fun <T> pickLyricsVersion(versions: List<T>, durationMs: Long, lengthOf: (T) -> Long): T? {
    if (durationMs <= 0) return versions.firstOrNull()
    return versions
        .filter { lengthOf(it) > 0 && abs(lengthOf(it) - durationMs) <= VERSION_TOLERANCE_MS }
        .minByOrNull { abs(lengthOf(it) - durationMs) }
        ?: versions.firstOrNull { lengthOf(it) == 0L }
}

/** LRCLIB takes whole seconds from 1 to 3600 and answers anything else with a 400, which reads as an outage. */
internal fun lrclibDurationSeconds(durationMs: Long): Int? =
    (durationMs / MS_PER_SECOND).toInt().takeIf { it in 1..LRCLIB_MAX_DURATION_SEC }

/**
 * The search result to trust. Synced text only from an upload within [SEARCH_DURATION_TOLERANCE_SEC] of the
 * file, closest first (another cut has other timestamps); otherwise any upload's plain text will do.
 */
internal fun pickSearchMatch(candidates: List<LrclibResponse>, durationSec: Int?): LyricsResult? {
    fun distance(candidate: LrclibResponse): Double? =
        if (durationSec == null) 0.0 else candidate.duration?.let { abs(it - durationSec) }
    val close = candidates
        .filter { candidate -> distance(candidate)?.let { it <= SEARCH_DURATION_TOLERANCE_SEC } ?: true }
        .sortedBy { distance(it) ?: Double.MAX_VALUE }
    close.firstOrNull { it.syncedLyrics != null }?.let { return it.toLyricsResult() }
    close.firstOrNull { it.instrumental }?.let { return it.toLyricsResult() }
    return (close + candidates).firstOrNull { it.plainLyrics != null }
        ?.let { LyricsResult(plainLyrics = it.plainLyrics, provider = LyricsService.PROVIDER_LRCLIB) }
}

internal fun LrclibResponse.toLyricsResult(): LyricsResult? = when {
    instrumental -> LyricsResult(provider = LyricsService.PROVIDER_LRCLIB, isInstrumental = true)
    syncedLyrics == null && plainLyrics == null -> null
    else -> LyricsResult(syncedLyrics, plainLyrics, LyricsService.PROVIDER_LRCLIB)
}

private val LyricsResult.isPlainOnly: Boolean
    get() = syncedLyrics == null && plainLyrics != null

private const val MS_PER_SECOND = 1000L
private const val LRCLIB_MAX_DURATION_SEC = 3600
private const val SEARCH_DURATION_TOLERANCE_SEC = 3.0

data class LyricsResult(
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val provider: String,
    val isInstrumental: Boolean = false,
)

/** The cached answers of one version of a song, as a pick found them. */
data class CachedLyricsVersion(
    val titleKey: String,
    val artistKey: String,
    val fromMs: Long,
    val toMs: Long,
    val rows: List<LyricsCacheEntity>,
)

data class PickedLyrics(val result: LyricsResult, val replaced: CachedLyricsVersion)

data class LyricsSubmission(
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val syncedLyrics: String,
    val plainLyrics: String,
)

sealed interface PublishOutcome {
    data object Published : PublishOutcome

    /** LRCLIB answered and said no; a repeat gets the same answer. */
    data object Rejected : PublishOutcome

    data object Unreachable : PublishOutcome
}

data class LyricsSearchResult(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String? = null,
    val duration: Double? = null,
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val isInstrumental: Boolean = false,
    val provider: String,
)

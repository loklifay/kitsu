package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.remote.api.ListenBrainzAdditionalInfo
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzListen
import dev.loklifay.kitsu.data.remote.api.ListenBrainzSubmission
import dev.loklifay.kitsu.data.remote.api.ListenBrainzTrackMetadata
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.util.KitsuLog
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException

/**
 * ListenBrainz submissions. [onTrackHeard] comes from `ListeningTimer` (a wall clock would count
 * pauses); a submission that could not reach the server waits in a queue until the network returns.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ScrobblerService @Inject constructor(
    private val listenBrainzApi: ListenBrainzApi,
    private val scrobbleQueueDao: ScrobbleQueueDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
    private val prefsRepo: UserPreferencesRepository,
    private val networkService: NetworkService,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Every request in flight and the pending retry. A full reset cancels them so a late answer cannot
     * write its listen into the fresh queue.
     */
    private var submissions = submissionScope()

    private var currentTrack: Track? = null
    private var trackStartTime: Long = 0L

    /** One pass over the queue at a time, whoever asks: the network, a new token, a scheduled retry. */
    private val flushing = Mutex()

    /** The retry a failed pass asked for; a later pass replaces it. */
    private var retry: Job? = null

    /** Doubles with each consecutive failure up to [MAX_RETRY_DELAY_MS]. */
    private var retryDelayMs = FIRST_RETRY_DELAY_MS

    init {
        // Flushes when connectivity returns or the token changes; nothing is watched while ListenBrainz is off.
        prefsRepo.integrationPreferences
            .map { prefs -> prefs.listenbrainzToken.takeIf { prefs.listenbrainzEnabled && it.isNotEmpty() } }
            .distinctUntilChanged()
            .flatMapLatest { token -> if (token != null) connectivity() else emptyFlow() }
            .filter { it }
            .onEach { flushQueue() }
            .launchIn(scope)
    }

    /** Connectivity only; metering is irrelevant here. */
    private fun connectivity(): Flow<Boolean> =
        networkService.observeNetworkState().map { it.isConnected }.distinctUntilChanged()

    fun onTrackStarted(track: Track) {
        // ListenBrainz keys a listen on the artist name, and the app stores a missing tag as empty.
        if (track.artist.isBlank()) {
            currentTrack = null
            return
        }
        currentTrack = track
        trackStartTime = System.currentTimeMillis()

        submissions.launch { sendNowPlaying(track) }
    }

    /** The track this service is holding was heard long enough to count; submit it once. */
    fun onTrackHeard() {
        val track = currentTrack ?: return
        val startedAt = trackStartTime
        if (startedAt == 0L) return
        currentTrack = null
        trackStartTime = 0L
        submissions.launch { scrobbleTrack(track, startedAt / MILLIS_PER_SECOND) }
    }

    /** Cancels and waits out what is in flight, and forgets the track being heard; for a full reset. */
    suspend fun forgetPending() {
        currentTrack = null
        trackStartTime = 0L
        val running = submissions
        submissions = submissionScope()
        retry = null
        retryDelayMs = FIRST_RETRY_DELAY_MS
        running.coroutineContext.job.cancelAndJoin()
    }

    private fun submissionScope() = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))

    fun onPlaybackStopped() {
        currentTrack = null
        trackStartTime = 0L
    }

    /** Asks ListenBrainz about a token; "refused" and "unreachable" differ so offline is not a bad token. */
    suspend fun validateListenBrainzToken(token: String): TokenValidation = try {
        val response = listenBrainzApi.validateToken("Token $token")
        val userName = response.userName
        if (response.valid && userName != null) TokenValidation.Valid(userName) else TokenValidation.Rejected
    } catch (e: IOException) {
        KitsuLog.w(TAG, "ListenBrainz unreachable while validating a token", e, category = ErrorCategory.NETWORK)
        TokenValidation.Unreachable
    } catch (e: HttpException) {
        if (e.code() == HTTP_UNAUTHORIZED) {
            TokenValidation.Rejected
        } else {
            KitsuLog.w(TAG, "ListenBrainz refused the token check", e, category = ErrorCategory.NETWORK)
            TokenValidation.Unreachable
        }
    }

    /**
     * Sends the whole queue, a page at a time. A rejected token keeps it for when the token is fixed; an
     * unreachable or busy server stops the pass and schedules another, later each time it fails again.
     */
    private suspend fun flushQueue() = flushing.withLock {
        scrobbleQueueDao.deleteFailed()

        val prefs = prefsRepo.integrationPreferences.first()
        if (!prefs.listenbrainzEnabled || prefs.listenbrainzToken.isEmpty()) return@withLock

        while (true) {
            val page = scrobbleQueueDao.getPending()
            if (page.isEmpty()) break
            if (!sendPage(page, prefs.listenbrainzToken)) return@withLock
        }
        retryDelayMs = FIRST_RETRY_DELAY_MS
    }

    /** False when the pass has to stop: the token is refused, or the server is to be asked again later. */
    private suspend fun sendPage(page: List<ScrobbleQueueEntity>, token: String): Boolean {
        for (entry in page) {
            val outcome = attempt {
                submitListen(
                    token = token,
                    artist = entry.artist,
                    track = entry.title,
                    album = entry.album,
                    info = entry.additionalInfo(),
                    timestamp = entry.timestamp,
                )
            }
            when (outcome) {
                Outcome.Sent, Outcome.ListenRejected -> scrobbleQueueDao.delete(entry.id)
                is Outcome.RetryLater -> {
                    scrobbleQueueDao.incrementRetry(entry.id)
                    scheduleRetry(outcome.afterMs)
                    return false
                }
                Outcome.TokenRejected -> return false
            }
        }
        return true
    }

    /** [afterMs] is what the server asked for (`Retry-After`), when it said. */
    private fun scheduleRetry(afterMs: Long?) {
        val wait = afterMs ?: retryDelayMs
        retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
        retry?.cancel()
        retry = submissions.launch {
            delay(wait)
            flushQueue()
        }
    }

    /** Not queued: a stale listen is no longer "now playing". */
    private suspend fun sendNowPlaying(track: Track) {
        val prefs = prefsRepo.integrationPreferences.first()
        if (!prefs.listenbrainzEnabled || prefs.listenbrainzToken.isEmpty()) return

        attempt {
            listenBrainzApi.submitListen(
                auth = "Token ${prefs.listenbrainzToken}",
                payload = ListenBrainzSubmission(
                    listenType = "playing_now",
                    payload = listOf(
                        ListenBrainzListen(
                            listenedAt = null,
                            trackMetadata = ListenBrainzTrackMetadata(
                                artistName = track.artist,
                                trackName = track.title,
                                releaseName = track.album,
                                additionalInfo = additionalInfoOf(track, trackNumber = track.trackNumber),
                            ),
                        ),
                    ),
                ),
            )
        }
    }

    private suspend fun scrobbleTrack(track: Track, timestamp: Long) {
        val prefs = prefsRepo.integrationPreferences.first()
        if (!prefs.listenbrainzEnabled || prefs.listenbrainzToken.isEmpty()) return

        val info = additionalInfoOf(track)
        val outcome = attempt {
            submitListen(
                token = prefs.listenbrainzToken,
                artist = track.artist,
                track = track.title,
                album = track.album,
                info = info,
                timestamp = timestamp,
            )
        }
        if (outcome is Outcome.RetryLater) {
            scrobbleQueueDao.insert(
                ScrobbleQueueEntity(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationSeconds = (track.duration / MILLIS_PER_SECOND).toInt(),
                    timestamp = timestamp,
                    recordingMbid = info.recordingMbid,
                    releaseMbid = info.releaseMbid,
                    releaseGroupMbid = info.releaseGroupMbid,
                    trackMbid = info.trackMbid,
                    artistMbids = info.artistMbids?.joinToString(MBID_SEPARATOR),
                    workMbids = info.workMbids?.joinToString(MBID_SEPARATOR),
                ),
            )
            if (retry?.isActive != true) scheduleRetry(outcome.afterMs)
        }
    }

    /** What the library knows of [track] beyond its names; a stream or an external file has no ids. */
    private suspend fun additionalInfoOf(track: Track, trackNumber: Int? = null): ListenBrainzAdditionalInfo {
        val ids = track.id.takeIf { it > 0 }?.let { musicBrainzDao.get(it) }?.toDomain()
        return ListenBrainzAdditionalInfo(
            durationMs = track.duration,
            trackNumber = trackNumber,
            recordingMbid = ids?.recordingId,
            trackMbid = ids?.releaseTrackId,
            releaseMbid = ids?.releaseId,
            releaseGroupMbid = ids?.releaseGroupId,
            artistMbids = ids?.artistIds?.ifEmpty { null },
            workMbids = ids?.workIds?.ifEmpty { null },
        )
    }

    private fun ScrobbleQueueEntity.additionalInfo() = ListenBrainzAdditionalInfo(
        durationMs = durationSeconds?.let { it * MILLIS_PER_SECOND },
        recordingMbid = recordingMbid,
        trackMbid = trackMbid,
        releaseMbid = releaseMbid,
        releaseGroupMbid = releaseGroupMbid,
        artistMbids = artistMbids?.split(MBID_SEPARATOR),
        workMbids = workMbids?.split(MBID_SEPARATOR),
    )

    // Retrofit and Moshi throw unchecked on a malformed answer; a listen must never take the app down.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun attempt(submit: suspend () -> Unit): Outcome = try {
        submit()
        Outcome.Sent
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        KitsuLog.i(TAG, "ListenBrainz unreachable: ${e.message}")
        Outcome.RetryLater()
    } catch (e: HttpException) {
        when (e.code()) {
            HTTP_UNAUTHORIZED -> {
                KitsuLog.w(TAG, "ListenBrainz no longer accepts the token", e, category = ErrorCategory.NETWORK)
                Outcome.TokenRejected
            }
            in HTTP_CLIENT_ERRORS -> {
                KitsuLog.w(TAG, "ListenBrainz refused a listen", e, category = ErrorCategory.NETWORK)
                Outcome.ListenRejected
            }
            else -> {
                KitsuLog.i(TAG, "ListenBrainz is busy: HTTP ${e.code()}")
                Outcome.RetryLater(retryAfterMs(e))
            }
        }
    } catch (e: Exception) {
        KitsuLog.w(TAG, "ListenBrainz submission failed", e, category = ErrorCategory.NETWORK)
        Outcome.RetryLater()
    }

    /** `Retry-After` in seconds, as ListenBrainz sends it with a 429; a date form is left to the backoff. */
    private fun retryAfterMs(e: HttpException): Long? = e.response()?.headers()?.get("Retry-After")
        ?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        ?.let { (it * MILLIS_PER_SECOND).coerceAtMost(MAX_RETRY_DELAY_MS) }

    private sealed interface Outcome {
        data object Sent : Outcome

        data class RetryLater(val afterMs: Long? = null) : Outcome

        data object TokenRejected : Outcome

        data object ListenRejected : Outcome
    }

    private suspend fun submitListen(
        token: String,
        artist: String,
        track: String,
        album: String?,
        info: ListenBrainzAdditionalInfo,
        timestamp: Long,
    ) {
        listenBrainzApi.submitListen(
            auth = "Token $token",
            payload = ListenBrainzSubmission(
                listenType = "single",
                payload = listOf(
                    ListenBrainzListen(
                        listenedAt = timestamp,
                        trackMetadata = ListenBrainzTrackMetadata(
                            artistName = artist,
                            trackName = track,
                            releaseName = album,
                            additionalInfo = info,
                        ),
                    ),
                ),
            ),
        )
    }
}

sealed interface TokenValidation {
    data class Valid(val userName: String) : TokenValidation

    data object Rejected : TokenValidation

    data object Unreachable : TokenValidation
}

private const val TAG = "ScrobblerService"
private const val MBID_SEPARATOR = ";"
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_TOO_MANY_REQUESTS = 429

/** 429 means retry later; the listen itself is not rejected. */
private val HTTP_CLIENT_ERRORS = (400..499) - HTTP_TOO_MANY_REQUESTS
private const val MILLIS_PER_SECOND = 1000L
private const val FIRST_RETRY_DELAY_MS = 60_000L
private const val MAX_RETRY_DELAY_MS = 30 * 60_000L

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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

/**
 * ListenBrainz submissions. [onTrackHeard] comes from `ListeningTimer` (a wall clock would count
 * pauses); every listen is queued first and sent from the queue by one sender per enabled token.
 */
@Singleton
class ScrobblerService @Inject constructor(
    private val listenBrainzApi: ListenBrainzApi,
    private val scrobbleQueueDao: ScrobbleQueueDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
    private val prefsRepo: UserPreferencesRepository,
    private val networkService: NetworkService,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _tokenRejected = MutableStateFlow(false)

    /** The server refused the current token; kept in memory, so a restart shows it again at the first send. */
    val tokenRejected: StateFlow<Boolean> = _tokenRejected.asStateFlow()

    /** Wakes the current token's sender; a sender that is gone or waiting on a refused token ignores it. */
    @Volatile
    private var wakeSender: SendChannel<Unit>? = null

    /** The sender, every request and every queue write; [stoppedFor] cancels it and starts another. */
    @Volatile
    private var owner = ownerScope()

    private var currentTrack: Track? = null
    private var trackStartTime: Long = 0L

    /**
     * Starts the sender. Each change of the token or the switch ends the previous token's sender after the
     * request it has in flight, so no listen goes out twice.
     */
    private fun ownerScope(): CoroutineScope {
        val owner = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
        val ownerJob = owner.coroutineContext.job
        owner.launch {
            prefsRepo.integrationPreferences
                .map { prefs -> prefs.listenbrainzToken.takeIf { prefs.listenbrainzEnabled && it.isNotEmpty() } }
                .distinctUntilChanged()
                .collectLatest { token ->
                    // collectLatest has joined the previous sender here, so its 401 cannot land after this.
                    _tokenRejected.value = false
                    if (token != null) sendWhileCurrent(token, ownerJob)
                }
        }
        return owner
    }

    /** Sends the queue at the start, after each new listen and whenever the network returns. */
    private suspend fun sendWhileCurrent(token: String, ownerJob: Job) = coroutineScope {
        val wakeUps = Channel<Unit>(Channel.CONFLATED)
        wakeUps.trySend(Unit)
        wakeSender = wakeUps
        launch { connectivity().filter { it }.collect { wakeUps.trySend(Unit) } }

        var retryDelayMs = FIRST_RETRY_DELAY_MS
        var wait: Long? = null
        while (true) {
            if (wait == null) wakeUps.receive() else withTimeoutOrNull(wait) { wakeUps.receive() }
            wait = when (val outcome = sendQueue(token, ownerJob)) {
                Outcome.Sent, Outcome.ListenRejected -> {
                    retryDelayMs = FIRST_RETRY_DELAY_MS
                    null
                }
                // A refused token is not tried again; a new token or the switch starts the next sender.
                Outcome.TokenRejected -> {
                    _tokenRejected.value = true
                    awaitCancellation()
                }
                is Outcome.RetryLater -> (outcome.afterMs ?: retryDelayMs).also {
                    retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
                }
            }
        }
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

        owner.launch { sendNowPlaying(track) }
    }

    /** The track this service is holding was heard long enough to count; submit it once. */
    fun onTrackHeard() {
        val track = currentTrack ?: return
        val startedAt = trackStartTime
        if (startedAt == 0L) return
        currentTrack = null
        trackStartTime = 0L
        owner.launch {
            if (enqueue(track, startedAt / MILLIS_PER_SECOND)) wakeSender?.trySend(Unit)
        }
    }

    /**
     * Runs [block] with every request and queue write cancelled and waited out, for a full reset; a listen
     * heard meanwhile is dropped, as the reset drops the queue. The sender starts again afterwards.
     */
    suspend fun <T> stoppedFor(block: suspend () -> T): T {
        currentTrack = null
        trackStartTime = 0L
        owner.coroutineContext.job.cancelAndJoin()
        _tokenRejected.value = false
        try {
            return block()
        } finally {
            owner = ownerScope()
        }
    }

    fun queuedListens(): Flow<Int> = scrobbleQueueDao.observeCount()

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
     * Sends the whole queue, a page at a time; [Outcome.Sent] once it is empty. A rejected token keeps it for
     * when the token is fixed; an unreachable or busy server stops the pass until the next one.
     */
    private suspend fun sendQueue(token: String, ownerJob: Job): Outcome {
        while (true) {
            val page = scrobbleQueueDao.getPending()
            if (page.isEmpty()) return Outcome.Sent
            for (entry in page) {
                currentCoroutineContext().ensureActive()
                // Under the owner: a token change waits for this answer, only a reset cuts it short.
                when (val outcome = withContext(ownerJob) { send(entry, token) }) {
                    Outcome.Sent, Outcome.ListenRejected -> Unit
                    is Outcome.RetryLater, Outcome.TokenRejected -> return outcome
                }
            }
        }
    }

    private suspend fun send(entry: ScrobbleQueueEntity, token: String): Outcome {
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
        if (outcome == Outcome.Sent || outcome == Outcome.ListenRejected) scrobbleQueueDao.delete(entry.id)
        return outcome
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

    /** Written before any attempt to send it, so no failure loses the listen; false while ListenBrainz is off. */
    private suspend fun enqueue(track: Track, timestamp: Long): Boolean {
        val prefs = prefsRepo.integrationPreferences.first()
        if (!prefs.listenbrainzEnabled || prefs.listenbrainzToken.isEmpty()) return false

        val info = additionalInfoOf(track)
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
        return true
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

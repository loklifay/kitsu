package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.di.IoDispatcher
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

enum class LyricsState(val wire: String) {
    SYNCED("synced"),
    PLAIN("plain"),
    INSTRUMENTAL("instrumental"),
    MISSING("missing"),
}

/** The `lyrics=` filter of the track list; [ANY] filters nothing but adds the status to every row. */
enum class LyricsFilter(val wire: String) {
    ANY("any"),
    MISSING("missing"),
    PLAIN("plain"),
    SYNCED("synced"),
    ;

    fun accepts(state: LyricsState): Boolean = when (this) {
        ANY -> true
        MISSING -> state == LyricsState.MISSING
        PLAIN -> state == LyricsState.PLAIN
        SYNCED -> state == LyricsState.SYNCED
    }

    companion object {
        fun of(wire: String?): LyricsFilter? = entries.firstOrNull { it.wire == wire }
    }
}

/** [source] is null exactly when nothing was found. */
data class ApiLyricsStatus(val state: LyricsState, val source: LyricsOrigin?) {
    companion object {
        val MISSING = ApiLyricsStatus(LyricsState.MISSING, null)
    }
}

/** [text] is LRC for synced lyrics and the editor's plain form otherwise; empty when there is none. */
data class ApiLyricsText(val status: ApiLyricsStatus, val text: String)

/** [text] null drops the user's own version of the track. */
data class ApiLyricsWrite(val trackId: Long, val text: String?)

sealed interface ApiLyricsOutcome {
    /** [lrcFile] names the `.lrc` written beside the track, when one was asked for and could be. */
    data class Saved(val state: LyricsState, val lrcFile: String?) : ApiLyricsOutcome

    data object Cleared : ApiLyricsOutcome

    data class Refused(val code: String) : ApiLyricsOutcome
}

/**
 * Lyrics for the public API. Statuses never read tags: opening every file of a large library takes minutes.
 * Writes are the user's own version, as the editor saves it, so the app can undo them and a backup carries them.
 */
@Singleton
class WifiApiLyrics @Inject constructor(
    private val trackDao: TrackDao,
    private val userLyrics: UserLyrics,
    private val localLyrics: LocalLyrics,
    private val lyricsService: LyricsService,
    private val resolver: TrackLyricsResolver,
    private val lyricsExport: LyricsExport,
    private val parser: LyricsParserService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    /** In the order asked; an id not in the library maps to null. */
    suspend fun statuses(trackIds: List<Long>): List<ApiLyricsStatus?> {
        val tracks = withContext(ioDispatcher) { trackDao.getTrackMap(trackIds.distinct()) }
        val found = statusesOf(tracks.values.toList())
        return trackIds.map { found[it] }
    }

    suspend fun statusesOf(tracks: List<TrackEntity>): Map<Long, ApiLyricsStatus> = withContext(ioDispatcher) {
        val own = userLyrics.storedIn(tracks.map { it.id })
        // A cue track's file is the whole image: the `.lrc` beside it is the album's.
        val sidecars = localLyrics.sidecars(tracks.filter { it.cue == null }.map { it.filePath })
        val known = tracks.associate { track ->
            val sidecar = sidecars[track.filePath].takeIf { track.cue == null }
            track.id to (own[track.id]?.let(::ownStatus) ?: sidecar?.let(::sidecarStatus))
        }
        val cached = lyricsService.cachedLyricsOf(tracks.filter { known[it.id] == null })
        known.mapValues { (trackId, status) ->
            status ?: cached[trackId]?.let(::cachedStatus) ?: ApiLyricsStatus.MISSING
        }
    }

    private fun sidecarStatus(sidecar: File): ApiLyricsStatus? {
        val lines = localLyrics.readSidecar(sidecar)?.let(parser::parseLrc).orEmpty()
        return ApiLyricsStatus(LyricsState.SYNCED, LyricsOrigin.LOCAL_FILE).takeIf { lines.isNotEmpty() }
    }

    private fun cachedStatus(cached: LyricsResult): ApiLyricsStatus {
        val state = when {
            cached.syncedLyrics?.let(parser::parseLrc).orEmpty().isNotEmpty() -> LyricsState.SYNCED
            cached.plainLyrics?.let(parser::parsePlainText).orEmpty().isNotEmpty() -> LyricsState.PLAIN
            else -> LyricsState.INSTRUMENTAL
        }
        return ApiLyricsStatus(state, LyricsOrigin.ONLINE)
    }

    /** As [UserLyrics.lines] reads it: an empty untimed row is a blank edit, an empty timed one hides the rest. */
    private fun ownStatus(own: UserLyricsEntity): ApiLyricsStatus? {
        val state = when {
            own.lyrics.isEmpty() && !own.timed -> return null
            own.lyrics.isEmpty() -> LyricsState.INSTRUMENTAL
            own.timed -> LyricsState.SYNCED
            else -> LyricsState.PLAIN
        }
        return ApiLyricsStatus(state, LyricsOrigin.USER)
    }

    /** What the lyrics screen would show without the network, tags included; null for a track not in the library. */
    suspend fun read(trackId: Long): ApiLyricsText? {
        val track = withContext(ioDispatcher) { trackDao.getTrackById(trackId) } ?: return null
        val resolved = resolver.resolveOffline(track.toDomain()) ?: return ApiLyricsText(ApiLyricsStatus.MISSING, "")
        val lines = resolved.lines
        val state = when {
            lines.isEmpty() -> LyricsState.INSTRUMENTAL
            lines.isTimed() -> LyricsState.SYNCED
            else -> LyricsState.PLAIN
        }
        val text = if (lines.isTimed()) parser.generateLrc(lines) else parser.editableText(lines)
        return ApiLyricsText(ApiLyricsStatus(state, resolved.origin), text)
    }

    /**
     * One item at a time, in order, calling [onItem] after each; [saveLrc] also writes synced text as an `.lrc`
     * beside the file.
     */
    suspend fun write(items: List<ApiLyricsWrite>, saveLrc: Boolean, onItem: () -> Unit = {}): List<ApiLyricsOutcome> =
        items.map { item -> write(item, saveLrc).also { onItem() } }

    private suspend fun write(item: ApiLyricsWrite, saveLrc: Boolean): ApiLyricsOutcome {
        withContext(ioDispatcher) { trackDao.getTrackById(item.trackId) }
            ?: return ApiLyricsOutcome.Refused(ApiErrorCode.NOT_FOUND)
        val text = item.text
        if (text == null) {
            userLyrics.clear(item.trackId)
            return ApiLyricsOutcome.Cleared
        }
        val lines = text.takeIf { it.length <= MAX_TEXT_CHARS }?.let(::linesOf)
        return when {
            lines == null -> ApiLyricsOutcome.Refused(ApiErrorCode.TEXT_TOO_LONG)
            lines.isEmpty() -> ApiLyricsOutcome.Refused(ApiErrorCode.EMPTY_TEXT)
            else -> save(item.trackId, lines, saveLrc)
        }
    }

    private suspend fun save(trackId: Long, lines: List<LyricsLine>, saveLrc: Boolean): ApiLyricsOutcome {
        if (!userLyrics.replace(trackId, lines)) return ApiLyricsOutcome.Refused(ApiErrorCode.NOT_FOUND)
        val synced = lines.isTimed()
        val lrcFile = if (saveLrc && synced) {
            lyricsExport.write(trackId, parser.generateLrc(lines))?.let { File(it).name }
        } else {
            null
        }
        return ApiLyricsOutcome.Saved(if (synced) LyricsState.SYNCED else LyricsState.PLAIN, lrcFile)
    }

    /** LRC when the text carries timestamps, else the plain form the editor writes, translations marked by "=". */
    private fun linesOf(text: String): List<LyricsLine> = parser.parseLrc(text).ifEmpty { parser.parseEditedText(text) }

    internal companion object {
        /** Far above any song; keeps one item of a batch from filling the memory. */
        const val MAX_TEXT_CHARS = 64_000
    }
}

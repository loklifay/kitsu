package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.ownsFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Lyrics sources in order: the user's version, the `.lrc`, the tags, then LRCLIB via the cache; every reader asks here.
 */
@Singleton
class TrackLyricsResolver @Inject constructor(
    private val userLyrics: UserLyrics,
    private val localLyrics: LocalLyrics,
    private val lyricsExport: LyricsExport,
    private val lyricsService: LyricsService,
    private val parser: LyricsParserService,
    private val preferences: UserPreferencesRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    suspend fun resolve(track: Track): ResolvedLyrics? = withContext(ioDispatcher) {
        own(track) ?: local(track) ?: online(track)
    }

    /** The same order without the network: LRCLIB only as far as the cache already holds it. */
    suspend fun resolveOffline(track: Track): ResolvedLyrics? = withContext(ioDispatcher) {
        own(track) ?: local(track) ?: cached(track)
    }

    /** "Search online" on the lyrics screen: past whatever the file carries and past the cache. */
    suspend fun refreshOnline(track: Track): ResolvedLyrics? = withContext(ioDispatcher) {
        lyricsService.clearCache(track.title, track.artist, track.duration)
        online(track)
    }

    /**
     * True when the track has lyrics afterwards; asks the network only when the file carries none it
     * can use: an empty or untimed `.lrc` counts as none, as it does when the screen reads it.
     */
    suspend fun prefetch(track: Track): Boolean = prefetchCopies(listOf(track))

    /**
     * [prefetch] for one song on several albums, true when every copy has lyrics afterwards. Only the first copy
     * without text of its own asks the network; the rest take its answer from the cache, or wait for the next pass.
     */
    suspend fun prefetchCopies(copies: List<Track>): Boolean = withContext(ioDispatcher) {
        var asked = false
        var found = true
        for (copy in copies) {
            if (own(copy) != null || local(copy) != null) continue
            val answer = if (asked) cachedAnswer(copy) else online(copy)
            asked = true
            if (answer == null) found = false
        }
        found
    }

    /**
     * Emits when the cached online answer for this track changes: filled by a library pass or the
     * read-ahead, or another one picked by the user.
     */
    fun cachedAnswerChanges(track: Track): Flow<Unit> =
        lyricsService.cachedAnswerChanges(track.title, track.artist, track.duration)

    /**
     * Whether the track's `.lrc` was written after the user's own version (by another app, or copied in).
     * The user's version takes precedence and hides it.
     */
    suspend fun hasNewerSidecar(track: Track): Boolean = withContext(ioDispatcher) {
        val savedAt = userLyrics.stored(track.id)?.savedAt ?: return@withContext false
        val sidecar = track.takeIf { it.isLocalFile }?.let { localLyrics.sidecar(it.filePath) }
        sidecar != null &&
            sidecar.lastModified() > savedAt &&
            localLyrics.readSidecar(sidecar)?.let(parser::parseLrc).orEmpty().isNotEmpty()
    }

    private suspend fun own(track: Track): ResolvedLyrics? =
        userLyrics.lines(track.id)?.let { ResolvedLyrics(it, LyricsOrigin.USER) }

    private suspend fun cached(track: Track): ResolvedLyrics? {
        val cached = lyricsService.cachedLyrics(track.title, track.artist, track.duration) ?: return null
        val lines = cached.syncedLyrics?.let(parser::parseLrc).orEmpty()
            .ifEmpty { cached.plainLyrics?.let(parser::parsePlainText).orEmpty() }
        return ResolvedLyrics(lines, LyricsOrigin.ONLINE)
    }

    private fun local(track: Track): ResolvedLyrics? {
        if (!track.isLocalFile) return null
        localLyrics.sidecar(track.filePath)?.let { file ->
            val lines = localLyrics.readSidecar(file)?.let(parser::parseLrc).orEmpty()
            if (lines.isNotEmpty()) return ResolvedLyrics(lines, LyricsOrigin.LOCAL_FILE, file.absolutePath)
        }
        val embedded = localLyrics.embedded(track.filePath) ?: return null
        val lines = parser.parseLrc(embedded).ifEmpty { parser.parsePlainText(embedded) }
        return ResolvedLyrics(lines, LyricsOrigin.EMBEDDED).takeIf { lines.isNotEmpty() }
    }

    private suspend fun online(track: Track): ResolvedLyrics? {
        val result = lyricsService.fetchLyrics(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.duration,
        ) ?: return null
        return answered(track, result)
    }

    private suspend fun cachedAnswer(track: Track): ResolvedLyrics? =
        lyricsService.cachedLyrics(track.title, track.artist, track.duration)?.let { answered(track, it) }

    private suspend fun answered(track: Track, result: LyricsResult): ResolvedLyrics {
        val synced = result.syncedLyrics?.let(parser::parseLrc).orEmpty()
        val lines = synced.ifEmpty { result.plainLyrics?.let(parser::parsePlainText).orEmpty() }
        val savedPath = result.syncedLyrics
            ?.takeIf { synced.isNotEmpty() && savesLrcBeside(track) }
            ?.let { lyricsExport.writeIfAbsent(track, it) }
        return ResolvedLyrics(lines, LyricsOrigin.ONLINE, savedPath)
    }

    /** The setting covers only the `.lrc` Kitsu writes; one already beside the file, even untimed, is kept. */
    private suspend fun savesLrcBeside(track: Track): Boolean =
        track.isLocalFile && preferences.lyricsPreferences.first().saveLrcFiles

    /**
     * A stream or an opened document has no folder to look in or write to, and a cue track has no file
     * of its own: the `.lrc` beside an image, and the lyrics inside it, are the whole album's.
     */
    private val Track.isLocalFile: Boolean
        get() = filePath.isNotEmpty() && !filePath.contains("://") && ownsFile
}

enum class LyricsOrigin { USER, LOCAL_FILE, EMBEDDED, ONLINE }

/** [lrcPath] is the `.lrc` the lines were read from or saved to. An instrumental answer has no lines. */
data class ResolvedLyrics(val lines: List<LyricsLine>, val origin: LyricsOrigin, val lrcPath: String? = null)

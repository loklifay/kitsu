package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext

/** The user's own lyrics, read before any file, tag or LRCLIB text; [changes] names the track after every write. */
@Singleton
class UserLyrics @Inject constructor(
    private val dao: UserLyricsDao,
    private val parser: LyricsParserService,
    private val clock: WallClock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val _changes = MutableSharedFlow<UserLyricsChange>(extraBufferCapacity = CHANGE_BUFFER)
    val changes: SharedFlow<UserLyricsChange> = _changes.asSharedFlow()

    /** Null when the track has no version of its own; an empty version hides every other source. */
    suspend fun lines(trackId: Long): List<LyricsLine>? = read(stored(trackId))

    /** [lines] of a row already loaded. */
    fun read(stored: UserLyricsEntity?): List<LyricsLine>? =
        stored?.takeUnless { it.lyrics.isEmpty() && !it.timed }?.let(::linesOf)

    /** Whether saving [lines] gives [stored]. Stored times are rounded to hundredths. */
    fun holds(stored: UserLyricsEntity, lines: List<LyricsLine>): Boolean =
        store(lines) { text, timed -> text == stored.lyrics && timed == stored.timed } || linesOf(stored) == lines

    suspend fun stored(trackId: Long): UserLyricsEntity? = withContext(ioDispatcher) { dao.find(trackId) }

    suspend fun storedIn(trackIds: Collection<Long>): Map<Long, UserLyricsEntity> = withContext(ioDispatcher) {
        trackIds.distinct().chunked(SQL_BIND_CHUNK).flatMap { dao.findIn(it) }.associateBy { it.trackId }
    }

    /**
     * False when the track is not in the library.
     * Empty [lines] are stored as an empty timed version; an empty untimed row counts as none.
     */
    suspend fun save(trackId: Long, lines: List<LyricsLine>): Boolean {
        val saved = withContext(ioDispatcher) {
            store(lines) { text, timed -> dao.save(trackId, text, timed, clock.nowMs()) }
        }
        if (saved) _changes.emit(UserLyricsChange(trackId))
        return saved
    }

    /** [save] only while the track's own version is still [expected]. */
    suspend fun saveIfStill(trackId: Long, expected: UserLyricsEntity?, lines: List<LyricsLine>): Boolean {
        val saved = withContext(ioDispatcher) {
            store(lines) { text, timed -> dao.saveIf(trackId, expected, text, timed, clock.nowMs()) }
        }
        if (saved) _changes.emit(UserLyricsChange(trackId))
        return saved
    }

    /** [save] for a text that replaces the shown one; clears the lyrics offset. */
    suspend fun replace(trackId: Long, lines: List<LyricsLine>): Boolean {
        val saved = withContext(ioDispatcher) {
            store(lines) { text, timed -> dao.replace(trackId, text, timed, clock.nowMs()) }
        }
        if (saved) _changes.emit(UserLyricsChange(trackId, withOffset = true))
        return saved
    }

    private inline fun <T> store(lines: List<LyricsLine>, write: (text: String, timed: Boolean) -> T): T {
        val timed = lines.isEmpty() || lines.isTimed()
        return write(if (timed) parser.generateLrc(lines) else parser.editableText(lines), timed)
    }

    /** The user chose their version over what came after it: it counts as saved now. */
    suspend fun keep(trackId: Long) {
        withContext(ioDispatcher) { dao.touch(trackId, clock.nowMs()) }
    }

    /** Puts back exactly what [previous] held, or nothing when the track had no version of its own. */
    suspend fun restore(trackId: Long, previous: UserLyricsEntity?) {
        val restored = withContext(ioDispatcher) {
            if (previous == null) {
                dao.clear(trackId)
                true
            } else {
                dao.save(trackId, previous.lyrics, previous.timed, previous.savedAt)
            }
        }
        if (restored) _changes.emit(UserLyricsChange(trackId))
    }

    suspend fun clear(trackId: Long) {
        withContext(ioDispatcher) { dao.clear(trackId) }
        _changes.emit(UserLyricsChange(trackId))
    }

    /** Drops the track's version only while it still holds [lines]: one saved since stays. */
    suspend fun clearIfStill(trackId: Long, lines: List<LyricsLine>) {
        val cleared = withContext(ioDispatcher) {
            val stored = dao.find(trackId)?.takeIf { holds(it, lines) } ?: return@withContext 0
            dao.clearIf(trackId, stored.lyrics, stored.timed)
        }
        if (cleared > 0) _changes.emit(UserLyricsChange(trackId))
    }

    /** For rows a backup import wrote straight to the tables, once its transaction has committed. */
    suspend fun announce(restoredTrackIds: Collection<Long>) {
        restoredTrackIds.forEach { _changes.emit(UserLyricsChange(it, withOffset = true)) }
    }

    private fun linesOf(stored: UserLyricsEntity): List<LyricsLine> =
        if (stored.timed) parser.parseLrc(stored.lyrics) else parser.parseEditedText(stored.lyrics)

    private companion object {
        const val CHANGE_BUFFER = 8
    }
}

/** [withOffset]: the lyrics offset may have changed too. */
data class UserLyricsChange(val trackId: Long, val withOffset: Boolean = false)

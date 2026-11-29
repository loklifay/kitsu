package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.domain.service.carriedThrough
import dev.loklifay.kitsu.domain.service.isTimed
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a trim did to a track's lyrics: [previous] is the user's own version it replaced, if any. */
data class MovedLyrics(val trackId: Long, val previous: UserLyricsEntity?)

/** The synced lyrics a track resolved to before its file was trimmed, with the offset they were shown at. */
class LyricsBeforeTrim internal constructor(
    val trackId: Long,
    internal val lines: List<LyricsLine>,
    internal val offsetMs: Long,
)

/** Shifts synced lyrics known offline with the trimmed audio, as the user's own version; `.lrc` and the cache stay. */
@Singleton
class TrimmedLyrics @Inject constructor(
    private val trackDao: TrackDao,
    private val resolver: TrackLyricsResolver,
    private val userLyrics: UserLyrics,
    private val offsets: LyricsOffsetDao,
    @param:ApplicationScope private val scope: CoroutineScope,
) {

    /** Read before the file is rewritten: the cached online answer is looked up by the track's old duration. */
    suspend fun capture(trackId: Long): LyricsBeforeTrim? {
        val track = trackDao.getTrackById(trackId)?.toDomain() ?: return null
        val lines = resolver.resolveOffline(track)?.lines?.takeIf { it.isTimed() } ?: return null
        return LyricsBeforeTrim(trackId, lines, offsets.offsetOf(trackId) ?: 0L)
    }

    /** A trim that cut every line leaves an empty version of the user's, which hides the `.lrc` and the cache. */
    suspend fun follow(before: LyricsBeforeTrim, plan: TrimPlan): MovedLyrics? {
        val moved = before.lines.carriedThrough(before.offsetMs) { ms ->
            plan.mapPosition(ms * MICROS_PER_MILLI)?.div(MICROS_PER_MILLI)
        }
        if (moved == before.lines) return null
        val previous = userLyrics.stored(before.trackId)
        userLyrics.save(before.trackId, moved)
        return MovedLyrics(before.trackId, previous)
    }

    /** Outlives the trim screen, which closes as the toast offering this appears. */
    fun undo(moved: MovedLyrics) {
        scope.launch { userLyrics.restore(moved.trackId, moved.previous) }
    }

    private companion object {
        const val MICROS_PER_MILLI = 1_000L
    }
}

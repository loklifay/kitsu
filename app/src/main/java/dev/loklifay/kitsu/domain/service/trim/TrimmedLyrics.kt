package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.service.LyricsLine
import dev.loklifay.kitsu.domain.service.LyricsOrigin
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.domain.service.carriedThrough
import dev.loklifay.kitsu.domain.service.isTimed
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a trim did to a track's lyrics: [previous] is the user's own version it replaced, if any. */
data class MovedLyrics(val trackId: Long, val previous: UserLyricsEntity?)

/**
 * Lyrics a track resolved to before a trim, with their offset.
 * [own] is the user's version at that moment; [cached] marks lines from the LRCLIB cache.
 */
class LyricsBeforeTrim internal constructor(
    val trackId: Long,
    internal val lines: List<LyricsLine>,
    internal val offsetMs: Long,
    internal val own: UserLyricsEntity?,
    internal val cached: Boolean,
)

/**
 * Shifts synced lyrics with the trimmed audio and stores them as the user's own version.
 * Untimed lyrics are stored only from the cache: the trimmed file still has any other.
 */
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
        val own = userLyrics.stored(trackId)
        val resolved = resolver.resolveOffline(track) ?: return null
        val cached = resolved.origin == LyricsOrigin.ONLINE
        if (!resolved.lines.isTimed() && (!cached || resolved.lines.isEmpty())) return null
        return LyricsBeforeTrim(
            trackId = trackId,
            lines = resolved.lines,
            offsetMs = offsets.offsetOf(trackId) ?: 0L,
            own = own,
            cached = cached,
        )
    }

    /**
     * Cached lines are stored even when no time moved, as the cache is keyed by duration.
     * An empty version hides the `.lrc` and the cache. A version saved or cleared after [capture] stays.
     */
    suspend fun follow(before: LyricsBeforeTrim, plan: TrimPlan): MovedLyrics? {
        val moved = if (before.lines.isTimed()) {
            before.lines.carriedThrough(before.offsetMs) { ms ->
                plan.mapPosition(ms * MICROS_PER_MILLI)?.div(MICROS_PER_MILLI)
            }
        } else {
            before.lines
        }
        if (moved == before.lines && !before.cached) return null
        if (!userLyrics.saveIfStill(before.trackId, before.own, moved)) {
            KitsuLog.w(TAG, "The lyrics of track ${before.trackId} changed during its trim and were not shifted")
            return null
        }
        return MovedLyrics(before.trackId, before.own)
    }

    /** Outlives the trim screen, which closes as the toast offering this appears. */
    fun undo(moved: MovedLyrics) {
        scope.launch { userLyrics.restore(moved.trackId, moved.previous) }
    }

    private companion object {
        const val TAG = "TrimmedLyrics"
        const val MICROS_PER_MILLI = 1_000L
    }
}

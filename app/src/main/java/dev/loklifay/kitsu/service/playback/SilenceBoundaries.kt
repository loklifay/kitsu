package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.SilenceDetectorService
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.util.DecodeSpan
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * Silence at the edges of the tracks around playback: read from `track_silence`, else found by
 * [SilenceDetectorService], and held per threshold. Touched from the service's main-thread scope only.
 */
@ServiceScoped
class SilenceBoundaries @Inject constructor(
    private val trackDao: TrackDao,
    private val trackSilenceDao: TrackSilenceDao,
    private val silenceDetectorService: SilenceDetectorService,
    userPreferencesRepository: UserPreferencesRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
) {

    val settings: StateFlow<SilenceSkipSettings> = userPreferencesRepository.playbackPreferences
        .map(SilenceSkipSettings::of)
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, SilenceSkipSettings.OFF)

    /** A key mapped to null is a track looked up and found to need an analysis. */
    private val known = HashMap<Long, SilenceTrim?>()
    private var knownThresholdDb: Int? = null
    private val analyses = HashMap<Long, Deferred<SilenceTrim>>()

    fun trimOf(trackId: Long): SilenceTrim? {
        forgetOtherThresholds()
        return known[trackId]
    }

    /** Where [item] should start playing: past its leading silence, when that is being skipped and known. */
    fun contentStartMs(item: MediaItem): Long = if (settings.value.mode.trimsStart) soundStartMs(item) else 0L

    /** Where [item]'s sound starts, as far as is known, whether or not skip-silence is on. */
    fun soundStartMs(item: MediaItem): Long = item.libraryTrackId()?.let(::trimOf)?.contentStartMs ?: 0L

    /** The silence between [outgoing]'s last sound and [incoming]'s first, once both have been measured. */
    fun gapMs(outgoing: MediaItem, incoming: MediaItem): Long? {
        val trailing = outgoing.libraryTrackId()?.let(::trimOf)?.edgeSilence?.trailingMs ?: return null
        val leading = incoming.libraryTrackId()?.let(::trimOf)?.edgeSilence?.leadingMs ?: return null
        return trailing + leading
    }

    /** Reads what the database holds for the tracks not looked up yet at the current threshold. */
    suspend fun load(trackIds: Collection<Long>) {
        forgetOtherThresholds()
        val thresholdDb = settings.value.thresholdDb
        val missing = trackIds.filterNot(known::containsKey).distinct()
        if (missing.isEmpty()) return
        val stored = withContext(ioDispatcher) {
            missing.chunked(SQL_BIND_CHUNK).flatMap { trackSilenceDao.getWithDurations(it) }
        }.associateBy { it.silence.trackId }
        forgetOtherThresholds()
        if (knownThresholdDb != thresholdDb) return
        missing.forEach { trackId ->
            known[trackId] = stored[trackId]
                ?.takeUnless { SilenceTrim.needsAnalysis(it.silence, it.durationMs, thresholdDb) }
                ?.let { SilenceTrim.of(it.silence, it.durationMs) }
        }
    }

    /**
     * The trim of [trackId], analysing the file when nothing valid is stored. A track has one analysis
     * at a time, and only the caller that started it hears [onContentStart], ahead of the tail.
     */
    suspend fun resolve(trackId: Long, onContentStart: (Long) -> Unit = {}): SilenceTrim {
        trimOf(trackId)?.let { return it }
        val thresholdDb = settings.value.thresholdDb
        return analyses.getOrPut(trackId) {
            // The analysis records what it found itself: whoever started it may have been cancelled by a skip.
            scope.async {
                val trim = find(trackId, thresholdDb, onContentStart)
                forgetOtherThresholds()
                if (knownThresholdDb == thresholdDb) known[trackId] = trim
                if (analyses[trackId] === coroutineContext.job) analyses.remove(trackId)
                trim
            }
        }.await()
    }

    /** The file of [trackId] was rewritten: what was found in the old audio no longer applies. */
    fun forget(trackId: Long) {
        known.remove(trackId)
        analyses.remove(trackId)?.cancel()
    }

    fun retainAnalyses(trackIds: Set<Long>) {
        val abandoned = analyses.keys - trackIds
        abandoned.forEach { analyses.remove(it)?.cancel() }
    }

    private suspend fun find(trackId: Long, thresholdDb: Int, onContentStart: (Long) -> Unit): SilenceTrim {
        val track = withContext(ioDispatcher) { trackDao.getTrackById(trackId) } ?: return SilenceTrim.NONE
        val stored = withContext(ioDispatcher) { trackSilenceDao.getByTrackId(trackId) }
        val silence = if (SilenceTrim.needsAnalysis(stored, track.duration, thresholdDb)) {
            silenceDetectorService.analyzeAndSave(
                trackId,
                track.filePath,
                thresholdDb,
                DecodeSpan.of(track.cue),
            ) { silenceStartMs ->
                SilenceTrim.contentStartOf(silenceStartMs)?.let(onContentStart)
            }
        } else {
            stored
        }
        return silence?.let { SilenceTrim.of(it, track.duration) } ?: SilenceTrim.NONE
    }

    private fun forgetOtherThresholds() {
        val thresholdDb = settings.value.thresholdDb
        if (knownThresholdDb == thresholdDb) return
        knownThresholdDb = thresholdDb
        known.clear()
        analyses.values.forEach { it.cancel() }
        analyses.clear()
    }
}

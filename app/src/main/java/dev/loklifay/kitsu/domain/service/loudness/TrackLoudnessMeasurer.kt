package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.data.local.dao.LoudnessCandidate
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Measures one track and stores the result; the library pass and the file-info sheet both come here. */
@Singleton
class TrackLoudnessMeasurer @Inject constructor(
    private val loudnessDao: TrackLoudnessDao,
    private val replayGainState: ReplayGainState,
    private val analyzer: LoudnessAnalyzer,
    private val fileMutations: FileMutations,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _measuring = MutableStateFlow<Set<Long>>(emptySet())

    val measuring: StateFlow<Set<Long>> = _measuring.asStateFlow()

    /**
     * For the library pass: tags are read either way, and with tags trusted first a file carrying a gain is skipped.
     */
    suspend fun measurePending(candidate: LoudnessCandidate, source: LoudnessSource): Boolean {
        val tags = withContext(Dispatchers.IO) { replayGainState.tags(candidate.trackId) } ?: return false
        return (tags.isEmpty || source == LoudnessSource.MEASUREMENT) && measure(candidate)
    }

    /** Runs in the application scope: the sheet that asked may close long before the decode ends. */
    fun remeasure(trackId: Long) {
        if (trackId in _measuring.value) return
        _measuring.update { it + trackId }
        scope.launch {
            try {
                loudnessDao.candidate(trackId)?.let { measure(it) }
            } finally {
                _measuring.update { it - trackId }
            }
        }
    }

    /**
     * An undecodable file is stored as measured to nothing, like the waveform cache's `.fail`, until it changes.
     * [candidate] may predate a move: the result is stored only while the row names the same file, span and version.
     */
    // MediaCodec throws unchecked exceptions of several kinds on a malformed file.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun measure(candidate: LoudnessCandidate): Boolean {
        val current = loudnessDao.candidate(candidate.trackId) ?: return false
        val file = File(current.filePath)
        if (!file.isFile) return false
        val version = FileVersion.of(file)
        val measurement = try {
            analyzer.measure(current.filePath, current.span)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Loudness not measured: ${current.filePath}", e, category = ErrorCategory.SCANNER)
            null
        }
        val lufs = measurement?.integratedLufs
        val saved = fileMutations.of(file) {
            val unchanged = loudnessDao.candidate(current.trackId) == current &&
                file.isFile &&
                FileVersion.of(file) == version
            if (unchanged) {
                loudnessDao.save(
                    trackId = current.trackId,
                    dateModified = current.dateModified,
                    filePath = current.filePath,
                    integratedLufs = lufs,
                    peak = measurement?.peak,
                    histogram = measurement?.histogram?.takeIf { lufs != null }?.encode(),
                )
            }
            unchanged
        }
        if (!saved) return false
        replayGainState.onMeasured()
        return lufs != null
    }

    private companion object {
        const val TAG = "LoudnessMeasurer"
    }
}

package dev.loklifay.kitsu.domain.service.loudness

import dev.loklifay.kitsu.data.local.dao.LoudnessCandidate
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.service.DecodeAdmission
import dev.loklifay.kitsu.domain.service.DecodeAdmission.Priority
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Measures one track and stores the result; the library pass and the file-info sheet both come here.
 * Requests for the same row and file version share one decode, which is cancelled once nobody waits for it.
 */
@Singleton
class TrackLoudnessMeasurer @Inject constructor(
    private val loudnessDao: TrackLoudnessDao,
    private val replayGainState: ReplayGainState,
    private val analyzer: LoudnessAnalyzer,
    private val fileMutations: FileMutations,
    private val admission: DecodeAdmission,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val _measuring = MutableStateFlow<Set<Long>>(emptySet())

    val measuring: StateFlow<Set<Long>> = _measuring.asStateFlow()

    private val marks = HashMap<Long, Int>()
    private val flights = HashMap<FlightKey, Flight>()

    /**
     * For the library pass: tags are read either way, and with tags trusted first a file carrying a gain is skipped.
     */
    suspend fun measurePending(candidate: LoudnessCandidate, source: LoudnessSource): Boolean {
        val tags = withContext(Dispatchers.IO) { replayGainState.tags(candidate.trackId) } ?: return false
        return (tags.isEmpty || source == LoudnessSource.MEASUREMENT) && measure(candidate.trackId, Priority.BACKGROUND)
    }

    /** Runs in the application scope: the sheet that asked may close long before the decode ends. */
    fun remeasure(trackId: Long) {
        mark(trackId)
        scope.launch {
            try {
                measure(trackId, Priority.USER)
            } finally {
                unmark(trackId)
            }
        }
    }

    /** The track is reread by id first, so a candidate listed before a move is measured at its new path. */
    private suspend fun measure(trackId: Long, priority: Priority): Boolean {
        val current = loudnessDao.candidate(trackId) ?: return false
        val file = File(current.filePath)
        if (!file.isFile) return false
        val key = FlightKey(current, FileVersion.of(file))
        val flight = synchronized(flights) {
            flights.getOrPut(key) {
                Flight(scope.async(start = CoroutineStart.LAZY) { marked(trackId) { measureAndSave(key, priority) } })
            }.also { it.users++ }
        }
        flight.result.start()
        try {
            return flight.result.await()
        } finally {
            synchronized(flights) {
                if (--flight.users == 0) {
                    flights.remove(key, flight)
                    flight.result.cancel()
                }
            }
        }
    }

    /**
     * An undecodable file is stored as measured to nothing, like the waveform cache's `.fail`, until it changes.
     * The result is stored only while the row still names the same file, span and version.
     */
    // MediaCodec throws unchecked exceptions of several kinds on a malformed file.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun measureAndSave(key: FlightKey, priority: Priority): Boolean {
        val current = key.row
        val file = File(current.filePath)
        val measurement = try {
            admission.withSlot(priority) { analyzer.measure(current.filePath, current.span) }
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
                FileVersion.of(file) == key.version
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

    private suspend fun <T> marked(trackId: Long, block: suspend () -> T): T {
        mark(trackId)
        try {
            return block()
        } finally {
            unmark(trackId)
        }
    }

    private fun mark(trackId: Long) = synchronized(marks) {
        marks[trackId] = (marks[trackId] ?: 0) + 1
        _measuring.value = marks.keys.toSet()
    }

    private fun unmark(trackId: Long) = synchronized(marks) {
        val left = (marks[trackId] ?: 0) - 1
        if (left > 0) marks[trackId] = left else marks.remove(trackId)
        _measuring.value = marks.keys.toSet()
    }

    private data class FlightKey(val row: LoudnessCandidate, val version: FileVersion)

    private class Flight(val result: Deferred<Boolean>) {
        var users = 0
    }

    private companion object {
        const val TAG = "LoudnessMeasurer"
    }
}

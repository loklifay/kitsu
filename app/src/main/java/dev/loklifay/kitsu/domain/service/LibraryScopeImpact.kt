package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.data.scanner.cue.CueSheetIndex
import dev.loklifay.kitsu.data.scanner.cue.cuts
import dev.loklifay.kitsu.data.scanner.toScanRequest
import javax.inject.Inject

/** Finds the tracks a change of the library's scope removes, by the rules of the next scan. */
class LibraryScopeImpact @Inject constructor(private val trackDao: TrackDao) {

    suspend fun leaving(current: ScannerPreferences, next: ScannerPreferences): Set<Long> {
        val request = next.toScanRequest()
        val outsideDuration = trackDao.getIdsOutsideDurationRange(request.minDurationMs, request.maxDurationMs).toSet()
        val leaving = tracksLeaving(trackDao.getAllTrackPaths(), next, outsideDuration)
        if (next.readCueSheets == current.readCueSheets) return leaving
        return leaving + cueRowsReplaced(next.readCueSheets)
    }

    /** Every sheet track when sheets stop being read; every image a sheet would cut when they start. */
    private suspend fun cueRowsReplaced(enabled: Boolean): List<Long> {
        if (!enabled) return trackDao.getCueTrackIds()
        val sheets = CueSheetIndex()
        return trackDao.getWholeFileLengths()
            .filter { sheets.bindingFor(it.filePath)?.cuts(it.durationMs) == true }
            .map { it.id }
    }
}

/** [outsideDuration] holds the rows the duration filter of [next] drops. */
internal fun tracksLeaving(
    library: List<TrackPath>,
    next: ScannerPreferences,
    outsideDuration: Set<Long> = emptySet(),
): Set<Long> {
    val scope = next.toScanRequest().scope
    return library.filter { it.id in outsideDuration || !scope.admitsFile(it.filePath) }.mapTo(HashSet()) { it.id }
}

package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** List queries do not read `track_stats` (a resume point would re-run them all), so counts are asked for here. */
@HiltViewModel
class TrackStatsViewModel @Inject constructor(
    private val trackStatsDao: TrackStatsDao,
    private val playbackHistoryDao: PlaybackHistoryDao,
) : ViewModel() {

    fun playCount(trackId: Long): Flow<Int> = trackStatsDao.observeByTrackId(trackId).map { it?.playCount ?: 0 }

    /** Null for a track that was never played. */
    fun lastPlayedAt(trackId: Long): Flow<Long?> =
        trackStatsDao.observeByTrackId(trackId).map { it?.lastPlayedAt?.takeIf { time -> time > 0 } }

    /** Summed from the history; the counters do not hold durations. */
    fun listeningTime(trackId: Long): Flow<Long> = playbackHistoryDao.observeListeningTime(trackId)
}

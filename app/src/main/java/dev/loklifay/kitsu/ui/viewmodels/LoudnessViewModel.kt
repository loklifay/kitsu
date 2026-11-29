package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LoudnessCoverage
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.scanner.LoudnessAnalysisWorker
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.TrackGainInfo
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.loudness.LoudnessTagWorker
import dev.loklifay.kitsu.domain.service.loudness.TrackLoudnessMeasurer
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Kitsu's own loudness measurement: the library pass, how much of the library it covers, and one track's gain. */
@HiltViewModel
class LoudnessViewModel @Inject constructor(
    loudnessDao: TrackLoudnessDao,
    preferences: UserPreferencesRepository,
    passProgress: LibraryPassProgress,
    private val replayGainState: ReplayGainState,
    private val measurer: TrackLoudnessMeasurer,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    val pass: StateFlow<LibraryPassProgress.State> = passProgress.state(LibraryPassProgress.Kind.LOUDNESS)

    val source: StateFlow<LoudnessSource> = preferences.playbackPreferences
        .map { it.loudnessSource }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LoudnessSource.TAGS)

    @OptIn(ExperimentalCoroutinesApi::class)
    val coverage: StateFlow<LoudnessCoverage> = source
        .flatMapLatest { loudnessDao.observeCoverage(includeTagged = it == LoudnessSource.MEASUREMENT) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LoudnessCoverage())

    /** Writing the measurement into the files' tags, which `LoudnessTagWritingHost` starts. */
    val tagWrite: StateFlow<LibraryPassProgress.State> = passProgress.state(LoudnessTagWorker.KIND)

    /** How many tracks a finished tag write wrote. */
    val completedTagWrites: Flow<Int> = passProgress.completions
        .filter { it.kind == LoudnessTagWorker.KIND }
        .map { it.found }

    /** How many tracks a finished pass measured. */
    val completedPasses: Flow<Int> = passProgress.completions
        .filter { it.kind == LibraryPassProgress.Kind.LOUDNESS }
        .map { it.found }

    fun stopTagWrite() = LoudnessTagWorker.cancel(appContext)

    fun togglePass() {
        if (pass.value.running) {
            LoudnessAnalysisWorker.cancel(appContext)
        } else {
            LoudnessAnalysisWorker.enqueue(appContext)
        }
    }

    /** Re-read after every stored measurement; reading may open the file for its tags, once per version. */
    fun gain(trackId: Long): Flow<TrackGainInfo?> = replayGainState.revision
        .map { replayGainState.describe(trackId) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    fun isMeasuring(trackId: Long): Flow<Boolean> = measurer.measuring.map { trackId in it }.distinctUntilChanged()

    fun remeasure(trackId: Long) = measurer.remeasure(trackId)
}

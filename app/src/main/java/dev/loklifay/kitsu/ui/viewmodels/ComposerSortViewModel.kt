package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.search.toSearchGlob
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.composersOf
import dev.loklifay.kitsu.domain.model.ownsFile
import dev.loklifay.kitsu.domain.repository.TrackRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** What setting one composer's sort tag needs: the tracks it goes into, its value now, the values in use. */
@HiltViewModel
class ComposerSortViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val trackDao: TrackDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    suspend fun currentSort(composer: String): String? =
        trackRepository.getComposersWithCount().first().firstOrNull { composer in it.spellings }?.sortName

    /**
     * The tracks whose tag names [composer] alone, in any spelling; COMPOSERSORT sorts a whole tag,
     * so a "Bach; Gounod" track cannot take Bach's. A cue track's sheet has no line for it.
     */
    suspend fun tracksToTag(composer: String): List<Track> = trackRepository.getTracksByComposer(composer).first()
        .filter { it.ownsFile && composersOf(it.extended.composer).size == 1 }

    /** Sort names composers already carry, starting like [typed], most used first; all of them while empty. */
    suspend fun suggestions(typed: String): List<String> {
        val glob = typed.trim().takeIf { it.isNotEmpty() }?.let { it.toSearchGlob() + "*" } ?: "*"
        return withContext(ioDispatcher) { trackDao.suggestComposerSorts(glob, SUGGESTION_LIMIT) }
            .filter { it != typed.trim() }
    }

    private companion object {
        const val SUGGESTION_LIMIT = 6
    }
}

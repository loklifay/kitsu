package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The extended tags and MusicBrainz ids of a single track, read from the library by id;
 * the track the player passes on is rebuilt from the session and carries neither.
 */
@HiltViewModel
class TrackTagsViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
) : ViewModel() {

    fun extendedTags(trackId: Long): Flow<ExtendedTags> =
        trackDao.getById(trackId).map { it?.extendedTags ?: ExtendedTags() }.distinctUntilChanged()

    fun musicBrainz(trackId: Long): Flow<MusicBrainzIds> =
        musicBrainzDao.observe(trackId).map { it?.toDomain() ?: MusicBrainzIds() }.distinctUntilChanged()
}

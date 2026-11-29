package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.ui.navigation.GenreDetailRoute
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class GenreDetailViewModel @Inject constructor(savedStateHandle: SavedStateHandle, trackOrders: TrackOrderRepository) :
    ViewModel() {

    val genre: String = savedStateHandle.toRoute<GenreDetailRoute>().genre

    /** A genre exists only through its tracks: none left means a retag or a rescan took it away. */
    val order: StateFlow<Loaded<TrackOrder>> = trackOrders.observeGenre(genre)
        .map { if (it.size == 0) Loaded.Missing else Loaded.Present(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), Loaded.Loading)

    val pages: Flow<PagingData<TrackEntry>> = order.mapNotNull { it.valueOrNull }.paged(trackOrders::rows)

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

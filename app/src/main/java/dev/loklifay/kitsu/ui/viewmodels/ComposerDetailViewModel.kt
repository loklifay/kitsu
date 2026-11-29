package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.ui.navigation.ComposerDetailRoute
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
class ComposerDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    trackRepository: TrackRepository,
    trackOrders: TrackOrderRepository,
) : ViewModel() {

    private val requested: String = savedStateHandle.toRoute<ComposerDetailRoute>().composer

    /** Opened by one spelling ("J. S. Bach"), the screen is named the way the composers tab shows it. */
    val composer: StateFlow<String> = trackRepository.getComposersWithCount()
        .map { composers -> composers.firstOrNull { requested in it.spellings }?.name ?: requested }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), requested)

    /**
     * A composer exists only through the tracks that name them, like a genre.
     * Their works head the runs of their movements and are read with the order, not from the rows.
     */
    val order: StateFlow<Loaded<TrackOrder>> = trackOrders.observeComposer(requested)
        .map { if (it.size == 0) Loaded.Missing else Loaded.Present(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), Loaded.Loading)

    val pages: Flow<PagingData<TrackEntry>> = order.mapNotNull { it.valueOrNull }.paged(trackOrders::rows)

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

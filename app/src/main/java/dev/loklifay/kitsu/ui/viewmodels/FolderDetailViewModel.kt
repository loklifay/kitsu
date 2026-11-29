package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import androidx.paging.PagingData
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.Folder
import dev.loklifay.kitsu.domain.model.FolderNode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.ui.navigation.FolderDetailRoute
import dev.loklifay.kitsu.ui.paging.TrackEntry
import dev.loklifay.kitsu.ui.paging.paged
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

/** One folder of the tree: where it sits, what is below it, and its own tracks. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FolderDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val folderRepository: FolderRepository,
    private val trackOrders: TrackOrderRepository,
    preferences: UserPreferencesRepository,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<FolderDetailRoute>()
    private val folderId = route.folderId

    val folder: StateFlow<Loaded<Folder>> = folderRepository.getById(folderId).asLoaded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), Loaded.Loading)

    /** The branch's totals and covers; null for a folder the tree does not show. */
    val node: StateFlow<FolderNode?> = folderRepository.observeNode(folderId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    /** The subfolders, in the folders tab's order. */
    val children: StateFlow<List<FolderNode>> = folderRepository.observeChildren(folderId)
        .combine(
            preferences.preferenceFlow(PreferenceKeys.LIBRARY_SORT_FOLDERS, "")
                .map { LibrarySort.decode(it, LibrarySort(FolderSortMode.NAME, FolderSortMode.NAME.natural)) },
        ) { children, sort -> children.sortedByFolderSort(sort) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    /** The way down from the root, this folder excluded; follows a rename or a move. */
    val ancestors: StateFlow<List<Folder>> = folder
        .map { it.valueOrNull?.path }
        .distinctUntilChanged()
        .mapLatest { folderRepository.ancestors(folderId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    /** The folder's own tracks; null until read. */
    val order: StateFlow<TrackOrder?> = trackOrders.observeFolder(folderId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    val pages: Flow<PagingData<TrackEntry>> = order.filterNotNull().paged(trackOrders::rows)

    suspend fun trackIdsUnder(): LongArray = folderRepository.trackIdsUnder(folderId)

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}

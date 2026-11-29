package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.scanner.ArtistImageFetchWorker
import dev.loklifay.kitsu.data.scanner.ArtworkFetchWorker
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.service.ArtworkReset
import dev.loklifay.kitsu.domain.service.ExtendedTagsSync
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.domain.service.MediaScannerService
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The one-off library jobs the settings screen starts: rescanning, and fetching missing artwork. */
@HiltViewModel
class LibraryMaintenanceViewModel @Inject constructor(
    private val mediaScannerService: MediaScannerService,
    private val libraryFetchProgress: LibraryPassProgress,
    private val extendedTagsSync: ExtendedTagsSync,
    private val artworkReset: ArtworkReset,
    @param:ApplicationContext private val appContext: Context,
) : ViewModel() {

    val scanProgress: StateFlow<ScanProgress> = mediaScannerService.scanProgress

    /** Progress of the library-wide album cover download (see [ArtworkFetchWorker]). */
    val artworkFetchState: StateFlow<LibraryPassProgress.State> =
        libraryFetchProgress.state(LibraryPassProgress.Kind.ALBUMS)

    /** Progress of the background read of extended tags (see [ExtendedTagsSync]). */
    val extendedTagsState: StateFlow<LibraryPassProgress.State> =
        libraryFetchProgress.state(LibraryPassProgress.Kind.EXTENDED_TAGS)

    fun readExtendedTagsAgain() {
        viewModelScope.launch { extendedTagsSync.readAgain() }
    }

    /** Progress of the library-wide artist photo download (see [ArtistImageFetchWorker]). */
    val artistImageFetchState: StateFlow<LibraryPassProgress.State> =
        libraryFetchProgress.state(LibraryPassProgress.Kind.ARTISTS)

    fun toggleArtworkFetch() {
        if (artworkFetchState.value.running) {
            ArtworkFetchWorker.cancel(appContext)
        } else {
            ArtworkFetchWorker.enqueue(appContext)
        }
    }

    fun toggleArtistImageFetch() {
        if (artistImageFetchState.value.running) {
            ArtistImageFetchWorker.cancel(appContext)
        } else {
            ArtistImageFetchWorker.enqueue(appContext)
        }
    }

    fun forceRescanLibrary() = MediaScanWorker.enqueueUserScan(appContext, forceUpdateMetadata = true)

    fun resetAndRefreshArtwork() {
        artworkReset.start()
    }
}

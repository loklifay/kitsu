package dev.loklifay.kitsu.domain.service.replace

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.service.MediaScannerService
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/** Settles the rewrites a previous process left unfinished, then rereads the files, whose rows assumed they finish. */
@Singleton
class InterruptedWrites @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fileReplacer: FileReplacer,
    private val mediaScannerService: MediaScannerService,
    private val preferences: UserPreferencesRepository,
) {
    /** Damaged files whose restore waits for the user's consent; the UI asks for it. */
    val awaitingConsent: StateFlow<List<Uri>> get() = fileReplacer.refusedRestores

    suspend fun settle() {
        val paths = fileReplacer.recover().ifEmpty { return }
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        val request = preferences.scannerPreferences.first().toScanRequest(forceUpdateMetadata = true)
        for (path in paths) {
            if (path.endsWith(CUE_SUFFIX, ignoreCase = true)) {
                mediaScannerService.scanCueSheet(path, request)
            } else {
                mediaScannerService.scanSingleFile(path, request)
            }
        }
    }

    private companion object {
        const val CUE_SUFFIX = ".cue"
    }
}

package dev.loklifay.kitsu.data.scanner

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.MediaAccess
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/** Background scan modes: on a MediaStore change and every few hours. Follows the setting and the media access. */
@Singleton
class AutoScanSchedule @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val mediaAccess: MediaAccess,
    private val contentObserver: MediaContentObserver,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    /** Bumped when the work is cancelled externally, which re-applies the schedule. */
    private val applied = MutableStateFlow(0)

    fun start() {
        combine(mediaAccess.granted, preferences.scannerPreferences, applied) { granted, prefs, generation ->
            (if (granted) prefs.effectiveAutoScanModes else emptySet()) to generation
        }
            .distinctUntilChanged()
            .onEach { (modes, _) ->
                // The shared observer is debounced (5 s) and enqueues a WorkManager rescan.
                if ("on_change" in modes) contentObserver.register() else contentObserver.unregister()
                if ("periodic" in modes) schedulePeriodic() else cancelPeriodic()
            }
            .launchIn(scope)
    }

    /** Re-applies the schedule after all WorkManager work was cancelled, as a full reset does. */
    fun reapply() = applied.update { it + 1 }

    private fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<MediaScanWorker>(PERIODIC_SCAN_HOURS, TimeUnit.HOURS)
            .addTag(Constants.PERIODIC_SCAN_WORKER_TAG)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(Constants.PERIODIC_SCAN_WORKER_TAG, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(Constants.PERIODIC_SCAN_WORKER_TAG)
    }

    private companion object {
        const val PERIODIC_SCAN_HOURS = 6L
    }
}

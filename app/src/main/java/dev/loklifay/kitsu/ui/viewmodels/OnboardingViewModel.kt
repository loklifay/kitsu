package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.MediaAccess
import dev.loklifay.kitsu.util.isGranted
import dev.loklifay.kitsu.util.mediaReadPermission
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where the first-run setup stands on this install; [key] is stored, so never rename it. */
enum class OnboardingState(val key: String) {
    /** Decided to show and not finished yet: it opens on every launch until it is. */
    PENDING("pending"),

    /** Skipped: Home offers to open it again until the offer is dismissed. */
    SKIPPED("skipped"),
    DONE("done"),
    ;

    companion object {
        /** Null is an install that has not decided yet. */
        fun fromKey(key: String?): OnboardingState? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The first decision, made once and stored: the setup opens only on a new install with no library yet.
 * An update of an older build or a restored library skips it.
 */
fun decideOnboarding(stored: OnboardingState?, freshInstall: Boolean, libraryEmpty: Boolean): OnboardingState =
    stored ?: if (freshInstall && libraryEmpty) OnboardingState.PENDING else OnboardingState.DONE

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val trackDao: TrackDao,
    private val mediaAccess: MediaAccess,
) : ViewModel() {

    /** Null until the stored answer is read. */
    val state: StateFlow<OnboardingState?> = preferences.preferenceFlow(PreferenceKeys.ONBOARDING_STATE, "")
        .map { OnboardingState.fromKey(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    init {
        viewModelScope.launch {
            val stored = OnboardingState.fromKey(preferences.readPreference(PreferenceKeys.ONBOARDING_STATE, ""))
            if (stored != null) return@launch
            val decided = decideOnboarding(
                stored = null,
                freshInstall = isFreshInstall(),
                libraryEmpty = trackDao.getTrackCount().first() == 0,
            )
            set(decided)
        }
    }

    /** Finished: whatever the steps chose is already stored; a library that may be read gets its first scan. */
    fun finish() {
        set(OnboardingState.DONE)
        if (context.isGranted(mediaReadPermission)) MediaScanWorker.enqueueUserScan(context)
    }

    fun skip() = set(OnboardingState.SKIPPED)

    fun reopen() = set(OnboardingState.PENDING)

    fun dismissPrompt() = set(OnboardingState.DONE)

    /** Access granted from anywhere (the setup, a list, the system settings) starts the scan it waited for. */
    fun onMediaAccessGranted() {
        mediaAccess.recheck()
        MediaScanWorker.enqueueUserScan(context)
    }

    private fun set(state: OnboardingState) {
        viewModelScope.launch { preferences.updatePreference(PreferenceKeys.ONBOARDING_STATE, state.key) }
    }

    /** Installed and never updated since: an update keeps the first install time and moves the other. */
    private fun isFreshInstall(): Boolean = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    } catch (e: PackageManager.NameNotFoundException) {
        KitsuLog.w(TAG, "Own package not found", e)
        false
    }

    private companion object {
        const val TAG = "Onboarding"
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

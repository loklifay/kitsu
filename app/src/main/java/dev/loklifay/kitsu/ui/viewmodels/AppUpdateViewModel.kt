package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.update.AppUpdates
import dev.loklifay.kitsu.domain.service.update.UpdateCheck
import dev.loklifay.kitsu.domain.service.update.UpdateEvent
import dev.loklifay.kitsu.domain.service.update.UpdateState
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val appUpdates: AppUpdates,
    private val preferences: UserPreferencesRepository,
) : ViewModel() {

    val isSupported: Boolean = appUpdates.isSupported
    val state: StateFlow<UpdateState> = appUpdates.state
    val events: Flow<UpdateEvent> = appUpdates.events

    val autoCheck: StateFlow<Boolean> = preferences.preferenceFlow(PreferenceKeys.UPDATE_AUTO_CHECK, true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val lastCheckMs: StateFlow<Long?> = preferences.preferenceFlow(PreferenceKeys.UPDATE_LAST_CHECK, 0L)
        .map { stored -> stored.takeIf { it > 0 } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    fun setAutoCheck(enabled: Boolean) {
        viewModelScope.launch {
            preferences.updatePreference(PreferenceKeys.UPDATE_AUTO_CHECK, enabled)
            if (enabled) appUpdates.checkIfDue()
        }
    }

    fun check(onResult: (UpdateCheck) -> Unit) {
        if (state.value.checking) return
        viewModelScope.launch { onResult(appUpdates.check()) }
    }

    fun download() = appUpdates.download()

    fun cancelDownload() = appUpdates.cancelDownload()

    fun install() = appUpdates.install()

    fun dismiss() = appUpdates.dismiss()

    private companion object {
        const val STOP_TIMEOUT_MS = 5000L
    }
}

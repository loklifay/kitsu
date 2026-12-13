package dev.loklifay.kitsu.ui.viewmodels

import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.service.AppIconManager
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The appearance settings that act on something instead of storing a value. */
@HiltViewModel
class AppearanceSettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val appIconManager: AppIconManager,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    fun getCurrentAppIcon(): AppIconManager.AppIcon = appIconManager.getCurrentIcon()

    /** The application switches the launcher alias to follow the stored icon, as it does after an import. */
    fun setAppIcon(icon: AppIconManager.AppIcon) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.APP_ICON, icon.name.lowercase())
        }
    }

    /** The application pushes the stored value to the widgets, as it does after an import. */
    fun setWidgetTransparency(percent: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.WIDGET_TRANSPARENCY, percent)
        }
    }

    /** The application redraws the widgets in the stored look, as it does after an import or a reset. */
    fun setWidgetTheme(key: String) = setWidgetLook(PreferenceKeys.WIDGET_THEME, key)

    fun setWidgetColorSource(key: String) = setWidgetLook(PreferenceKeys.WIDGET_COLOR_SOURCE, key)

    private fun setWidgetLook(key: Preferences.Key<String>, value: String) {
        viewModelScope.launch { preferencesRepository.updatePreference(key, value) }
    }

    /** Every appearance setting back to its default; [onDone] gets the undo once the reset is stored. */
    fun resetAppearance(onDone: (undo: () -> Unit) -> Unit) = viewModelScope.launchUndoable(
        applicationScope,
        change = { preferencesRepository.resetPreferences(PreferenceKeys.APPEARANCE_RESET) },
        restore = { preferencesRepository.restorePreferences(PreferenceKeys.APPEARANCE_RESET, it) },
        onDone = onDone,
    )
}

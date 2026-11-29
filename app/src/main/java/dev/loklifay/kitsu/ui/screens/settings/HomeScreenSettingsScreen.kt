package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.HomePreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.home.HomeSection
import dev.loklifay.kitsu.ui.screens.home.orderedHomeSections
import dev.loklifay.kitsu.ui.screens.settings.components.ReorderableToggleList
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.ToggleRow
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import kotlinx.serialization.json.Json

@Composable
fun HomeScreenSettingsScreen(onNavigateBack: () -> Unit = {}, viewModel: SettingsViewModel = hiltViewModel()) {
    val homePrefs by viewModel.homePreferences.collectAsStateWithLifecycle()

    SettingsScaffold(
        title = stringResource(R.string.settings_home_screen),
        onNavigateBack = onNavigateBack,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.settings_home_sections)) {
                Text(
                    text = stringResource(R.string.settings_home_sections_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                HomeSectionsEditor(
                    homePreferences = homePrefs,
                    onOrderChange = { viewModel.updatePreference(PreferenceKeys.HOME_SECTIONS_ORDER, it) },
                    onVisibilityChange = { key, value -> viewModel.updatePreference(key, value) },
                )
            }
        }
    }
}

@Composable
private fun HomeSectionsEditor(
    homePreferences: HomePreferences,
    onOrderChange: (String) -> Unit,
    onVisibilityChange: (Preferences.Key<Boolean>, Boolean) -> Unit,
) {
    val ordered = orderedHomeSections(homePreferences.sectionsOrder)
    ReorderableToggleList(
        rows = ordered.map { section ->
            ToggleRow(
                id = section.id,
                label = stringResource(section.titleRes),
                visible = section.isShown(homePreferences),
                icon = lucide(section.iconRes),
            )
        },
        onOrderChange = { onOrderChange(Json.encodeToString(it)) },
        onToggleVisible = { id ->
            val section = HomeSection.fromId(id) ?: return@ReorderableToggleList
            onVisibilityChange(section.visibilityKey, !section.isShown(homePreferences))
        },
    )
}

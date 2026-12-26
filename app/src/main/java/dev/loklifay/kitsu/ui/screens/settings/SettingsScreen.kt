package dev.loklifay.kitsu.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.KitsuTextField
import dev.loklifay.kitsu.ui.components.common.TabHeader
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.update.UpdateBanner
import dev.loklifay.kitsu.ui.navigation.OnTabReselected
import dev.loklifay.kitsu.ui.navigation.SETTINGS_TAB_ID
import dev.loklifay.kitsu.ui.navigation.SettingsSearchRequest
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile

/** A [SettingEntry] with its strings resolved, ready to be matched and rendered. */
private data class IndexedSetting(
    val title: String,
    val aliases: String,
    val category: String,
    @DrawableRes val icon: Int,
    val target: SettingsTarget,
    val parent: String?,
)

@DrawableRes
private fun targetIcon(target: SettingsTarget): Int = when (target) {
    SettingsTarget.APPEARANCE -> Lucide.drawable.lucide_ic_palette
    SettingsTarget.PLAYBACK -> Lucide.drawable.lucide_ic_music
    SettingsTarget.LIBRARY -> Lucide.drawable.lucide_ic_library
    SettingsTarget.BLUETOOTH -> Lucide.drawable.lucide_ic_headphones
    SettingsTarget.NOTIFICATIONS -> Lucide.drawable.lucide_ic_bell
    SettingsTarget.INTEGRATIONS -> Lucide.drawable.lucide_ic_puzzle
    SettingsTarget.PERFORMANCE -> Lucide.drawable.lucide_ic_gauge
    SettingsTarget.PRIVACY -> Lucide.drawable.lucide_ic_lock
    SettingsTarget.ACCESSIBILITY -> Lucide.drawable.lucide_ic_accessibility
    SettingsTarget.BEHAVIOR -> Lucide.drawable.lucide_ic_sliders_horizontal
    SettingsTarget.ADVANCED -> Lucide.drawable.lucide_ic_bug
    SettingsTarget.ABOUT -> Lucide.drawable.lucide_ic_info
}

@Composable
fun SettingsScreen(
    onNavigateToAppearance: () -> Unit = {},
    onNavigateToPlayback: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToBluetooth: () -> Unit = {},
    onNavigateToNotifications: () -> Unit = {},
    onNavigateToIntegrations: () -> Unit = {},
    onNavigateToPerformance: () -> Unit = {},
    onNavigateToPrivacy: () -> Unit = {},
    onNavigateToAccessibility: () -> Unit = {},
    onNavigateToBehavior: () -> Unit = {},
    onOpenAdvancedSettings: () -> Unit = {},
    onNavigateToAbout: () -> Unit = {},
) {
    var searchQuery by remember { mutableStateOf("") }

    data class Section(val title: String, val subtitle: String, @DrawableRes val icon: Int, val onClick: () -> Unit)

    val sections = listOf(
        Section(
            stringResource(R.string.settings_appearance),
            stringResource(R.string.settings_appearance_desc),
            Lucide.drawable.lucide_ic_palette,
            onNavigateToAppearance,
        ),
        Section(
            stringResource(R.string.settings_playback),
            stringResource(R.string.settings_playback_desc),
            Lucide.drawable.lucide_ic_music,
            onNavigateToPlayback,
        ),
        Section(
            stringResource(R.string.settings_library),
            stringResource(R.string.settings_library_desc),
            Lucide.drawable.lucide_ic_library,
            onNavigateToLibrary,
        ),
        Section(
            stringResource(R.string.settings_bluetooth),
            stringResource(R.string.settings_bluetooth_desc),
            Lucide.drawable.lucide_ic_headphones,
            onNavigateToBluetooth,
        ),
        Section(
            stringResource(R.string.settings_notifications),
            stringResource(R.string.settings_notifications_desc),
            Lucide.drawable.lucide_ic_bell,
            onNavigateToNotifications,
        ),
        Section(
            stringResource(R.string.settings_integrations),
            stringResource(R.string.settings_integrations_desc),
            Lucide.drawable.lucide_ic_puzzle,
            onNavigateToIntegrations,
        ),
        Section(
            stringResource(R.string.settings_performance),
            stringResource(R.string.settings_performance_desc),
            Lucide.drawable.lucide_ic_gauge,
            onNavigateToPerformance,
        ),
        Section(
            stringResource(R.string.settings_privacy),
            stringResource(R.string.settings_privacy_desc),
            Lucide.drawable.lucide_ic_lock,
            onNavigateToPrivacy,
        ),
        Section(
            stringResource(R.string.settings_accessibility),
            stringResource(R.string.settings_accessibility_desc),
            Lucide.drawable.lucide_ic_accessibility,
            onNavigateToAccessibility,
        ),
        Section(
            stringResource(R.string.settings_behavior),
            stringResource(R.string.settings_behavior_desc),
            Lucide.drawable.lucide_ic_sliders_horizontal,
            onNavigateToBehavior,
        ),
        Section(
            stringResource(R.string.settings_advanced),
            stringResource(R.string.settings_advanced_desc),
            Lucide.drawable.lucide_ic_bug,
            onOpenAdvancedSettings,
        ),
        Section(
            stringResource(R.string.settings_about),
            stringResource(R.string.settings_about_desc),
            Lucide.drawable.lucide_ic_info,
            onNavigateToAbout,
        ),
    )

    val openTarget: (SettingsTarget) -> Unit = { target ->
        when (target) {
            SettingsTarget.APPEARANCE -> onNavigateToAppearance()
            SettingsTarget.PLAYBACK -> onNavigateToPlayback()
            SettingsTarget.LIBRARY -> onNavigateToLibrary()
            SettingsTarget.BLUETOOTH -> onNavigateToBluetooth()
            SettingsTarget.NOTIFICATIONS -> onNavigateToNotifications()
            SettingsTarget.INTEGRATIONS -> onNavigateToIntegrations()
            SettingsTarget.PERFORMANCE -> onNavigateToPerformance()
            SettingsTarget.PRIVACY -> onNavigateToPrivacy()
            SettingsTarget.ACCESSIBILITY -> onNavigateToAccessibility()
            SettingsTarget.BEHAVIOR -> onNavigateToBehavior()
            SettingsTarget.ADVANCED -> onOpenAdvancedSettings()
            SettingsTarget.ABOUT -> onNavigateToAbout()
        }
    }

    // Over a hundred entries, two string lookups each: remembered so a keystroke does not rebuild the index.
    // Built from Resources because stringResource does not fit inside a remember.
    val resources = LocalResources.current
    val indexedSettings = remember(resources) {
        SettingsSearchIndex.entries.map { entry ->
            IndexedSetting(
                title = resources.getString(entry.titleRes),
                aliases = entry.aliases,
                category = resources.getString(entry.target.titleRes),
                icon = targetIcon(entry.target),
                target = entry.target,
                parent = entry.parentRes?.let(resources::getString),
            )
        }
    }

    val isSearching = searchQuery.isNotBlank()

    val searchResults by remember(searchQuery, indexedSettings) {
        derivedStateOf {
            if (!isSearching) {
                emptyList()
            } else {
                val q = searchQuery.lowercase()
                indexedSettings.filter { entry ->
                    entry.title.lowercase().contains(q) ||
                        entry.aliases.contains(q) ||
                        entry.category.lowercase().contains(q)
                }
            }
        }
    }

    val listState = rememberLazyListState()
    OnTabReselected(SETTINGS_TAB_ID) { listState.animateScrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomOverlayPadding.current),
    ) {
        item {
            TabHeader(title = stringResource(R.string.settings_title), icon = Lucide.drawable.lucide_ic_settings)
        }
        item { UpdateBanner() }
        item {
            KitsuTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.settings_search_placeholder),
                leadingIcon = lucide(Lucide.drawable.lucide_ic_search),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (isSearching) {
            if (searchResults.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.search_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp),
                    )
                }
            } else {
                items(searchResults) { entry ->
                    SettingsTile(
                        title = entry.title,
                        subtitle = entry.category,
                        icon = lucide(entry.icon),
                        accentIcon = true,
                        onClick = {
                            SettingsSearchRequest.request(entry.target, entry.title, entry.parent)
                            openTarget(entry.target)
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        } else {
            items(sections.size) { index ->
                val section = sections[index]
                SettingsTile(
                    title = section.title,
                    subtitle = section.subtitle,
                    icon = lucide(section.icon),
                    accentIcon = true,
                    onClick = section.onClick,
                )
                if (index < sections.size - 1) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

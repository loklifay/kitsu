package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.encodeStringList
import dev.loklifay.kitsu.data.scanner.ScanMode
import dev.loklifay.kitsu.domain.model.isRunning
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberNotificationPermission
import dev.loklifay.kitsu.ui.screens.settings.components.AnchoredSliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.ChoiceCardsTile
import dev.loklifay.kitsu.ui.screens.settings.components.DurationRangeTile
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableChoicesTile
import dev.loklifay.kitsu.ui.screens.settings.components.FolderPickerSheet
import dev.loklifay.kitsu.ui.screens.settings.components.HiddenFolderRulesSheet
import dev.loklifay.kitsu.ui.screens.settings.components.LibraryScopeConfirmation
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SliderAnchor
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.scanModeCards
import dev.loklifay.kitsu.ui.viewmodels.LibraryMaintenanceViewModel
import dev.loklifay.kitsu.ui.viewmodels.LibraryScopeViewModel
import dev.loklifay.kitsu.ui.viewmodels.ScopeChange
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel

val LIBRARY_SETTINGS = settingsIndex(
    SettingsTarget.LIBRARY,
    R.string.library_scan_mode to "scan mode folders mediastore",
    R.string.library_select_folders to "folder management include scan",
    R.string.library_exclude_folders to "folder management exclude blacklist",
    R.string.library_min_duration to "minimum track duration filter",
    R.string.library_max_duration to "maximum track duration filter",
    R.string.library_hidden_folders to "scan hidden folders dot",
    R.string.library_hidden_rules to "hidden folder rules regex pattern",
    R.string.library_folders_as_albums to "folders separate albums grouping",
    R.string.library_read_cue_sheets to "cue sheet disc image split tracks flac",
    R.string.library_auto_scan to "auto scan startup change",
    R.string.duplicates_title to "duplicates copies hash",
    R.string.library_auto_artwork to "auto fetch album art cover",
    R.string.library_artwork_sources to "album art sources itunes deezer",
    R.string.library_fetch_artwork to "download missing album art",
    R.string.library_fetch_artist_images to "download missing artist photos images",
    R.string.library_force_rescan to "force rescan full rebuild",
    R.string.library_reset_artwork to "reset artwork refetch covers",
    R.string.library_recently_played_limit to "recently played limit system playlist",
    R.string.library_most_played_limit to "most played limit system playlist",
    R.string.library_recently_added_period to "recently added period system playlist",
    R.string.library_hidden_tracks to "hidden tracks restore",
    R.string.library_extended_tags to "extended tags composer work movement bpm sort musicbrainz read again",
    under = mapOf(
        R.string.library_exclude_folders to R.string.library_scan_mode,
        R.string.library_artwork_sources to R.string.library_auto_artwork,
        R.string.library_fetch_artwork to R.string.library_auto_artwork,
        R.string.library_fetch_artist_images to R.string.library_auto_artwork,
    ),
)

@Composable
fun LibrarySettingsScreen(
    onNavigateBack: () -> Unit = {},
    onOpenHiddenTracks: () -> Unit = {},
    onOpenDuplicates: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    maintenanceViewModel: LibraryMaintenanceViewModel = hiltViewModel(),
    scopeViewModel: LibraryScopeViewModel = hiltViewModel(),
) {
    val scanner by viewModel.scannerPreferences.collectAsStateWithLifecycle()
    val withNotifications = rememberNotificationPermission()
    val playlist by viewModel.playlistPreferences.collectAsStateWithLifecycle()
    val scanProgress by maintenanceViewModel.scanProgress.collectAsStateWithLifecycle()
    val scopePending by scopeViewModel.pending.collectAsStateWithLifecycle()
    val scopeBackupResult by scopeViewModel.backupResult.collectAsStateWithLifecycle()
    val scopeRefusals by scopeViewModel.refusals.collectAsStateWithLifecycle()
    val durationBands by scopeViewModel.durationBands.collectAsStateWithLifecycle()
    val trackCount by scopeViewModel.trackCount.collectAsStateWithLifecycle()

    val isScanning = scanProgress.isRunning

    var showFolderPicker by remember { mutableStateOf(false) }
    // The message of the "rescan now?" question a switch that only a full scan applies asks; null: closed.
    var rescanPrompt by remember { mutableStateOf<Int?>(null) }
    var showHiddenRules by remember { mutableStateOf(false) }
    var showResetArtwork by remember { mutableStateOf(false) }
    // The picker saves on every tap; the draft reaches the library once, when the sheet closes.
    var folderDraft by remember { mutableStateOf<ScopeChange?>(null) }

    val scanFolders = scanner.scanFolders
    val excludedFolders = scanner.excludedFolders

    val artworkFetch by maintenanceViewModel.artworkFetchState.collectAsStateWithLifecycle()
    val artistImageFetch by maintenanceViewModel.artistImageFetchState.collectAsStateWithLifecycle()
    val extendedTags by maintenanceViewModel.extendedTagsState.collectAsStateWithLifecycle()
    // Selection is a set, but the sources are tried in order, so it is stored in a fixed order.
    val artworkSources = remember(scanner.albumArtSources) {
        scanner.albumArtSources.filter { it in ARTWORK_SOURCE_ORDER }.toSet()
    }

    val isFoldersMode = scanner.scanMode == ScanMode.FOLDERS_ONLY
    val hiddenRules = scanner.hiddenFolderPatterns
    val autoScanModes = scanner.effectiveAutoScanModes

    SettingsScaffold(
        title = stringResource(R.string.settings_library),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.LIBRARY,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.library_scanning)) {
                ChoiceCardsTile(
                    title = stringResource(R.string.library_scan_mode),
                    cards = scanModeCards(),
                    selectedKey = scanner.scanMode,
                    onSelect = { scopeViewModel.propose(ScopeChange.Mode(it)) },
                    footnote = pluralStringResource(R.plurals.tracks_count, trackCount, trackCount),
                )

                NestedSettings(visible = true) {
                    if (!isFoldersMode) {
                        SettingsTile(
                            title = stringResource(R.string.library_exclude_folders),
                            icon = lucide(Lucide.drawable.lucide_ic_folder_x),
                            subtitle = if (excludedFolders.isEmpty()) {
                                stringResource(R.string.library_exclude_folders_none)
                            } else {
                                val excluded = excludedFolders.size
                                pluralStringResource(R.plurals.library_excluded_folders, excluded, excluded)
                            },
                            onClick = { showFolderPicker = true },
                        )
                    } else {
                        SettingsTile(
                            title = stringResource(R.string.library_select_folders),
                            icon = lucide(Lucide.drawable.lucide_ic_folder_search),
                            subtitle = if (scanFolders.isEmpty()) {
                                stringResource(R.string.library_no_folders)
                            } else {
                                listOfNotNull(
                                    pluralStringResource(R.plurals.folders_count, scanFolders.size, scanFolders.size),
                                    excludedFolders.size.takeIf { it > 0 }?.let {
                                        pluralStringResource(R.plurals.library_excluded_folders, it, it)
                                    },
                                ).joinToString(", ")
                            },
                            onClick = { showFolderPicker = true },
                        )
                    }
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.library_filters)) {
                val noLimit = stringResource(R.string.duration_no_limit)
                val resources = LocalContext.current.resources
                DurationRangeTile(
                    minTitle = stringResource(R.string.library_min_duration),
                    maxTitle = stringResource(R.string.library_max_duration),
                    icon = lucide(Lucide.drawable.lucide_ic_hourglass),
                    minSeconds = scanner.minTrackDuration,
                    maxMinutes = scanner.maxTrackDuration,
                    bands = durationBands,
                    trackCount = trackCount,
                    refusals = scopeRefusals,
                    formatSeconds = { seconds ->
                        when {
                            seconds == 0 -> noLimit

                            seconds % SECONDS_PER_MINUTE == 0 ->
                                resources.getString(R.string.unit_minutes_value, seconds / SECONDS_PER_MINUTE)

                            else -> resources.getString(R.string.unit_seconds_value, seconds)
                        }
                    },
                    noLimitLabel = noLimit,
                    onRangeChange = { min, max -> scopeViewModel.propose(ScopeChange.Duration(min, max)) },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.library_hidden_folders),
                    icon = lucide(Lucide.drawable.lucide_ic_eye_off),
                    subtitle = stringResource(
                        if (scanner.scanHiddenFolders) {
                            R.string.library_hidden_desc
                        } else {
                            R.string.library_hidden_desc_off
                        },
                    ),
                    checked = scanner.scanHiddenFolders,
                    onCheckedChange = { scopeViewModel.propose(ScopeChange.ScanHidden(it)) },
                )

                SettingsTile(
                    title = stringResource(R.string.library_hidden_rules),
                    icon = lucide(Lucide.drawable.lucide_ic_regex),
                    subtitle = if (hiddenRules.isEmpty()) {
                        stringResource(R.string.library_hidden_rules_none)
                    } else {
                        pluralStringResource(R.plurals.library_hidden_rules_count, hiddenRules.size, hiddenRules.size)
                    },
                    onClick = {
                        scopeViewModel.loadLibraryFolders()
                        showHiddenRules = true
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.library_folders_as_albums),
                    icon = lucide(Lucide.drawable.lucide_ic_folder_tree),
                    subtitle = stringResource(
                        if (scanner.foldersAsAlbums) {
                            R.string.library_folders_as_albums_desc
                        } else {
                            R.string.library_folders_as_albums_desc_off
                        },
                    ),
                    checked = scanner.foldersAsAlbums,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.FOLDERS_AS_ALBUMS, it)
                        // Only a full scan re-reads every track's folder, so the switch on its own
                        // changes nothing the user can see.
                        if (!isScanning) rescanPrompt = R.string.library_folders_as_albums_rescan_message
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.library_read_cue_sheets),
                    icon = lucide(Lucide.drawable.lucide_ic_disc_3),
                    subtitle = stringResource(
                        if (scanner.readCueSheets) {
                            R.string.library_read_cue_sheets_desc
                        } else {
                            R.string.library_read_cue_sheets_desc_off
                        },
                    ),
                    checked = scanner.readCueSheets,
                    onCheckedChange = { scopeViewModel.propose(ScopeChange.CueSheets(it)) },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.library_auto_scan)) {
                ExpandableChoicesTile(
                    title = stringResource(R.string.library_auto_scan),
                    icon = lucide(Lucide.drawable.lucide_ic_refresh_cw),
                    selectedKeys = autoScanModes,
                    options = listOf(
                        "on_start" to stringResource(R.string.auto_scan_start),
                        "on_change" to stringResource(R.string.auto_scan_change),
                        "periodic" to stringResource(R.string.auto_scan_periodic),
                    ),
                    onSelectionChange = { modes ->
                        viewModel.updatePreference(
                            PreferenceKeys.AUTO_SCAN_MODES,
                            encodeStringList(modes.toList()),
                        )
                        // `auto_scan` is what an empty set falls back to, so it has to follow the selection.
                        val legacyValue = when {
                            "on_start" in modes -> "on_start"
                            "on_change" in modes -> "on_change"
                            else -> "manual"
                        }
                        viewModel.updatePreference(PreferenceKeys.AUTO_SCAN, legacyValue)
                    },
                    emptySummary = stringResource(R.string.auto_scan_none_hint),
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.library_force_rescan)) {
                SettingsTile(
                    title = stringResource(R.string.library_force_rescan),
                    icon = lucide(Lucide.drawable.lucide_ic_scan_line),
                    subtitle = if (isScanning) {
                        stringResource(R.string.library_force_rescan_running)
                    } else {
                        stringResource(R.string.library_force_rescan_desc)
                    },
                    enabled = !isScanning,
                    onClick = { withNotifications(maintenanceViewModel::forceRescanLibrary) },
                )
                SettingsTile(
                    title = stringResource(R.string.library_reset_artwork),
                    icon = lucide(Lucide.drawable.lucide_ic_image_off),
                    subtitle = if (isScanning) {
                        stringResource(R.string.library_force_rescan_running)
                    } else {
                        stringResource(R.string.library_reset_artwork_desc)
                    },
                    enabled = !isScanning,
                    onClick = { showResetArtwork = true },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.library_system_playlists)) {
                PlaylistLimitSlider(
                    title = stringResource(R.string.library_recently_played_limit),
                    icon = lucide(Lucide.drawable.lucide_ic_history),
                    currentValue = playlist.recentlyPlayedLimit,
                    onValueChange = {
                        viewModel.updatePreference(PreferenceKeys.RECENTLY_PLAYED_LIMIT, it)
                    },
                )

                PlaylistLimitSlider(
                    title = stringResource(R.string.library_most_played_limit),
                    icon = lucide(Lucide.drawable.lucide_ic_trending_up),
                    currentValue = playlist.mostPlayedLimit,
                    onValueChange = {
                        viewModel.updatePreference(PreferenceKeys.MOST_PLAYED_LIMIT, it)
                    },
                )

                SegmentedSettingsTile(
                    title = stringResource(R.string.library_recently_added_period),
                    icon = lucide(Lucide.drawable.lucide_ic_calendar_plus),
                    selectedKey = playlist.recentlyAddedPeriod,
                    options = listOf(
                        "off" to stringResource(R.string.playlist_disabled),
                        "week" to stringResource(R.string.period_week),
                        "month" to stringResource(R.string.period_month),
                        "all" to stringResource(R.string.period_all_time),
                    ),
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.RECENTLY_ADDED_PERIOD, it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.library_metadata)) {
                SettingsTile(
                    title = stringResource(R.string.library_hidden_tracks),
                    icon = lucide(Lucide.drawable.lucide_ic_eye),
                    subtitle = stringResource(R.string.library_hidden_tracks_desc),
                    onClick = onOpenHiddenTracks,
                )

                SettingsTile(
                    title = stringResource(R.string.duplicates_title),
                    icon = lucide(Lucide.drawable.lucide_ic_copy),
                    subtitle = stringResource(R.string.duplicates_subtitle),
                    onClick = onOpenDuplicates,
                )

                SettingsTile(
                    title = stringResource(R.string.library_extended_tags),
                    icon = lucide(Lucide.drawable.lucide_ic_tags),
                    subtitle = if (extendedTags.running) {
                        stringResource(R.string.library_extended_tags_running, extendedTags.done, extendedTags.total)
                    } else {
                        stringResource(R.string.library_extended_tags_desc)
                    },
                    enabled = !extendedTags.running,
                    onClick = maintenanceViewModel::readExtendedTagsAgain,
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.library_auto_artwork),
                    icon = lucide(Lucide.drawable.lucide_ic_image_plus),
                    subtitle = stringResource(
                        if (scanner.autoFetchAlbumArt) {
                            R.string.library_auto_artwork_desc
                        } else {
                            R.string.library_auto_artwork_desc_off
                        },
                    ),
                    checked = scanner.autoFetchAlbumArt,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.AUTO_FETCH_ALBUM_ART, it)
                    },
                )

                NestedSettings(visible = scanner.autoFetchAlbumArt) {
                    ExpandableChoicesTile(
                        title = stringResource(R.string.library_artwork_sources),
                        icon = lucide(Lucide.drawable.lucide_ic_layers),
                        selectedKeys = artworkSources,
                        options = listOf(
                            "itunes" to stringResource(R.string.artwork_source_itunes),
                            "deezer" to stringResource(R.string.artwork_source_deezer),
                            "musicbrainz" to stringResource(R.string.artwork_source_musicbrainz),
                        ),
                        onSelectionChange = { sources ->
                            viewModel.updatePreference(
                                PreferenceKeys.ALBUM_ART_SOURCES,
                                encodeStringList(ARTWORK_SOURCE_ORDER.filter { it in sources }),
                            )
                        },
                        emptySummary = stringResource(R.string.library_artwork_sources_hint),
                    )

                    SettingsTile(
                        title = stringResource(R.string.library_fetch_artwork),
                        icon = lucide(Lucide.drawable.lucide_ic_image_down),
                        subtitle = if (artworkFetch.running) {
                            stringResource(
                                R.string.library_fetch_artwork_running,
                                artworkFetch.done,
                                artworkFetch.total,
                                artworkFetch.found,
                            )
                        } else {
                            stringResource(R.string.library_fetch_artwork_desc)
                        },
                        enabled = artworkSources.isNotEmpty(),
                        onClick = { maintenanceViewModel.toggleArtworkFetch() },
                    )

                    SettingsTile(
                        title = stringResource(R.string.library_fetch_artist_images),
                        icon = lucide(Lucide.drawable.lucide_ic_user_round),
                        subtitle = if (artistImageFetch.running) {
                            stringResource(
                                R.string.library_fetch_artwork_running,
                                artistImageFetch.done,
                                artistImageFetch.total,
                                artistImageFetch.found,
                            )
                        } else {
                            stringResource(R.string.library_fetch_artist_images_desc)
                        },
                        enabled = ARTIST_IMAGE_SOURCE in artworkSources,
                        onClick = { maintenanceViewModel.toggleArtistImageFetch() },
                    )
                }
            }
        }
    }

    if (showResetArtwork) {
        KitsuDialog(
            onDismiss = { showResetArtwork = false },
            title = stringResource(R.string.library_reset_artwork_confirm_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_reset),
                destructive = true,
                onClick = {
                    maintenanceViewModel.resetAndRefreshArtwork()
                    showResetArtwork = false
                },
            ),
        ) {
            DialogMessage(stringResource(R.string.library_reset_artwork_confirm_message))
        }
    }

    rescanPrompt?.let { message ->
        KitsuDialog(
            onDismiss = { rescanPrompt = null },
            title = stringResource(R.string.library_folders_as_albums_rescan_title),
            confirm = DialogAction(
                label = stringResource(R.string.action_rescan),
                onClick = {
                    withNotifications(maintenanceViewModel::forceRescanLibrary)
                    rescanPrompt = null
                },
            ),
            dismiss = DialogAction(
                label = stringResource(R.string.action_later),
                onClick = { rescanPrompt = null },
            ),
        ) {
            DialogMessage(stringResource(message))
        }
    }

    LibraryScopeConfirmation(
        pending = scopePending,
        backupResult = scopeBackupResult,
        onConfirm = scopeViewModel::confirm,
        onDismiss = scopeViewModel::dismiss,
        onBackupResultShow = scopeViewModel::clearBackupResult,
    )

    if (showHiddenRules) {
        val libraryFolders by scopeViewModel.libraryFolders.collectAsStateWithLifecycle()
        HiddenFolderRulesSheet(
            rules = hiddenRules,
            libraryFolders = libraryFolders,
            onSave = { scopeViewModel.propose(ScopeChange.HiddenPatterns(it)) },
            onDismiss = { showHiddenRules = false },
        )
    }

    val closeFolderPicker = {
        folderDraft?.let(scopeViewModel::propose)
        folderDraft = null
        showFolderPicker = false
    }

    if (showFolderPicker) {
        if (!isFoldersMode) {
            FolderPickerSheet(
                title = stringResource(R.string.library_exclude_folders),
                includedFolders = emptyList(),
                excludedFolders = excludedFolders,
                showExclude = true,
                showInclude = false,
                onFoldersChange = { _, excluded -> folderDraft = ScopeChange.Excluded(excluded) },
                onDismiss = closeFolderPicker,
            )
        } else {
            FolderPickerSheet(
                title = stringResource(R.string.library_select_folders),
                includedFolders = scanFolders,
                excludedFolders = excludedFolders,
                showExclude = true,
                showInclude = true,
                onFoldersChange = { included, excluded -> folderDraft = ScopeChange.Folders(included, excluded) },
                onDismiss = closeFolderPicker,
            )
        }
    }
}

/** A system playlist's size; 0 turns the playlist off. A double tap on the number takes any size. */
@Composable
internal fun PlaylistLimitSlider(
    title: String,
    currentValue: Int,
    onValueChange: (Int) -> Unit,
    icon: ImageVector? = null,
) {
    val disabledLabel = stringResource(R.string.playlist_disabled)
    val offLabel = stringResource(R.string.state_off)
    AnchoredSliderSettingsTile(
        title = title,
        value = currentValue,
        range = PLAYLIST_LIMIT_RANGE,
        step = PLAYLIST_LIMIT_STEP,
        anchors = listOf(0, 100, 200, 500).map { SliderAnchor(it, if (it == 0) offLabel else "$it") },
        snapDistance = PLAYLIST_LIMIT_STEP,
        wheelRange = PLAYLIST_LIMIT_EXACT_RANGE,
        exactOnDoubleTap = true,
        valueFormat = { if (it == 0) disabledLabel else "$it" },
        onValueChange = onValueChange,
        icon = icon,
    )
}

private val PLAYLIST_LIMIT_RANGE = 0..500
private const val PLAYLIST_LIMIT_STEP = 10

/** Typed, a limit may go past the slider; a system playlist of a thousand tracks is still cheap. */
private val PLAYLIST_LIMIT_EXACT_RANGE = 0..1000
private const val SECONDS_PER_MINUTE = 60

/** Sources are tried in this order, cheapest and most reliable first. */
private val ARTWORK_SOURCE_ORDER = listOf("itunes", "deezer", "musicbrainz")

/** The only source that has artist photos at all; iTunes and MusicBrainz carry none. */
private const val ARTIST_IMAGE_SOURCE = "deezer"

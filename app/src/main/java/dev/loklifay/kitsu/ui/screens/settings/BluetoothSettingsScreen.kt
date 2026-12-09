package dev.loklifay.kitsu.ui.screens.settings

import android.Manifest
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.buttonSettingsFor
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.BluetoothOutput
import dev.loklifay.kitsu.service.playback.VolumeGesture
import dev.loklifay.kitsu.ui.components.common.DialogAction
import dev.loklifay.kitsu.ui.components.common.DialogMessage
import dev.loklifay.kitsu.ui.components.common.EmptyState
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.KitsuDialog
import dev.loklifay.kitsu.ui.components.common.PermissionDeniedDialog
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.outputModeLabel
import dev.loklifay.kitsu.ui.components.common.rememberSheetCloser
import dev.loklifay.kitsu.ui.components.common.segmentShape
import dev.loklifay.kitsu.ui.screens.settings.components.CurrentOutputCard
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableSettingsCard
import dev.loklifay.kitsu.ui.screens.settings.components.HeadsetKeyRecorder
import dev.loklifay.kitsu.ui.screens.settings.components.HeadsetTargetChips
import dev.loklifay.kitsu.ui.screens.settings.components.InfoNote
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.PressAction
import dev.loklifay.kitsu.ui.screens.settings.components.PressActionRow
import dev.loklifay.kitsu.ui.screens.settings.components.PressGlyph
import dev.loklifay.kitsu.ui.screens.settings.components.PressTimingSliders
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.settingsSearchTarget
import dev.loklifay.kitsu.ui.viewmodels.CurrentOutput
import dev.loklifay.kitsu.ui.viewmodels.DeviceProfilesViewModel
import dev.loklifay.kitsu.ui.viewmodels.HeadsetButtonsViewModel
import dev.loklifay.kitsu.ui.viewmodels.OutputKind
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel

val BLUETOOTH_SETTINGS = settingsIndex(
    SettingsTarget.BLUETOOTH,
    R.string.bt_output_devices to "equalizer eq profile device output current connected now playing",
    R.string.bt_pause_disconnect to "pause disconnect headphones",
    R.string.bt_on_connect to "resume connect headphones",
    R.string.bt_headset_buttons to "headset buttons double triple tap",
    R.string.bt_pick_device to "add bluetooth device profile paired",
    R.string.bt_resume_delay to "resume delay connect",
    R.string.bt_single_tap to "headset single tap play pause",
    R.string.bt_double_tap to "headset double tap next previous seek favorite shuffle",
    R.string.bt_triple_tap to "headset triple tap next previous seek favorite shuffle",
    R.string.bt_long_press to "headset long press assistant favorite",
    R.string.bt_experimental_mode to "experimental headset button mode compat",
    R.string.bt_press_recognition to "headset press recognition per headset own settings",
    R.string.bt_headset_target to "headset settings for all headsets per device",
    R.string.bt_click_window to "headset click window multipress timeout",
    R.string.bt_record_key to "headset button record key code learn",
    R.string.bt_volume_gestures to "volume buttons gestures headset without media keys logitech next previous pause",
    R.string.bt_volume_headset_only to "volume gestures phone keys headset only remote",
    R.string.bt_volume_screen_off_only to "volume gestures screen off only",
    R.string.bt_volume_reserve_edges to "volume gestures reserve edge steps maximum minimum limit",
    R.string.bt_long_press_threshold to "headset long press threshold hold",
    under = mapOf(
        R.string.bt_resume_delay to R.string.bt_on_connect,
        R.string.bt_press_recognition to R.string.bt_experimental_mode,
        R.string.bt_headset_target to R.string.bt_experimental_mode,
        R.string.bt_click_window to R.string.bt_experimental_mode,
        R.string.bt_record_key to R.string.bt_experimental_mode,
        R.string.bt_long_press_threshold to R.string.bt_experimental_mode,
    ),
)

@Composable
fun BluetoothSettingsScreen(
    onNavigateBack: () -> Unit = {},
    onOpenEqualizer: (address: String) -> Unit = {},
    onOpenInputMonitor: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    profilesViewModel: DeviceProfilesViewModel = hiltViewModel(),
    headsetViewModel: HeadsetButtonsViewModel = hiltViewModel(),
) {
    val bluetooth by viewModel.bluetoothPreferences.collectAsStateWithLifecycle()
    val advanced by viewModel.advancedPreferences.collectAsStateWithLifecycle()
    val deviceProfiles by profilesViewModel.deviceProfiles.collectAsStateWithLifecycle()
    val currentOutput by profilesViewModel.currentOutput.collectAsStateWithLifecycle()
    val recordingKey by headsetViewModel.recording.collectAsStateWithLifecycle()
    val connectedHeadset by headsetViewModel.connected.collectAsStateWithLifecycle()
    val headsetTarget by headsetViewModel.target.collectAsStateWithLifecycle()
    val headsetSettings = bluetooth.buttonSettingsFor(headsetTarget)
    LaunchedEffect(currentOutput) { headsetViewModel.refreshConnected() }
    LifecycleResumeEffect(Unit) {
        profilesViewModel.rereadOutput()
        onPauseOrDispose {}
    }
    var showAddProfileSheet by remember { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var profileToDelete by remember { mutableStateOf<DeviceProfileEntity?>(null) }

    val context = LocalContext.current
    val pickerPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) showAddProfileSheet = true else showPermissionDialog = true
    }
    val outputPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) profilesViewModel.rereadOutput() else showPermissionDialog = true
    }

    // Only the paired-device list needs the permission. Asking on arrival would spend one of the two
    // refusals Android 11+ allows on a screen the user may never open the picker from.
    val openDevicePicker: () -> Unit = {
        if (hasBluetoothConnect(context)) {
            showAddProfileSheet = true
        } else {
            pickerPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }
    val headsetProfile = connectedHeadset?.address?.let(bluetooth.headsetProfiles::get)

    SettingsScaffold(
        title = stringResource(R.string.settings_bluetooth),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.BLUETOOTH,
    ) {
        currentOutput?.let { output ->
            item {
                val address = output.profileAddress
                CurrentOutputCard(
                    output = output,
                    profile = address?.let { deviceProfiles.firstOrNull { profile -> profile.deviceAddress == it } },
                    ownButtons = address != null && address in bluetooth.headsetProfiles,
                    volumeGestures = address?.let(bluetooth.headsetProfiles::get)?.volumeGestures == true,
                    onOpenEqualizer = {
                        when {
                            address == null -> Unit

                            output.isBluetooth -> profilesViewModel.openProfile(output.name ?: address, address) {
                                onOpenEqualizer(address)
                            }

                            else -> onOpenEqualizer(address)
                        }
                    },
                    onGrantAccess = { outputPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.bt_output_devices)) {
                OutputProfileList(
                    profiles = deviceProfiles,
                    currentAddress = currentOutput?.profileAddress,
                    onOpen = onOpenEqualizer,
                    onDelete = { profileToDelete = it },
                    onAdd = openDevicePicker,
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.bt_behavior)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.bt_pause_disconnect),
                    icon = lucide(Lucide.drawable.lucide_ic_unplug),
                    subtitle = stringResource(
                        if (bluetooth.pauseOnDisconnect) {
                            R.string.bt_pause_disconnect_desc
                        } else {
                            R.string.bt_pause_disconnect_desc_off
                        },
                    ),
                    checked = bluetooth.pauseOnDisconnect,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.PAUSE_ON_DISCONNECT, it)
                    },
                )

                val resumes = bluetooth.resumeOnConnect == RESUME
                SegmentedSettingsTile(
                    title = stringResource(R.string.bt_on_connect),
                    icon = lucide(Lucide.drawable.lucide_ic_plug_zap),
                    subtitle = stringResource(
                        if (resumes) R.string.bt_on_connect_resume_desc else R.string.bt_on_connect_never_desc,
                    ),
                    selectedKey = bluetooth.resumeOnConnect,
                    options = listOf(
                        RESUME to stringResource(R.string.bt_resume),
                        NEVER to stringResource(R.string.bt_nothing),
                    ),
                    onSelect = {
                        viewModel.updatePreference(PreferenceKeys.RESUME_ON_CONNECT, it)
                    },
                )

                NestedSettings(visible = resumes) {
                    SegmentedSettingsTile(
                        title = stringResource(R.string.bt_resume_delay),
                        subtitle = stringResource(R.string.bt_resume_delay_desc),
                        icon = lucide(Lucide.drawable.lucide_ic_hourglass),
                        selectedKey = bluetooth.resumeDelay.toString(),
                        options = listOf(
                            "0" to stringResource(R.string.bt_delay_none_short),
                            "500" to stringResource(R.string.bt_05s),
                            "1000" to stringResource(R.string.bt_1s),
                            "2000" to stringResource(R.string.bt_2s),
                        ),
                        onSelect = {
                            viewModel.updatePreference(PreferenceKeys.RESUME_DELAY, it.toInt())
                        },
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.bt_headset_buttons)) {
                val compat = bluetooth.experimentalButtonMode
                SwitchSettingsTile(
                    title = stringResource(R.string.bt_experimental_mode),
                    subtitle = stringResource(
                        if (compat) R.string.bt_experimental_mode_desc_on else R.string.bt_experimental_mode_desc,
                    ),
                    icon = lucide(Lucide.drawable.lucide_ic_flask_conical),
                    checked = compat,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.EXPERIMENTAL_BUTTON_MODE, it)
                    },
                )
                AnimatedVisibility(visible = !compat) {
                    InfoNote(stringResource(R.string.bt_multipress_needs_compat))
                }

                HeadsetPressMap(
                    doubleTap = bluetooth.doubleTapAction,
                    tripleTap = bluetooth.tripleTapAction,
                    longPress = bluetooth.longPressAction,
                    onDoubleTap = { viewModel.updatePreference(PreferenceKeys.DOUBLE_TAP_ACTION, it) },
                    onTripleTap = { viewModel.updatePreference(PreferenceKeys.TRIPLE_TAP_ACTION, it) },
                    onLongPress = { viewModel.updatePreference(PreferenceKeys.LONG_PRESS_ACTION, it) },
                )

                NestedSettings(visible = compat) {
                    val targetTitle = stringResource(R.string.bt_headset_target)
                    val recordTitle = stringResource(R.string.bt_record_key)
                    val clickWindowTitle = stringResource(R.string.bt_click_window)
                    val longPressTitle = stringResource(R.string.bt_long_press_threshold)
                    ExpandableSettingsCard(
                        title = stringResource(R.string.bt_press_recognition),
                        summary = stringResource(
                            R.string.bt_recognition_summary,
                            targetName(headsetTarget, bluetooth.headsetProfiles, connectedHeadset),
                            headsetSettings.clickWindowMs,
                            headsetSettings.longPressMs,
                        ),
                        icon = lucide(Lucide.drawable.lucide_ic_audio_waveform),
                        innerTitles = listOf(targetTitle, recordTitle, clickWindowTitle, longPressTitle),
                    ) {
                        HeadsetTargetChips(
                            title = targetTitle,
                            target = headsetTarget,
                            profiles = bluetooth.headsetProfiles,
                            connected = connectedHeadset,
                            onSelect = headsetViewModel::selectTarget,
                            onReset = headsetViewModel::resetTarget,
                        )
                        HeadsetKeyRecorder(
                            title = recordTitle,
                            recordedKeys = headsetSettings.keys,
                            recording = recordingKey,
                            onRecord = headsetViewModel::startRecording,
                            onCancel = headsetViewModel::cancelRecording,
                            onForget = headsetViewModel::forgetRecordedKey,
                        )
                        PressTimingSliders(
                            clickWindowTitle = clickWindowTitle,
                            longPressTitle = longPressTitle,
                            settings = headsetSettings,
                            onClickWindowChange = headsetViewModel::setClickWindow,
                            onLongPressChange = headsetViewModel::setLongPress,
                        )
                    }
                }

                // A diagnostic, so it stays with the other developer tools and out of search.
                if (advanced.developerMode) {
                    SettingsTile(
                        title = stringResource(R.string.input_monitor_title),
                        subtitle = stringResource(R.string.input_monitor_desc),
                        icon = lucide(Lucide.drawable.lucide_ic_radar),
                        onClick = onOpenInputMonitor,
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.bt_volume_gestures_section)) {
                VolumeGesturesCard(
                    headset = connectedHeadset,
                    needsPermission = currentOutput?.let { it.isBluetooth && it.profileAddress == null } == true,
                    profile = headsetProfile,
                    onToggle = headsetViewModel::setVolumeGestures,
                    onHeadsetOnly = headsetViewModel::setVolumeHeadsetOnly,
                    onScreenOffOnly = headsetViewModel::setVolumeScreenOffOnly,
                    onReserveEdges = headsetViewModel::setVolumeReserveEdges,
                    onAction = headsetViewModel::setVolumeAction,
                )
            }
        }
    }

    if (showPermissionDialog) {
        PermissionDeniedDialog(R.string.permission_bluetooth_message) { showPermissionDialog = false }
    }

    if (showAddProfileSheet) {
        PairedDeviceSheet(
            known = deviceProfiles.map { it.deviceAddress }.toSet(),
            connectedAddress = currentOutput?.profileAddress,
            onDismiss = { showAddProfileSheet = false },
            onPick = profilesViewModel::addDeviceProfile,
        )
    }

    profileToDelete?.let { profile ->
        KitsuDialog(
            onDismiss = { profileToDelete = null },
            title = stringResource(R.string.bt_delete_profile_title),
            confirm = DialogAction(stringResource(R.string.action_delete), destructive = true) {
                profilesViewModel.deleteDeviceProfile(profile.id)
                profileToDelete = null
            },
        ) {
            DialogMessage(stringResource(R.string.bt_delete_profile_msg, profile.name))
        }
    }
}

@Composable
private fun targetName(target: String?, profiles: Map<String, HeadsetButtonProfile>, connected: BluetoothOutput?) =
    when (target) {
        null -> stringResource(R.string.bt_target_all_short)
        else -> profiles[target]?.name ?: connected?.takeIf { it.address == target }?.name ?: target
    }

private val CurrentOutput.isBluetooth: Boolean
    get() = kind == OutputKind.BLUETOOTH || kind == OutputKind.LE_AUDIO

private fun hasBluetoothConnect(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
    ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
    PackageManager.PERMISSION_GRANTED

/** Speaker, wired and USB output first (they always exist), then every Bluetooth profile, then "add". */
@Composable
private fun OutputProfileList(
    profiles: List<DeviceProfileEntity>,
    currentAddress: String?,
    onOpen: (address: String) -> Unit,
    onDelete: (DeviceProfileEntity) -> Unit,
    onAdd: () -> Unit,
) {
    val bluetoothProfiles = profiles.filter { it.deviceType == "bluetooth" }
    val count = BUILT_IN_OUTPUTS + bluetoothProfiles.size + 1
    fun profileOf(address: String) = profiles.firstOrNull { it.deviceAddress == address }

    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        OutputRow(
            name = stringResource(R.string.bt_speaker),
            subtitle = eqSubtitle(profileOf(AudioEffectsService.SPEAKER_ADDRESS)),
            icon = Lucide.drawable.lucide_ic_speaker,
            current = currentAddress == AudioEffectsService.SPEAKER_ADDRESS,
            shape = segmentShape(0, count),
            onClick = { onOpen(AudioEffectsService.SPEAKER_ADDRESS) },
        )
        OutputRow(
            name = stringResource(R.string.bt_wired_headphones),
            subtitle = eqSubtitle(profileOf(AudioEffectsService.WIRED_ADDRESS)),
            icon = Lucide.drawable.lucide_ic_headphones,
            current = currentAddress == AudioEffectsService.WIRED_ADDRESS,
            shape = segmentShape(1, count),
            onClick = { onOpen(AudioEffectsService.WIRED_ADDRESS) },
        )
        OutputRow(
            name = stringResource(R.string.bt_usb_dac),
            subtitle = eqSubtitle(profileOf(AudioEffectsService.USB_ADDRESS)),
            icon = Lucide.drawable.lucide_ic_usb,
            current = currentAddress == AudioEffectsService.USB_ADDRESS,
            shape = segmentShape(2, count),
            onClick = { onOpen(AudioEffectsService.USB_ADDRESS) },
        )
        bluetoothProfiles.forEachIndexed { index, profile ->
            OutputRow(
                name = profile.name.ifBlank { profile.deviceAddress },
                subtitle = eqSubtitle(profile),
                icon = Lucide.drawable.lucide_ic_bluetooth,
                current = currentAddress == profile.deviceAddress,
                shape = segmentShape(BUILT_IN_OUTPUTS + index, count),
                onClick = { onOpen(profile.deviceAddress) },
                onDelete = { onDelete(profile) },
            )
        }
        val addTitle = stringResource(R.string.bt_pick_device)
        OutputRow(
            name = addTitle,
            subtitle = stringResource(R.string.bt_pick_device_desc),
            icon = Lucide.drawable.lucide_ic_plus,
            current = false,
            shape = segmentShape(count - 1, count),
            onClick = onAdd,
            accent = true,
            searchTitle = addTitle,
        )
    }
}

/** Says what the equalizer is actually doing for this output, not just which preset is stored. */
@Composable
private fun eqSubtitle(profile: DeviceProfileEntity?): String {
    if (profile == null || !profile.isActive) return stringResource(R.string.bt_profile_eq_off)
    val mode = OutputMode.fromKey(profile.outputMode)
    return when {
        !mode.processes -> outputModeLabel(mode)
        profile.eqPreset == AudioEffectsService.CUSTOM_PRESET -> stringResource(R.string.eq_preset_custom)
        else -> profile.eqPreset
    }
}

@Composable
private fun OutputRow(
    name: String,
    subtitle: String,
    @DrawableRes icon: Int,
    current: Boolean,
    shape: Shape,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    accent: Boolean = false,
    searchTitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (searchTitle != null) Modifier.settingsSearchTarget(searchTitle) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (current || accent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(icon),
                contentDescription = null,
                tint = if (current || accent) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (current) NowBadge()
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = lucide(Lucide.drawable.lucide_ic_trash_2),
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Spacer(modifier = Modifier.width(12.dp))
        }
    }
}

@Composable
private fun NowBadge() {
    Text(
        text = stringResource(R.string.bt_now),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .padding(start = 8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** The four presses side by side, each with what it does; a single press is always play/pause. */
@Composable
private fun HeadsetPressMap(
    doubleTap: String,
    tripleTap: String,
    longPress: String,
    onDoubleTap: (String) -> Unit,
    onTripleTap: (String) -> Unit,
    onLongPress: (String) -> Unit,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PressActionRow(
            title = stringResource(R.string.bt_single_tap),
            glyph = PressGlyph.Taps(1),
            action = PressAction.PLAY_PAUSE,
            shape = segmentShape(0, PRESS_ROWS),
            container = container,
        )
        PressActionRow(
            title = stringResource(R.string.bt_double_tap),
            glyph = PressGlyph.Taps(2),
            action = PressAction.of(doubleTap),
            shape = segmentShape(1, PRESS_ROWS),
            container = container,
            choices = PressAction.DOUBLE_TAP_CHOICES,
            onSelect = onDoubleTap,
        )
        PressActionRow(
            title = stringResource(R.string.bt_triple_tap),
            glyph = PressGlyph.Taps(PressGlyph.TRIPLE),
            action = PressAction.of(tripleTap),
            shape = segmentShape(2, PRESS_ROWS),
            container = container,
            choices = PressAction.TRIPLE_TAP_CHOICES,
            onSelect = onTripleTap,
        )
        PressActionRow(
            title = stringResource(R.string.bt_long_press),
            glyph = PressGlyph.Hold,
            action = PressAction.of(longPress),
            shape = segmentShape(PRESS_ROWS - 1, PRESS_ROWS),
            container = container,
            choices = PressAction.LONG_PRESS_CHOICES,
            onSelect = onLongPress,
        )
    }
}

/** Volume-step gestures for a headset without media keys; a step has no address, so only the connected one is set. */
@Composable
private fun VolumeGesturesCard(
    headset: BluetoothOutput?,
    needsPermission: Boolean,
    profile: HeadsetButtonProfile?,
    onToggle: (Boolean) -> Unit,
    onHeadsetOnly: (Boolean) -> Unit,
    onScreenOffOnly: (Boolean) -> Unit,
    onReserveEdges: (Boolean) -> Unit,
    onAction: (VolumeGesture, String) -> Unit,
) {
    val upUpTitle = stringResource(R.string.bt_volume_up_up)
    val downDownTitle = stringResource(R.string.bt_volume_down_down)
    val mixedTitle = stringResource(R.string.bt_volume_mixed)
    val holdUpTitle = stringResource(R.string.bt_volume_hold_up)
    val holdDownTitle = stringResource(R.string.bt_volume_hold_down)
    val headsetOnlyTitle = stringResource(R.string.bt_volume_headset_only)
    val screenOffTitle = stringResource(R.string.bt_volume_screen_off_only)
    val reserveEdgesTitle = stringResource(R.string.bt_volume_reserve_edges)
    val values = profile ?: HeadsetButtonProfile(name = headset?.name.orEmpty())
    val enabled = profile?.volumeGestures == true
    val gestures = listOf(
        VolumeGestureRow(VolumeGesture.UP_UP, upUpTitle, R.string.bt_volume_up_up_desc, values.volumeUpUpAction),
        VolumeGestureRow(
            VolumeGesture.DOWN_DOWN,
            downDownTitle,
            R.string.bt_volume_down_down_desc,
            values.volumeDownDownAction,
        ),
        VolumeGestureRow(VolumeGesture.MIXED, mixedTitle, R.string.bt_volume_mixed_desc, values.volumeMixedAction),
        VolumeGestureRow(VolumeGesture.HOLD_UP, holdUpTitle, R.string.bt_volume_hold_desc, values.volumeHoldUpAction),
        VolumeGestureRow(
            VolumeGesture.HOLD_DOWN,
            holdDownTitle,
            R.string.bt_volume_hold_desc,
            values.volumeHoldDownAction,
        ),
    )
    val assigned = gestures.count { PressAction.of(it.action) != PressAction.NONE }

    ExpandableSettingsCard(
        title = stringResource(R.string.bt_volume_gestures),
        summary = when {
            headset == null && needsPermission -> stringResource(R.string.bt_grant_access_desc)
            headset == null -> stringResource(R.string.bt_volume_gestures_no_headset)
            enabled -> pluralStringResource(R.plurals.bt_volume_gestures_summary, assigned, headset.name, assigned)
            else -> stringResource(R.string.bt_volume_gestures_desc)
        },
        icon = lucide(Lucide.drawable.lucide_ic_volume_2),
        innerTitles = listOf(
            upUpTitle,
            downDownTitle,
            mixedTitle,
            holdUpTitle,
            holdDownTitle,
            headsetOnlyTitle,
            screenOffTitle,
            reserveEdgesTitle,
        ),
        checked = if (headset == null) null else enabled,
        onCheckedChange = onToggle,
    ) {
        Text(
            text = stringResource(R.string.bt_volume_gestures_explainer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        if (headset != null) {
            VolumeGestureControls(
                gestures = gestures,
                values = values,
                headsetOnlyTitle = headsetOnlyTitle,
                screenOffTitle = screenOffTitle,
                reserveEdgesTitle = reserveEdgesTitle,
                onHeadsetOnly = onHeadsetOnly,
                onScreenOffOnly = onScreenOffOnly,
                onReserveEdges = onReserveEdges,
                onAction = onAction,
            )
        }
    }
}

@Composable
private fun VolumeGestureControls(
    gestures: List<VolumeGestureRow>,
    values: HeadsetButtonProfile,
    headsetOnlyTitle: String,
    screenOffTitle: String,
    reserveEdgesTitle: String,
    onHeadsetOnly: (Boolean) -> Unit,
    onScreenOffOnly: (Boolean) -> Unit,
    onReserveEdges: (Boolean) -> Unit,
    onAction: (VolumeGesture, String) -> Unit,
) {
    Column {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            gestures.forEachIndexed { index, row ->
                PressActionRow(
                    title = row.title,
                    glyph = PressGlyph.of(row.gesture),
                    action = PressAction.of(row.action),
                    shape = segmentShape(index, gestures.size),
                    container = MaterialTheme.colorScheme.surfaceContainerHigh,
                    choices = PressAction.VOLUME_CHOICES,
                    sheetSubtitle = stringResource(row.description),
                    onSelect = { onAction(row.gesture, it) },
                )
            }
        }
        Spacer(modifier = Modifier.size(8.dp))
        SwitchSettingsTile(
            title = headsetOnlyTitle,
            subtitle = stringResource(
                if (values.volumeHeadsetOnly) {
                    R.string.bt_volume_headset_only_desc
                } else {
                    R.string.bt_volume_headset_only_desc_off
                },
            ),
            icon = lucide(Lucide.drawable.lucide_ic_headphones),
            checked = values.volumeHeadsetOnly,
            onCheckedChange = onHeadsetOnly,
        )
        SwitchSettingsTile(
            title = screenOffTitle,
            subtitle = stringResource(
                if (values.volumeScreenOffOnly) {
                    R.string.bt_volume_screen_off_only_desc
                } else {
                    R.string.bt_volume_screen_off_only_desc_off
                },
            ),
            icon = lucide(Lucide.drawable.lucide_ic_moon),
            checked = values.volumeScreenOffOnly,
            onCheckedChange = onScreenOffOnly,
        )
        SwitchSettingsTile(
            title = reserveEdgesTitle,
            subtitle = stringResource(
                if (values.volumeReserveEdges) {
                    R.string.bt_volume_reserve_edges_desc
                } else {
                    R.string.bt_volume_reserve_edges_desc_off
                },
            ),
            icon = lucide(Lucide.drawable.lucide_ic_fold_vertical),
            checked = values.volumeReserveEdges,
            onCheckedChange = onReserveEdges,
        )
    }
}

private class VolumeGestureRow(
    val gesture: VolumeGesture,
    val title: String,
    @param:StringRes val description: Int,
    val action: String,
)

/** Lists already paired devices: a profile is found again only by the MAC the connection broadcast carries. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PairedDeviceSheet(
    known: Set<String>,
    connectedAddress: String?,
    onDismiss: () -> Unit,
    onPick: (name: String, address: String) -> Unit,
) {
    val context = LocalContext.current
    val devices = remember(known) { pairedDevices(context).filterNot { it.address in known } }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = rememberSheetCloser(state, onDismiss)

    KitsuBottomSheet(onDismiss = onDismiss, sheetState = state) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        ) {
            SheetTitle(stringResource(R.string.bt_pick_device_title))
            Text(
                text = stringResource(R.string.bt_pick_device_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            Spacer(modifier = Modifier.size(12.dp))
            if (devices.isEmpty()) {
                EmptyState(
                    icon = lucide(Lucide.drawable.lucide_ic_bluetooth_searching),
                    message = stringResource(R.string.bt_pick_device_empty),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                devices.forEachIndexed { index, device ->
                    PairedDeviceRow(
                        device = device,
                        connected = device.address == connectedAddress,
                        shape = segmentShape(index, devices.size),
                        onClick = {
                            onPick(device.name, device.address)
                            close()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PairedDeviceRow(device: PairedDevice, connected: Boolean, shape: Shape, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(device.icon),
            contentDescription = null,
            tint = if (device.isAudio) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = device.address,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (connected) NowBadge()
    }
}

private data class PairedDevice(
    val name: String,
    val address: String,
    @param:DrawableRes val icon: Int,
    val isAudio: Boolean,
)

/** Empty whenever BLUETOOTH_CONNECT was declined; the sheet then says so. */
private fun pairedDevices(context: Context): List<PairedDevice> {
    val manager = context.getSystemService(BluetoothManager::class.java) ?: return emptyList()
    return try {
        manager.adapter?.bondedDevices.orEmpty()
            .map { device ->
                val bluetoothClass = device.bluetoothClass
                PairedDevice(
                    name = device.name ?: device.address,
                    address = device.address,
                    icon = iconFor(bluetoothClass),
                    isAudio = bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO,
                )
            }
            .sortedWith(compareByDescending<PairedDevice> { it.isAudio }.thenBy { it.name.lowercase() })
    } catch (_: SecurityException) {
        emptyList()
    }
}

@DrawableRes
private fun iconFor(bluetoothClass: BluetoothClass?): Int = when (bluetoothClass?.majorDeviceClass) {
    BluetoothClass.Device.Major.AUDIO_VIDEO -> when (bluetoothClass.deviceClass) {
        BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER,
        BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO,
        BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
        -> Lucide.drawable.lucide_ic_speaker

        BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> Lucide.drawable.lucide_ic_car

        else -> Lucide.drawable.lucide_ic_headphones
    }

    BluetoothClass.Device.Major.WEARABLE -> Lucide.drawable.lucide_ic_watch

    BluetoothClass.Device.Major.PHONE -> Lucide.drawable.lucide_ic_smartphone

    BluetoothClass.Device.Major.COMPUTER -> Lucide.drawable.lucide_ic_laptop

    BluetoothClass.Device.Major.PERIPHERAL -> Lucide.drawable.lucide_ic_keyboard

    else -> Lucide.drawable.lucide_ic_bluetooth
}

private const val RESUME = "resume"
private const val NEVER = "never"
private const val BUILT_IN_OUTPUTS = 3
private const val PRESS_ROWS = 4

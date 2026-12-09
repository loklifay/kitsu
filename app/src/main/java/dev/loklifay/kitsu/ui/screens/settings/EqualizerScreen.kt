package dev.loklifay.kitsu.ui.screens.settings

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.service.AudioDspConfig
import dev.loklifay.kitsu.domain.service.AudioEffectAvailability
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.DeviceProfileLimits
import dev.loklifay.kitsu.domain.service.OutputTemplate
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.ToastManager
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberSheetCloser
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.OutputModeTile
import dev.loklifay.kitsu.ui.screens.settings.components.ParametricEqEditor
import dev.loklifay.kitsu.ui.screens.settings.components.ProcessingOffNotice
import dev.loklifay.kitsu.ui.screens.settings.components.SavePresetDialog
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SignalPathSheet
import dev.loklifay.kitsu.ui.screens.settings.components.SingleChoiceSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.inertUnless
import dev.loklifay.kitsu.ui.screens.settings.components.processingOutputLabel
import dev.loklifay.kitsu.ui.viewmodels.CurveFileResult
import dev.loklifay.kitsu.ui.viewmodels.EqualizerViewModel
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(onNavigateBack: () -> Unit = {}, viewModel: EqualizerViewModel = hiltViewModel()) {
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val levels by viewModel.bandLevels.collectAsStateWithLifecycle()
    val bands by viewModel.parametricBands.collectAsStateWithLifecycle()
    val attached by viewModel.effectsAttached.collectAsStateWithLifecycle()
    val available by viewModel.effectAvailability.collectAsStateWithLifecycle()
    val external by viewModel.externalEqualizer.collectAsStateWithLifecycle()
    val enabled = profile?.isActive == true
    val parametric = profile?.eqMode == AudioEffectsService.EQ_MODE_PARAMETRIC
    val outputMode = OutputMode.fromKey(profile?.outputMode)
    val processes = outputMode.processes
    var selectedBand by rememberSaveable { mutableIntStateOf(0) }
    var savingPreset by rememberSaveable { mutableStateOf(false) }
    var showingSignalPath by rememberSaveable { mutableStateOf(false) }
    var choosingTemplate by rememberSaveable { mutableStateOf(false) }
    val userPresets by viewModel.userPresetNames.collectAsStateWithLifecycle()
    val autoEq by viewModel.autoEqCorrection.collectAsStateWithLifecycle()
    // The slider's label is a plain lambda, so its three strings are resolved through the context.
    val context = LocalContext.current
    val resources = LocalResources.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(CURVE_MIME_TYPE),
    ) { uri -> uri?.let(viewModel::exportCurve) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importCurve)
    }
    LaunchedEffect(Unit) {
        viewModel.probeResults.collect { found ->
            ToastManager.show(probeMessage(context, found), ToastType.INFO)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.templateResults.collect { applied ->
            ToastManager.undoable(
                message = resources.getString(
                    R.string.output_template_applied,
                    templateLabel(context, applied.template),
                ),
                undoDescription = resources.getString(R.string.action_undo),
                onUndo = { viewModel.restore(applied.previous) },
            )
        }
    }
    LaunchedEffect(Unit) {
        viewModel.curveFileResults.collect { result ->
            when (result) {
                is CurveFileResult.Exported ->
                    ToastManager.show(resources.getString(R.string.eq_curve_exported), ToastType.SUCCESS)

                is CurveFileResult.Imported -> ToastManager.show(
                    resources.getString(R.string.eq_curve_imported, result.name.ifBlank { curveFileName(context) }),
                    ToastType.SUCCESS,
                )

                is CurveFileResult.Failed ->
                    ToastManager.show(resources.getString(R.string.eq_curve_failed), ToastType.ERROR)
            }
        }
    }

    SettingsScaffold(
        title = profile?.let { outputLabel(it) } ?: stringResource(R.string.eq_title),
        onNavigateBack = onNavigateBack,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.output_profile)) {
                SwitchSettingsTile(
                    title = stringResource(R.string.eq_enable),
                    icon = lucide(Lucide.drawable.lucide_ic_sliders_vertical),
                    subtitle = stringResource(if (enabled) R.string.eq_enable_desc else R.string.eq_enable_desc_off),
                    checked = enabled,
                    onCheckedChange = { active -> viewModel.updateProfile { it.copy(isActive = active) } },
                )
                NestedSettings(visible = enabled) {
                    OutputModeTile(
                        title = stringResource(R.string.output_mode),
                        selected = outputMode,
                        onSelect = viewModel::setOutputMode,
                    )
                }
                SettingsTile(
                    title = stringResource(R.string.signal_path),
                    icon = lucide(Lucide.drawable.lucide_ic_route),
                    subtitle = stringResource(R.string.signal_path_desc),
                    onClick = { showingSignalPath = true },
                )
                SettingsTile(
                    title = stringResource(R.string.output_template),
                    icon = lucide(Lucide.drawable.lucide_ic_layout_template),
                    subtitle = stringResource(R.string.output_template_desc),
                    onClick = { choosingTemplate = true },
                )
            }
        }

        item {
            NestedSettings(visible = enabled) {
                OutputPlaybackSection(
                    profile = profile,
                    outputMode = outputMode,
                    onReplayGainChange = viewModel::setReplayGainOverride,
                    onProcessingOutputChange = viewModel::setProcessingOutputOverride,
                    onCrossfadeChange = { allowed -> viewModel.updateProfile { it.copy(allowsCrossfade = allowed) } },
                )
            }
        }

        if (enabled && !processes) {
            item {
                ProcessingOffNotice(
                    mode = outputMode,
                    onRestore = { viewModel.setOutputMode(OutputMode.PROCESSING) },
                )
            }
        }

        item {
            NestedSettings(visible = enabled) {
                SettingsSection(
                    title = stringResource(R.string.eq_title),
                    modifier = Modifier.inertUnless(processes),
                ) {
                    // The graphic equalizer needs a device engine and a live audio session; the app's own
                    // filters need neither.
                    val graphicIssue = when {
                        external -> R.string.eq_external_holds_session
                        parametric -> null
                        !available.equalizer -> R.string.eq_no_platform_equalizer
                        !attached -> R.string.eq_not_attached
                        else -> null
                    }
                    graphicIssue?.let { message ->
                        Text(
                            text = stringResource(message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }

                    SingleChoiceSettingsTile(
                        title = stringResource(R.string.eq_mode),
                        icon = lucide(Lucide.drawable.lucide_ic_settings_2),
                        subtitle = if (parametric) stringResource(R.string.eq_mode_parametric_desc) else null,
                        selectedKey = profile?.eqMode ?: AudioEffectsService.EQ_MODE_GRAPHIC,
                        options = listOf(
                            AudioEffectsService.EQ_MODE_GRAPHIC to stringResource(R.string.eq_mode_graphic),
                            AudioEffectsService.EQ_MODE_PARAMETRIC to stringResource(R.string.eq_mode_parametric),
                        ),
                        onSelect = viewModel::setEqMode,
                    )
                    SingleChoiceSettingsTile(
                        title = stringResource(R.string.eq_preset),
                        icon = lucide(Lucide.drawable.lucide_ic_list),
                        selectedKey = profile?.eqPreset ?: "",
                        options = viewModel.builtInPresetNames.map { it to it } +
                            userPresets.map { it to it } +
                            (AudioEffectsService.CUSTOM_PRESET to stringResource(R.string.eq_preset_custom)),
                        onSelect = viewModel::selectPreset,
                    )
                }
            }
        }

        item {
            NestedSettings(visible = enabled && !parametric, modifier = Modifier.inertUnless(processes)) {
                BandSliders(
                    frequencies = viewModel.frequencies,
                    levels = levels,
                    onLevelChange = viewModel::setBandLevel,
                )
                SettingsTile(
                    title = stringResource(R.string.eq_reset_bands),
                    icon = lucide(Lucide.drawable.lucide_ic_undo_2),
                    onClick = viewModel::resetBands,
                )
            }
        }

        item {
            NestedSettings(visible = enabled && parametric, modifier = Modifier.inertUnless(processes)) {
                ParametricEqEditor(
                    caption = autoEq?.let { correction ->
                        val caption = if (correction.modified) {
                            R.string.eq_autoeq_caption_modified
                        } else {
                            R.string.eq_autoeq_caption
                        }
                        stringResource(caption, correction.model)
                    },
                    bands = bands,
                    selectedIndex = selectedBand.coerceIn(0, (bands.size - 1).coerceAtLeast(0)),
                    onSelectBand = { selectedBand = it },
                    onBandChange = viewModel::updateBand,
                    onAddBand = {
                        viewModel.addBand()
                        selectedBand = bands.size
                    },
                    onRemoveBand = {
                        viewModel.removeBand(it)
                        selectedBand = 0
                    },
                    onResetBands = {
                        viewModel.resetBands()
                        selectedBand = 0
                    },
                )
            }
        }

        item {
            NestedSettings(visible = enabled, modifier = Modifier.inertUnless(processes)) {
                SettingsSection(title = stringResource(R.string.eq_channels)) {
                    SwitchSettingsTile(
                        title = stringResource(R.string.eq_mono),
                        icon = lucide(Lucide.drawable.lucide_ic_merge),
                        subtitle = stringResource(R.string.eq_mono_desc),
                        checked = profile?.monoOutput == true,
                        onCheckedChange = { mono -> viewModel.updateProfile { it.copy(monoOutput = mono) } },
                    )
                    SliderSettingsTile(
                        title = stringResource(R.string.eq_balance),
                        icon = lucide(Lucide.drawable.lucide_ic_scale),
                        value = (profile?.balance ?: 0).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(balance = value.roundToInt()) }
                        },
                        valueRange = AudioDspConfig.MIN_BALANCE.toFloat()..AudioDspConfig.MAX_BALANCE.toFloat(),
                        valueLabel = { balanceLabel(context, it.roundToInt()) },
                    )
                    if (profile?.deviceAddress?.let(AudioEffectsService::crossfeedApplies) == true) {
                        SingleChoiceSettingsTile(
                            title = stringResource(R.string.eq_crossfeed),
                            icon = lucide(Lucide.drawable.lucide_ic_arrow_right_left),
                            subtitle = stringResource(R.string.eq_crossfeed_desc),
                            selectedKey = CrossfeedPreset.fromKey(profile?.crossfeed).key,
                            options = CrossfeedPreset.entries.map { it.key to crossfeedLabel(it) },
                            onSelect = { key -> viewModel.updateProfile { it.copy(crossfeed = key) } },
                        )
                    }
                }
            }
        }

        item {
            NestedSettings(visible = enabled) {
                SettingsSection(title = stringResource(R.string.eq_output)) {
                    SliderSettingsTile(
                        modifier = Modifier.inertUnless(processes),
                        title = stringResource(R.string.eq_output_gain),
                        icon = lucide(Lucide.drawable.lucide_ic_volume_1),
                        subtitle = stringResource(R.string.eq_output_gain_desc),
                        value = (profile?.outputGain ?: AudioDspConfig.MAX_GAIN_PERCENT).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(outputGain = value.roundToInt()) }
                        },
                        valueRange = 0f..AudioDspConfig.MAX_GAIN_PERCENT.toFloat(),
                        valueLabel = { "${it.roundToInt()}%" },
                    )
                    SliderSettingsTile(
                        title = stringResource(R.string.eq_speed),
                        icon = lucide(Lucide.drawable.lucide_ic_gauge),
                        subtitle = stringResource(R.string.eq_speed_desc),
                        value = (profile?.playbackSpeed ?: DeviceProfileLimits.DEFAULT_SPEED_PERCENT).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(playbackSpeed = value.roundToInt()) }
                        },
                        valueRange = SPEED_RANGE,
                        valueLabel = { "${it.roundToInt()}%" },
                    )
                    val msUnit = stringResource(R.string.bt_ms)
                    SliderSettingsTile(
                        title = stringResource(R.string.bt_audio_delay),
                        icon = lucide(Lucide.drawable.lucide_ic_timer),
                        subtitle = stringResource(R.string.bt_audio_delay_desc),
                        value = (profile?.bluetoothDelayMs ?: 0).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(bluetoothDelayMs = value.roundToInt()) }
                        },
                        valueRange = DELAY_RANGE,
                        steps = DELAY_STEPS,
                        valueLabel = { "${it.roundToInt()} $msUnit" },
                    )
                }
            }
        }

        item {
            NestedSettings(visible = enabled, modifier = Modifier.inertUnless(processes)) {
                SettingsSection(title = stringResource(R.string.eq_effects)) {
                    // Without an engine the app's own filters drive the slider; only the subtitle changes.
                    SliderSettingsTile(
                        title = stringResource(R.string.eq_bass_boost),
                        icon = lucide(Lucide.drawable.lucide_ic_speaker),
                        subtitle = stringResource(R.string.eq_builtin_effect).takeIf { !available.bassBoost },
                        value = (profile?.bassBoost ?: 0).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(bassBoost = value.roundToInt()) }
                        },
                        valueRange = 0f..DeviceProfileLimits.MAX_STRENGTH.toFloat(),
                        valueLabel = { percentLabel(it) },
                    )
                    SliderSettingsTile(
                        title = stringResource(R.string.eq_virtualizer),
                        icon = lucide(Lucide.drawable.lucide_ic_headphones),
                        subtitle = if (available.virtualizer) {
                            stringResource(R.string.eq_virtualizer_desc)
                        } else {
                            stringResource(R.string.eq_builtin_effect)
                        },
                        value = (profile?.virtualizer ?: 0).toFloat(),
                        onValueChange = { value ->
                            viewModel.updateProfile { it.copy(virtualizer = value.roundToInt()) }
                        },
                        valueRange = 0f..DeviceProfileLimits.MAX_STRENGTH.toFloat(),
                        valueLabel = { percentLabel(it) },
                    )
                    SettingsTile(
                        title = stringResource(R.string.eq_probe_engines),
                        icon = lucide(Lucide.drawable.lucide_ic_scan_search),
                        subtitle = stringResource(R.string.eq_probe_engines_desc),
                        onClick = { viewModel.probeEngines() },
                    )
                }
            }
        }

        item {
            NestedSettings(visible = enabled) {
                SettingsSection(title = stringResource(R.string.eq_curve_section)) {
                    SettingsTile(
                        title = stringResource(R.string.eq_preset_save),
                        icon = lucide(Lucide.drawable.lucide_ic_save),
                        onClick = { savingPreset = true },
                    )
                    profile?.eqPreset?.takeIf { it in userPresets }?.let { name ->
                        SettingsTile(
                            title = stringResource(R.string.eq_preset_delete, name),
                            icon = lucide(Lucide.drawable.lucide_ic_trash_2),
                            onClick = { viewModel.deletePreset(name) },
                        )
                    }
                    SettingsTile(
                        title = stringResource(R.string.eq_curve_export),
                        icon = lucide(Lucide.drawable.lucide_ic_upload),
                        subtitle = stringResource(R.string.eq_curve_export_desc),
                        onClick = { exportLauncher.launch(curveFileName(context)) },
                    )
                    SettingsTile(
                        title = stringResource(R.string.eq_curve_import),
                        icon = lucide(Lucide.drawable.lucide_ic_download),
                        subtitle = stringResource(R.string.eq_curve_import_desc),
                        onClick = { importLauncher.launch(CURVE_IMPORT_MIME_TYPES) },
                    )
                }
            }
        }

        if (viewModel.dynamicsAvailable) {
            item {
                NestedSettings(visible = enabled, modifier = Modifier.inertUnless(processes)) {
                    SettingsSection(title = stringResource(R.string.eq_dynamics)) {
                        SwitchSettingsTile(
                            title = stringResource(R.string.eq_dynamics_enable),
                            icon = lucide(Lucide.drawable.lucide_ic_activity),
                            subtitle = stringResource(R.string.eq_dynamics_desc),
                            checked = profile?.dynamicsEnabled == true,
                            onCheckedChange = { on -> viewModel.updateProfile { it.copy(dynamicsEnabled = on) } },
                        )
                        NestedSettings(visible = profile?.dynamicsEnabled == true) {
                            SingleChoiceSettingsTile(
                                title = stringResource(R.string.eq_dynamics_preset),
                                icon = lucide(Lucide.drawable.lucide_ic_list_checks),
                                selectedKey = profile?.dynamicsPreset ?: "",
                                options = viewModel.dynamicsPresetNames.map { it to dynamicsLabel(it) },
                                onSelect = viewModel::selectDynamicsPreset,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showingSignalPath) SignalPathSheet(onDismiss = { showingSignalPath = false })
    if (choosingTemplate) {
        TemplateSheet(onDismiss = { choosingTemplate = false }, onPick = viewModel::applyTemplate)
    }

    if (savingPreset) {
        SavePresetDialog(
            initialName = profile?.eqPreset?.takeIf { it in userPresets }.orEmpty(),
            isNameAllowed = viewModel::isPresetNameAllowed,
            onDismiss = { savingPreset = false },
            onConfirm = { name ->
                viewModel.savePreset(name)
                savingPreset = false
            },
        )
    }
}

/** The output playing now: its profile's name, else what its address stands for. */
@Composable
fun activeOutputLabel(address: String, profile: DeviceProfileEntity?): String = profile?.let { outputLabel(it) }
    ?: when (address) {
        AudioEffectsService.SPEAKER_ADDRESS -> stringResource(R.string.bt_speaker)
        AudioEffectsService.WIRED_ADDRESS -> stringResource(R.string.bt_wired_headphones)
        AudioEffectsService.USB_ADDRESS -> stringResource(R.string.bt_usb_dac)
        else -> address
    }

/** Built-in outputs carry no stored name so they can follow the interface language. */
@Composable
fun outputLabel(profile: DeviceProfileEntity): String = when {
    profile.deviceAddress == AudioEffectsService.SPEAKER_ADDRESS -> stringResource(R.string.bt_speaker)
    profile.deviceAddress == AudioEffectsService.WIRED_ADDRESS -> stringResource(R.string.bt_wired_headphones)
    profile.deviceAddress == AudioEffectsService.USB_ADDRESS -> stringResource(R.string.bt_usb_dac)
    profile.name.isNotBlank() -> profile.name
    else -> profile.deviceAddress
}

/** ReplayGain, the processing output and crossfade as this output wants them, over the playback settings. */
@Composable
private fun OutputPlaybackSection(
    profile: DeviceProfileEntity?,
    outputMode: OutputMode,
    onReplayGainChange: (String) -> Unit,
    onProcessingOutputChange: (String) -> Unit,
    onCrossfadeChange: (Boolean) -> Unit,
) {
    val pure = outputMode == OutputMode.PURE
    val battery = outputMode == OutputMode.BATTERY
    SettingsSection(title = stringResource(R.string.output_playback)) {
        SingleChoiceSettingsTile(
            title = stringResource(R.string.playback_normalization),
            icon = lucide(Lucide.drawable.lucide_ic_volume_2),
            subtitle = stringResource(if (pure) R.string.output_replay_gain_pure else R.string.output_replay_gain_desc),
            selectedKey = profile?.replayGainMode.orEmpty(),
            options = listOf(
                "" to stringResource(R.string.output_follow_settings),
                ReplayGainMode.OFF.key to stringResource(R.string.output_replay_gain_off),
                ReplayGainMode.TRACK.key to stringResource(R.string.replay_gain_track),
                ReplayGainMode.ALBUM.key to stringResource(R.string.replay_gain_album),
                ReplayGainMode.AUTO.key to stringResource(R.string.replay_gain_auto_short),
            ),
            enabled = !pure,
            onSelect = onReplayGainChange,
        )
        SingleChoiceSettingsTile(
            title = stringResource(R.string.processing_output),
            icon = lucide(Lucide.drawable.lucide_ic_audio_lines),
            subtitle = stringResource(
                if (pure) R.string.output_processing_output_pure else R.string.output_processing_output_desc,
            ),
            selectedKey = profile?.processingOutput.orEmpty(),
            options = listOf("" to stringResource(R.string.output_follow_settings)) +
                ProcessingOutput.entries.map { it.key to processingOutputLabel(it) },
            enabled = !pure,
            onSelect = onProcessingOutputChange,
        )
        val allows = profile?.allowsCrossfade != false
        SwitchSettingsTile(
            title = stringResource(R.string.playback_crossfade),
            icon = lucide(Lucide.drawable.lucide_ic_blend),
            subtitle = stringResource(
                when {
                    battery -> R.string.output_crossfade_battery
                    allows -> R.string.output_follow_settings
                    else -> R.string.output_crossfade_off_desc
                },
            ),
            checked = allows && !battery,
            enabled = !battery,
            onCheckedChange = onCrossfadeChange,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(onDismiss: () -> Unit, onPick: (OutputTemplate) -> Unit) {
    val context = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close = rememberSheetCloser(state, onDismiss)
    KitsuBottomSheet(onDismiss = onDismiss, sheetState = state) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.output_template))
            Text(
                text = stringResource(R.string.output_template_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            ActionGroup {
                OutputTemplate.entries.forEach { template ->
                    ActionRow(
                        icon = lucide(templateIcon(template)),
                        label = templateLabel(context, template),
                        subtitle = stringResource(templateDescription(template)),
                        onClick = {
                            onPick(template)
                            close()
                        },
                    )
                }
            }
        }
    }
}

private fun templateLabel(context: Context, template: OutputTemplate): String = context.getString(
    when (template) {
        OutputTemplate.CAR -> R.string.output_template_car
        OutputTemplate.PHONE_SPEAKER -> R.string.output_template_speaker
        OutputTemplate.USB_DAC -> R.string.output_template_usb
    },
)

private fun templateDescription(template: OutputTemplate): Int = when (template) {
    OutputTemplate.CAR -> R.string.output_template_car_desc
    OutputTemplate.PHONE_SPEAKER -> R.string.output_template_speaker_desc
    OutputTemplate.USB_DAC -> R.string.output_template_usb_desc
}

private fun templateIcon(template: OutputTemplate): Int = when (template) {
    OutputTemplate.CAR -> Lucide.drawable.lucide_ic_car_front
    OutputTemplate.PHONE_SPEAKER -> Lucide.drawable.lucide_ic_smartphone
    OutputTemplate.USB_DAC -> Lucide.drawable.lucide_ic_usb
}

@Composable
private fun dynamicsLabel(name: String) = stringResource(
    when (name) {
        "loudness" -> R.string.eq_dynamics_loudness
        "podcast" -> R.string.eq_dynamics_podcast
        "music" -> R.string.eq_dynamics_music
        "night_mode" -> R.string.eq_dynamics_night
        "cinema" -> R.string.eq_dynamics_cinema
        else -> R.string.eq_dynamics_default
    },
)

/** The file is named after the output it was taken from, which is what the user is looking for. */
private fun curveFileName(context: Context): String =
    context.getString(R.string.eq_title).replace(' ', '_') + CURVE_FILE_EXTENSION

@Composable
private fun crossfeedLabel(preset: CrossfeedPreset): String = stringResource(
    when (preset) {
        CrossfeedPreset.OFF -> R.string.eq_crossfeed_off
        CrossfeedPreset.DEFAULT -> R.string.eq_crossfeed_default
        CrossfeedPreset.CHU_MOY -> R.string.eq_crossfeed_chu_moy
        CrossfeedPreset.JAN_MEIER -> R.string.eq_crossfeed_jan_meier
    },
)

/** The balance reads as a side and a depth: a bare minus sign says nothing about which ear. */
private fun balanceLabel(context: Context, balance: Int): String = when {
    balance < 0 -> context.getString(R.string.eq_balance_left, -balance)
    balance > 0 -> context.getString(R.string.eq_balance_right, balance)
    else -> context.getString(R.string.eq_balance_center)
}

private fun percentLabel(value: Float) = "${value.roundToInt() * PERCENT / DeviceProfileLimits.MAX_STRENGTH}%"

/** What the engine probe found, named the way the sliders above are named. */
private fun probeMessage(context: Context, found: AudioEffectAvailability?): String {
    if (found == null) return context.getString(R.string.eq_probe_no_session)
    val engines = buildList {
        if (found.equalizer) add(context.getString(R.string.eq_title))
        if (found.bassBoost) add(context.getString(R.string.eq_bass_boost))
        if (found.virtualizer) add(context.getString(R.string.eq_virtualizer))
    }
    return if (engines.isEmpty()) {
        context.getString(R.string.eq_probe_none)
    } else {
        context.getString(R.string.eq_probe_found, engines.joinToString(", "))
    }
}

/** The ten bands as upright faders; Compose has no vertical slider, so a rotated one sits in a swapped-size box. */
@Composable
private fun BandSliders(frequencies: IntArray, levels: List<Int>, onLevelChange: (Int, Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        frequencies.forEachIndexed { index, frequency ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = gainLabel(levels.getOrElse(index) { 0 }),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VerticalSlider(
                    value = levels.getOrElse(index) { 0 }.toFloat(),
                    onValueChange = { onLevelChange(index, it.roundToInt()) },
                )
                Text(
                    text = frequencyLabel(frequency),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VerticalSlider(value: Float, onValueChange: (Float) -> Unit) {
    var live by remember(value) { mutableFloatStateOf(value) }
    Box(
        modifier = Modifier
            .width(SLIDER_TRACK_WIDTH)
            .height(SLIDER_LENGTH)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Slider(
            value = live,
            onValueChange = { live = it },
            onValueChangeFinished = { onValueChange(live) },
            valueRange = DeviceProfileLimits.MIN_LEVEL_MB.toFloat()..DeviceProfileLimits.MAX_LEVEL_MB.toFloat(),
            modifier = Modifier
                .graphicsLayer { rotationZ = -QUARTER_TURN }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        constraints.copy(
                            minWidth = constraints.minHeight,
                            maxWidth = constraints.maxHeight,
                            minHeight = constraints.minWidth,
                            maxHeight = constraints.maxWidth,
                        ),
                    )
                    layout(placeable.height, placeable.width) {
                        placeable.place(
                            x = -(placeable.width - placeable.height) / 2,
                            y = -(placeable.height - placeable.width) / 2,
                        )
                    }
                },
        )
    }
}

private fun gainLabel(levelMb: Int): String {
    val db = levelMb / MILLIBEL_PER_DB
    return if (db > 0) "+$db" else "$db"
}

private fun frequencyLabel(hz: Int) = if (hz >= HZ_PER_KHZ) "${hz / HZ_PER_KHZ}k" else "$hz"

private const val PERCENT = 100

/** Not a number, so selecting it cannot be mistaken for an offset. */

private const val CURVE_MIME_TYPE = "application/json"
private const val CURVE_FILE_EXTENSION = ".json"

/** What a document provider is likely to call a JSON file it did not write itself. */
private val CURVE_IMPORT_MIME_TYPES = arrayOf("application/json", "text/plain", "application/octet-stream")

private val SPEED_RANGE =
    DeviceProfileLimits.MIN_SPEED_PERCENT.toFloat()..DeviceProfileLimits.MAX_SPEED_PERCENT.toFloat()
private val DELAY_RANGE = -DeviceProfileLimits.MAX_DELAY_MS.toFloat()..DeviceProfileLimits.MAX_DELAY_MS.toFloat()

/** Fifty-millisecond detents across the ±500 ms the offset spans. */
private const val DELAY_STEPS = 19
private const val MILLIBEL_PER_DB = 100
private const val HZ_PER_KHZ = 1000
private const val QUARTER_TURN = 90f
private val SLIDER_TRACK_WIDTH = 40.dp
private val SLIDER_LENGTH = 160.dp

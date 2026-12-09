package dev.loklifay.kitsu.ui.screens.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.local.dao.LoudnessCoverage
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import dev.loklifay.kitsu.domain.service.LibraryPassProgress
import dev.loklifay.kitsu.ui.components.common.SlidingSegmentedControl
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.screens.loudness.LocalLoudnessTagWriting
import dev.loklifay.kitsu.ui.screens.settings.components.BackgroundPassTile
import dev.loklifay.kitsu.ui.screens.settings.components.CrossfadeEditor
import dev.loklifay.kitsu.ui.screens.settings.components.ExpandableSettingsCard
import dev.loklifay.kitsu.ui.screens.settings.components.InfoNote
import dev.loklifay.kitsu.ui.screens.settings.components.LoudnessIllustration
import dev.loklifay.kitsu.ui.screens.settings.components.NestedSettings
import dev.loklifay.kitsu.ui.screens.settings.components.OutputModeTile
import dev.loklifay.kitsu.ui.screens.settings.components.ProcessingOutputTile
import dev.loklifay.kitsu.ui.screens.settings.components.RulerSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SegmentedSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsScaffold
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsSection
import dev.loklifay.kitsu.ui.screens.settings.components.SettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SignalPathSheet
import dev.loklifay.kitsu.ui.screens.settings.components.SilenceIllustration
import dev.loklifay.kitsu.ui.screens.settings.components.SliderSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.SwitchSettingsTile
import dev.loklifay.kitsu.ui.screens.settings.components.processingOutputLabel
import dev.loklifay.kitsu.ui.viewmodels.ActiveOutputViewModel
import dev.loklifay.kitsu.ui.viewmodels.CrossfadeNote
import dev.loklifay.kitsu.ui.viewmodels.LoudnessViewModel
import dev.loklifay.kitsu.ui.viewmodels.PlaybackSettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.ReplayGainNote
import dev.loklifay.kitsu.ui.viewmodels.SettingsViewModel
import dev.loklifay.kitsu.ui.viewmodels.crossfadeNote
import dev.loklifay.kitsu.ui.viewmodels.processingOutputNote
import dev.loklifay.kitsu.ui.viewmodels.replayGainNote
import kotlin.math.roundToInt

val PLAYBACK_SETTINGS = settingsIndex(
    SettingsTarget.PLAYBACK,
    R.string.playback_normalization to "volume normalization leveling replay gain loudness",
    R.string.playback_crossfade to "crossfade transition",
    R.string.playback_pause_after_track to "pause after each track stop gapless",
    R.string.playback_skip_silence to "skip silence",
    R.string.playback_silence_threshold to "silence threshold",
    R.string.playback_rewind_interval to "rewind forward seek interval",
    R.string.playback_remember_position to "remember position resume",
    R.string.playback_replay_gain to "replay gain preamp pre-amp",
    R.string.replay_gain_untagged to "replay gain untagged files without tags",
    R.string.loudness_analysis_title to "loudness analysis measure ebu r128 lufs replay gain scan",
    R.string.loudness_source_title to "loudness source tags own measurement trust replay gain wrong",
    R.string.loudness_tags_title to "write loudness replay gain tags files r128 opus cue export",
    R.string.playback_external_equalizer to "external equalizer wavelet jamesdsp audio effect session",
    R.string.processing_output to "processing output float 16-bit dither tpdf noise shaping shibata hi-res bit depth",
    R.string.output_mode to "output mode processing pure hi-res float offload battery bit-perfect",
    R.string.signal_path to "signal path audio chain decoder format limiter clipping true peak look-ahead",
    R.string.crossfade_curve to "crossfade curve equal power linear",
    R.string.crossfade_mode to "crossfade mode smart album gapless shuffle",
    R.string.crossfade_seamless_joints to "crossfade seamless joint gapless mix live set folder",
    R.string.playback_forward_interval to "forward seek interval",
    R.string.playback_skip_buttons_seek to "skip buttons seek tap hold long press rewind previous next",
    R.string.playback_endless_shuffle to "endless shuffle infinite queue",
    R.string.playback_auto_similar to "auto play similar tracks radio",
    R.string.playback_multiple_queues to "multiple queues switcher",
    under = mapOf(
        R.string.crossfade_mode to R.string.playback_crossfade,
        R.string.crossfade_curve to R.string.playback_crossfade,
        R.string.crossfade_seamless_joints to R.string.playback_crossfade,
    ),
)

@Composable
fun PlaybackSettingsScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    playbackViewModel: PlaybackSettingsViewModel = hiltViewModel(),
    loudnessViewModel: LoudnessViewModel = hiltViewModel(),
    activeOutputViewModel: ActiveOutputViewModel = hiltViewModel(),
) {
    val playback by viewModel.playbackPreferences.collectAsStateWithLifecycle()
    val activeOutput by activeOutputViewModel.output.collectAsStateWithLifecycle()
    val loudnessPass by loudnessViewModel.pass.collectAsStateWithLifecycle()
    val loudnessCoverage by loudnessViewModel.coverage.collectAsStateWithLifecycle()
    val loudnessSource by loudnessViewModel.source.collectAsStateWithLifecycle()
    val tagWrite by loudnessViewModel.tagWrite.collectAsStateWithLifecycle()
    val tagWriting = LocalLoudnessTagWriting.current
    var showingSignalPath by rememberSaveable { mutableStateOf(false) }

    SettingsScaffold(
        title = stringResource(R.string.settings_playback),
        onNavigateBack = onNavigateBack,
        searchTarget = SettingsTarget.PLAYBACK,
    ) {
        item {
            SettingsSection(title = stringResource(R.string.playback_audio)) {
                OutputModeTile(
                    title = stringResource(R.string.output_mode),
                    selected = playback.outputMode,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.OUTPUT_MODE, it.key) },
                    footnote = stringResource(R.string.output_mode_default_note),
                )
                SettingsTile(
                    title = stringResource(R.string.signal_path),
                    icon = lucide(Lucide.drawable.lucide_ic_route),
                    subtitle = stringResource(R.string.signal_path_desc),
                    onClick = { showingSignalPath = true },
                )

                ReplayGainCard(
                    replayGain = playback.replayGain,
                    onModeChange = { viewModel.updatePreference(PreferenceKeys.REPLAY_GAIN_MODE, it.key) },
                    onPreampChange = { viewModel.updatePreference(PreferenceKeys.REPLAY_GAIN_PREAMP, it) },
                    onUntaggedChange = { viewModel.updatePreference(PreferenceKeys.REPLAY_GAIN_UNTAGGED, it) },
                    measurement = LoudnessMeasurementState(loudnessSource, loudnessPass, loudnessCoverage, tagWrite),
                    onSourceChange = { viewModel.updatePreference(PreferenceKeys.LOUDNESS_SOURCE, it.key) },
                    onToggleLoudnessPass = loudnessViewModel::togglePass,
                    onToggleTagWrite = tagWriting?.let { writing ->
                        { if (tagWrite.running) loudnessViewModel.stopTagWrite() else writing.writeAll() }
                    },
                )
                activeOutput.replayGainNote(playback.replayGain)?.let { note ->
                    InfoNote(replayGainNoteText(note, activeOutputLabel(activeOutput.address, activeOutput.profile)))
                }

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_external_equalizer),
                    icon = lucide(Lucide.drawable.lucide_ic_sliders_horizontal),
                    subtitle = stringResource(R.string.playback_external_equalizer_desc),
                    checked = playback.externalEqualizer,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.EXTERNAL_EQUALIZER, it)
                    },
                )
                ProcessingOutputTile(
                    title = stringResource(R.string.processing_output),
                    selected = playback.processingOutput,
                    onSelect = { viewModel.updatePreference(PreferenceKeys.PROCESSING_OUTPUT, it.key) },
                )
                activeOutput.processingOutputNote(playback.processingOutput)?.let { output ->
                    InfoNote(
                        stringResource(
                            R.string.processing_output_note_override,
                            activeOutputLabel(activeOutput.address, activeOutput.profile),
                            processingOutputLabel(output),
                        ),
                    )
                }
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.playback_transitions)) {
                CrossfadeEditor(
                    title = stringResource(R.string.playback_crossfade),
                    modeTitle = stringResource(R.string.crossfade_mode),
                    curveTitle = stringResource(R.string.crossfade_curve),
                    seamlessTitle = stringResource(R.string.crossfade_seamless_joints),
                    durationSec = playback.crossfadeDuration,
                    maxDurationSec = MAX_CROSSFADE_SEC,
                    mode = CrossfadeMode.fromKey(playback.crossfadeMode),
                    curve = FadeCurve.fromKey(playback.crossfadeCurve),
                    keepsSeamlessJoints = playback.crossfadeSeamlessJoints,
                    pausesAfterEachTrack = playback.pauseAfterEachTrack,
                    onDurationChange = {
                        viewModel.updatePreference(PreferenceKeys.CROSSFADE_DURATION, it)
                    },
                    onModeChange = {
                        viewModel.updatePreference(PreferenceKeys.CROSSFADE_MODE, it.key)
                    },
                    onSeamlessJointsChange = {
                        viewModel.updatePreference(PreferenceKeys.CROSSFADE_SEAMLESS_JOINTS, it)
                    },
                    // Stored inverted, as the switch below does.
                    onStopPausing = { viewModel.updatePreference(PreferenceKeys.GAPLESS_PLAYBACK, true) },
                    onCurveChange = {
                        viewModel.updatePreference(PreferenceKeys.CROSSFADE_CURVE, it.key)
                    },
                    onPreview = playbackViewModel::previewCrossfade,
                    onTick = viewModel::tick,
                )
                val crossfades = playback.crossfadeDuration > 0 && !playback.pauseAfterEachTrack
                activeOutput.crossfadeNote(crossfades)?.let { note ->
                    val output = activeOutputLabel(activeOutput.address, activeOutput.profile)
                    InfoNote(
                        stringResource(
                            when (note) {
                                CrossfadeNote.BATTERY -> R.string.crossfade_note_battery
                                CrossfadeNote.OUTPUT_OFF -> R.string.crossfade_note_output_off
                            },
                            output,
                        ),
                    )
                }

                SkipSilenceCard(
                    mode = playback.skipSilence,
                    thresholdDb = playback.silenceThreshold,
                    onModeChange = { viewModel.updatePreference(PreferenceKeys.SKIP_SILENCE, it) },
                    onThresholdChange = { viewModel.updatePreference(PreferenceKeys.SILENCE_THRESHOLD, it) },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_pause_after_track),
                    icon = lucide(Lucide.drawable.lucide_ic_circle_pause),
                    subtitle = stringResource(
                        if (playback.pauseAfterEachTrack) {
                            R.string.playback_pause_after_track_desc
                        } else {
                            R.string.playback_pause_after_track_desc_off
                        },
                    ),
                    checked = playback.pauseAfterEachTrack,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.GAPLESS_PLAYBACK, !it)
                    },
                )
            }
        }

        item {
            SettingsSection(title = stringResource(R.string.playback_controls)) {
                val resources = LocalContext.current.resources
                val seconds = { value: Int -> resources.getString(R.string.unit_seconds_value, value) }
                RulerSettingsTile(
                    title = stringResource(R.string.playback_rewind_interval),
                    icon = lucide(Lucide.drawable.lucide_ic_rotate_ccw),
                    range = SEEK_INTERVAL_RANGE,
                    value = playback.rewindInterval,
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.REWIND_INTERVAL, it) },
                    valueText = seconds,
                    onTick = viewModel::tick,
                )

                RulerSettingsTile(
                    title = stringResource(R.string.playback_forward_interval),
                    icon = lucide(Lucide.drawable.lucide_ic_rotate_cw),
                    range = SEEK_INTERVAL_RANGE,
                    value = playback.forwardInterval,
                    onValueChange = { viewModel.updatePreference(PreferenceKeys.FORWARD_INTERVAL, it) },
                    valueText = seconds,
                    onTick = viewModel::tick,
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_skip_buttons_seek),
                    icon = lucide(Lucide.drawable.lucide_ic_skip_forward),
                    subtitle = stringResource(
                        if (playback.skipButtonsSeek) {
                            R.string.playback_skip_buttons_seek_desc
                        } else {
                            R.string.playback_skip_buttons_seek_desc_off
                        },
                    ),
                    checked = playback.skipButtonsSeek,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SKIP_BUTTONS_SEEK, it)
                    },
                )

                RememberPositionSettings(
                    minutes = playback.rememberPosition,
                    onChange = { viewModel.updatePreference(PreferenceKeys.REMEMBER_POSITION, it) },
                    onTick = viewModel::tick,
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_endless_shuffle),
                    icon = lucide(Lucide.drawable.lucide_ic_infinity),
                    subtitle = stringResource(
                        if (playback.shuffleEndless) {
                            R.string.playback_endless_shuffle_desc
                        } else {
                            R.string.playback_endless_shuffle_desc_off
                        },
                    ),
                    checked = playback.shuffleEndless,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.SHUFFLE_ENDLESS, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_auto_similar),
                    icon = lucide(Lucide.drawable.lucide_ic_sparkles),
                    subtitle = stringResource(
                        if (playback.autoPlaySimilar) {
                            R.string.playback_auto_similar_desc
                        } else {
                            R.string.playback_auto_similar_desc_off
                        },
                    ),
                    checked = playback.autoPlaySimilar,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.AUTO_PLAY_SIMILAR, it)
                    },
                )

                SwitchSettingsTile(
                    title = stringResource(R.string.playback_multiple_queues),
                    icon = lucide(Lucide.drawable.lucide_ic_list_music),
                    subtitle = stringResource(
                        if (playback.multipleQueues) {
                            R.string.playback_multiple_queues_desc
                        } else {
                            R.string.playback_multiple_queues_desc_off
                        },
                    ),
                    checked = playback.multipleQueues,
                    onCheckedChange = {
                        viewModel.updatePreference(PreferenceKeys.MULTIPLE_QUEUES, it)
                    },
                )
            }
        }
    }

    if (showingSignalPath) SignalPathSheet(onDismiss = { showingSignalPath = false })
}

@Composable
private fun replayGainNoteText(note: ReplayGainNote, output: String): String = when (note) {
    is ReplayGainNote.Override -> stringResource(
        R.string.replay_gain_note_override,
        output,
        stringResource(
            when (note.mode) {
                ReplayGainMode.OFF -> R.string.output_replay_gain_off
                ReplayGainMode.TRACK -> R.string.replay_gain_track
                ReplayGainMode.ALBUM -> R.string.replay_gain_album
                ReplayGainMode.AUTO -> R.string.replay_gain_auto_short
            },
        ),
    )

    ReplayGainNote.Pure -> stringResource(R.string.replay_gain_note_pure, output)

    ReplayGainNote.Volume -> stringResource(R.string.replay_gain_note_volume, output)
}

/** Kitsu's own measurement as the levelling card shows it: what it trusts, the pass, and the tag write. */
private data class LoudnessMeasurementState(
    val source: LoudnessSource,
    val pass: LibraryPassProgress.State,
    val coverage: LoudnessCoverage,
    val tagWrite: LibraryPassProgress.State,
)

/** Normalization in one card; [onToggleTagWrite] is null where no host can write tags. */
@Composable
private fun ReplayGainCard(
    replayGain: ReplayGainSettings,
    onModeChange: (ReplayGainMode) -> Unit,
    onPreampChange: (Int) -> Unit,
    onUntaggedChange: (Int) -> Unit,
    measurement: LoudnessMeasurementState,
    onSourceChange: (LoudnessSource) -> Unit,
    onToggleLoudnessPass: () -> Unit,
    onToggleTagWrite: (() -> Unit)?,
) {
    val mode = replayGain.mode
    val dbLabel = stringResource(R.string.unit_db)
    val modes = listOf(ReplayGainMode.TRACK, ReplayGainMode.ALBUM, ReplayGainMode.AUTO)
    val modeLabels = listOf(
        stringResource(R.string.replay_gain_track),
        stringResource(R.string.replay_gain_album),
        stringResource(R.string.replay_gain_auto_short),
    )
    val preampTitle = stringResource(R.string.playback_replay_gain)
    val untaggedTitle = stringResource(R.string.replay_gain_untagged)
    val analysisTitle = stringResource(R.string.loudness_analysis_title)
    val sourceTitle = stringResource(R.string.loudness_source_title)
    val tagsTitle = stringResource(R.string.loudness_tags_title)
    val on = mode != ReplayGainMode.OFF

    ExpandableSettingsCard(
        title = stringResource(R.string.playback_normalization),
        summary = if (on) {
            "${modeLabels[modes.indexOf(mode)]} · ${signedDb(replayGain.preampDb, dbLabel)}"
        } else {
            stringResource(R.string.replay_gain_desc)
        },
        icon = lucide(Lucide.drawable.lucide_ic_volume_2),
        innerTitles = listOf(preampTitle, untaggedTitle, sourceTitle, analysisTitle, tagsTitle),
        checked = on,
        onCheckedChange = { onModeChange(if (it) ReplayGainMode.AUTO else ReplayGainMode.OFF) },
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            SlidingSegmentedControl(
                options = modeLabels,
                selectedIndex = modes.indexOf(mode).coerceAtLeast(0),
                onSelect = { onModeChange(modes[it]) },
            )
            AnimatedContent(
                targetState = mode,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "replay_gain_mode",
            ) { shown ->
                Text(
                    text = stringResource(
                        when (shown) {
                            ReplayGainMode.OFF -> R.string.replay_gain_desc
                            ReplayGainMode.TRACK -> R.string.replay_gain_track_desc
                            ReplayGainMode.ALBUM -> R.string.replay_gain_album_desc
                            ReplayGainMode.AUTO -> R.string.replay_gain_auto
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
            LoudnessIllustration(
                mode = mode,
                preampDb = replayGain.preampDb,
                untaggedDb = replayGain.untaggedDb,
                labels = listOf(
                    stringResource(R.string.loudness_single),
                    stringResource(R.string.loudness_album_first),
                    stringResource(R.string.loudness_album_second),
                    stringResource(R.string.loudness_untagged),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SliderSettingsTile(
            title = stringResource(R.string.playback_replay_gain),
            icon = lucide(Lucide.drawable.lucide_ic_audio_lines),
            value = replayGain.preampDb.toFloat(),
            onValueChange = { onPreampChange(it.roundToInt()) },
            valueRange = PREAMP_RANGE,
            steps = ReplayGainSettings.MAX_PREAMP_DB - ReplayGainSettings.MIN_PREAMP_DB - 1,
            valueLabel = { signedDb(it.roundToInt(), dbLabel) },
        )
        // Nothing above 0 dB: a file without tags has no peak to keep a boost from clipping.
        SliderSettingsTile(
            title = stringResource(R.string.replay_gain_untagged),
            icon = lucide(Lucide.drawable.lucide_ic_file_question_mark),
            value = replayGain.untaggedDb.toFloat(),
            onValueChange = { onUntaggedChange(it.roundToInt()) },
            valueRange = ReplayGainSettings.MIN_UNTAGGED_DB.toFloat()..0f,
            steps = -ReplayGainSettings.MIN_UNTAGGED_DB - 1,
            valueLabel = { signedDb(it.roundToInt(), dbLabel) },
        )
        LoudnessMeasurementTiles(
            measurement = measurement,
            titles = Triple(sourceTitle, analysisTitle, tagsTitle),
            onSourceChange = onSourceChange,
            onToggleLoudnessPass = onToggleLoudnessPass,
            onToggleTagWrite = onToggleTagWrite,
        )
    }
}

@Composable
private fun LoudnessMeasurementTiles(
    measurement: LoudnessMeasurementState,
    titles: Triple<String, String, String>,
    onSourceChange: (LoudnessSource) -> Unit,
    onToggleLoudnessPass: () -> Unit,
    onToggleTagWrite: (() -> Unit)?,
) {
    val (sourceTitle, analysisTitle, tagsTitle) = titles
    val everyFile = measurement.source == LoudnessSource.MEASUREMENT
    SegmentedSettingsTile(
        title = sourceTitle,
        icon = lucide(Lucide.drawable.lucide_ic_scale),
        subtitle = stringResource(
            if (everyFile) R.string.loudness_source_measurement_desc else R.string.loudness_source_tags_desc,
        ),
        selectedKey = measurement.source.key,
        options = listOf(
            LoudnessSource.TAGS.key to stringResource(R.string.loudness_source_tags),
            LoudnessSource.MEASUREMENT.key to stringResource(R.string.loudness_source_measurement),
        ),
        onSelect = { onSourceChange(LoudnessSource.fromKey(it)) },
    )
    val pass = measurement.pass
    val coverage = measurement.coverage
    BackgroundPassTile(
        title = analysisTitle,
        icon = lucide(Lucide.drawable.lucide_ic_gauge),
        subtitle = when {
            pass.running -> stringResource(R.string.loudness_analysis_running, pass.done, pass.total)

            coverage.waiting > 0 ->
                stringResource(R.string.loudness_analysis_waiting, coverage.waiting, coverage.measured)

            coverage.measured > 0 -> stringResource(
                if (everyFile) R.string.loudness_analysis_done_all else R.string.loudness_analysis_done,
                coverage.measured,
            )

            everyFile -> stringResource(R.string.loudness_analysis_desc_all)

            else -> stringResource(R.string.loudness_analysis_desc)
        },
        pass = pass,
        onToggle = onToggleLoudnessPass,
    )
    if (onToggleTagWrite != null) {
        val tagWrite = measurement.tagWrite
        BackgroundPassTile(
            title = tagsTitle,
            icon = lucide(Lucide.drawable.lucide_ic_tag),
            subtitle = if (tagWrite.running) {
                stringResource(R.string.loudness_tags_running, tagWrite.done, tagWrite.total)
            } else {
                stringResource(R.string.loudness_tags_desc)
            },
            pass = tagWrite,
            onToggle = onToggleTagWrite,
        )
    }
}

/** Skip-silence folded into one card: which ends, and the threshold dragged on a picture of a track. */
@Composable
private fun SkipSilenceCard(
    mode: String,
    thresholdDb: Int,
    onModeChange: (String) -> Unit,
    onThresholdChange: (Int) -> Unit,
) {
    val on = mode != "off"
    val ends = listOf("start", "end", "both")
    val endLabels = listOf(
        stringResource(R.string.skip_silence_start_short),
        stringResource(R.string.skip_silence_end_short),
        stringResource(R.string.skip_silence_both_short),
    )
    val dbLabel = stringResource(R.string.unit_db)
    val thresholdTitle = stringResource(R.string.playback_silence_threshold)

    ExpandableSettingsCard(
        title = stringResource(R.string.playback_skip_silence),
        summary = if (on) {
            "${endLabels[ends.indexOf(mode).coerceAtLeast(0)]} · $thresholdDb $dbLabel"
        } else {
            stringResource(R.string.skip_silence_off)
        },
        icon = lucide(Lucide.drawable.lucide_ic_scissors),
        innerTitles = listOf(thresholdTitle),
        checked = on,
        onCheckedChange = { onModeChange(if (it) "both" else "off") },
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            SlidingSegmentedControl(
                options = endLabels,
                selectedIndex = ends.indexOf(mode).coerceAtLeast(0),
                onSelect = { onModeChange(ends[it]) },
            )
            Text(
                text = stringResource(R.string.skip_silence_threshold_hint, thresholdTitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            SilenceIllustration(
                thresholdDb = thresholdDb,
                thresholdRange = SILENCE_THRESHOLD_RANGE,
                trimStart = mode == "start" || mode == "both" || !on,
                trimEnd = mode == "end" || mode == "both" || !on,
                thresholdLabel = thresholdTitle,
                formatDb = { "$it $dbLabel" },
                onThresholdChange = onThresholdChange,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** "Remember position": always, for long tracks, never. Stored as 0 always, -1 never, else minutes. */
@Composable
private fun RememberPositionSettings(minutes: Int, onChange: (Int) -> Unit, onTick: () -> Unit) {
    // The threshold the "long tracks" choice comes back to after "always" or "never".
    var lastThreshold by remember { mutableIntStateOf(if (minutes > 0) minutes else DEFAULT_REMEMBER_MINUTES) }
    if (minutes > 0) lastThreshold = minutes
    val key = when {
        minutes == 0 -> "all"
        minutes < 0 -> "off"
        else -> "longer"
    }
    val resources = LocalContext.current.resources

    SegmentedSettingsTile(
        title = stringResource(R.string.playback_remember_position),
        icon = lucide(Lucide.drawable.lucide_ic_bookmark),
        subtitle = when (key) {
            "all" -> stringResource(R.string.remember_all)
            "off" -> stringResource(R.string.remember_off)
            else -> stringResource(R.string.remember_longer_than, minutes)
        },
        selectedKey = key,
        options = listOf(
            "all" to stringResource(R.string.remember_seg_all),
            "longer" to stringResource(R.string.remember_seg_longer),
            "off" to stringResource(R.string.remember_seg_off),
        ),
        onSelect = {
            onChange(
                when (it) {
                    "all" -> 0
                    "off" -> -1
                    else -> lastThreshold
                },
            )
        },
    )
    NestedSettings(visible = key == "longer") {
        RulerSettingsTile(
            title = stringResource(R.string.remember_threshold),
            range = REMEMBER_MINUTES_RANGE,
            value = lastThreshold,
            onValueChange = onChange,
            valueText = { resources.getString(R.string.unit_minutes_value, it) },
            onTick = onTick,
        )
    }
}

private const val MAX_CROSSFADE_SEC = 12
private const val DEFAULT_REMEMBER_MINUTES = 10
private val SEEK_INTERVAL_RANGE = 1..60
private val REMEMBER_MINUTES_RANGE = 1..60
private val SILENCE_THRESHOLD_RANGE = -60..-40

private val PREAMP_RANGE =
    ReplayGainSettings.MIN_PREAMP_DB.toFloat()..ReplayGainSettings.MAX_PREAMP_DB.toFloat()

private fun signedDb(value: Int, unit: String): String = if (value > 0) "+$value $unit" else "$value $unit"

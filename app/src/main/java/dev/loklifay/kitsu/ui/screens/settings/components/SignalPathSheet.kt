@file:androidx.annotation.OptIn(UnstableApi::class)

package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.service.AudioTrackFormat
import dev.loklifay.kitsu.domain.service.StreamFormat
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.SheetTitle
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.outputModeIcon
import dev.loklifay.kitsu.ui.components.common.outputModeLabel
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.screens.settings.activeOutputLabel
import dev.loklifay.kitsu.ui.viewmodels.ProcessingStage
import dev.loklifay.kitsu.ui.viewmodels.SignalPathUi
import dev.loklifay.kitsu.ui.viewmodels.SignalPathViewModel
import dev.loklifay.kitsu.ui.viewmodels.processingStages
import dev.loklifay.kitsu.util.FileFacts
import java.util.Locale

/** The playing sound from the file to the output, stage by stage, with the limiter's clip indicator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignalPathSheet(onDismiss: () -> Unit, viewModel: SignalPathViewModel = hiltViewModel()) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    val facts = rememberFileFacts()
    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(stringResource(R.string.signal_path))
            val input = ui.path.input
            if (input == null) {
                Text(
                    text = stringResource(R.string.signal_path_idle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                return@Column
            }
            ActionGroup {
                PathRow(
                    Lucide.drawable.lucide_ic_file_music,
                    stringResource(R.string.signal_path_source),
                    sourceLabel(input, ui.sourceBits, facts),
                )
                PathRow(Lucide.drawable.lucide_ic_cpu, stringResource(R.string.signal_path_decoder), decoderLabel(ui))
                PathRow(
                    outputModeIcon(ui.policy.mode),
                    stringResource(R.string.signal_path_processing),
                    processingLabel(ui),
                )
                if (ui.policy.mode.processes) LimiterRow(ui)
                PathRow(
                    Lucide.drawable.lucide_ic_audio_waveform,
                    stringResource(R.string.signal_path_output),
                    outputFormatLabel(ui, facts),
                )
                PathRow(Lucide.drawable.lucide_ic_speaker, stringResource(R.string.signal_path_device), deviceLabel(ui))
            }
            pathNote(ui, input)?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PathRow(@DrawableRes icon: Int, title: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(text = value, style = MaterialTheme.typography.bodyMedium)
        }
        trailing?.let {
            Spacer(modifier = Modifier.width(12.dp))
            it()
        }
    }
}

@Composable
private fun LimiterRow(ui: SignalPathUi) {
    val dsp = ui.dsp
    val status = when {
        !dsp.filtering && dsp.limiterEngagements == 0 -> stringResource(R.string.signal_path_limiter_idle)

        dsp.limiterEngagements == 0 -> stringResource(R.string.signal_path_limiter_clean)

        else -> pluralStringResource(
            R.plurals.signal_path_limiter_caught,
            dsp.limiterEngagements,
            dsp.limiterEngagements,
            decibels(dsp.limiterDeepestDb),
        )
    }
    val value = listOfNotNull(
        status,
        dsp.limiterBetweenSamples.takeIf { it > 0 }?.let {
            stringResource(R.string.signal_path_limiter_between_samples, it)
        },
        dsp.limiterLatencyMs.takeIf { dsp.filtering && it > 0f }?.let {
            val locale = LocalConfiguration.current.locales[0]
            stringResource(R.string.signal_path_limiter_lookahead, "%.1f".format(locale, it))
        },
    ).joinToString("\n")
    val lit = dsp.recentLimiting
    val indicator = stringResource(if (lit) R.string.signal_path_limiter_lit else R.string.signal_path_limiter_dark)
    PathRow(Lucide.drawable.lucide_ic_shield, stringResource(R.string.signal_path_limiter), value) {
        val fill by animateColorAsState(if (lit) MaterialTheme.colorScheme.error else Color.Transparent, label = "clip")
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(fill)
                .border(1.5.dp, if (lit) fill else MaterialTheme.colorScheme.outline, CircleShape)
                .semantics { contentDescription = indicator },
        )
    }
}

@Composable
private fun sourceLabel(input: StreamFormat, libraryBits: Int?, facts: FileFacts): String {
    val bits = pcmBits(input.pcmEncoding) ?: libraryBits?.takeIf { it > 0 }
    return listOfNotNull(
        formatName(input.mimeType),
        bits?.let { stringResource(R.string.file_info_bits, it) },
        input.sampleRate.takeIf { it > 0 }?.let(facts::sampleRate),
        channelsLabel(input.channelCount),
        input.bitrate.takeIf { it > 0 && bits == null }?.let(facts::bitrate),
    ).joinToString(SEPARATOR)
}

@Composable
private fun decoderLabel(ui: SignalPathUi): String = when {
    ui.path.output?.offload == true -> stringResource(R.string.signal_path_decoder_offload)
    ui.path.decoder != null -> ui.path.decoder
    else -> stringResource(R.string.signal_path_decoder_none)
}

@Composable
private fun processingLabel(ui: SignalPathUi): String {
    if (!ui.policy.mode.processes) {
        return stringResource(R.string.signal_path_processing_off, outputModeLabel(ui.policy.mode))
    }
    val stages = processingStages(ui)
    if (stages.isEmpty()) return stringResource(R.string.signal_path_processing_none)
    return stages.map { stageLabel(it) }.joinToString("\n")
}

@Composable
private fun stageLabel(stage: ProcessingStage): String = when (stage) {
    ProcessingStage.PlatformEqualizer -> stringResource(R.string.signal_path_stage_platform_eq)

    is ProcessingStage.ParametricEq ->
        pluralStringResource(R.plurals.signal_path_stage_parametric, stage.bands, stage.bands)

    is ProcessingStage.BassBoost -> stringResource(
        if (stage.ownDsp) R.string.signal_path_stage_bass_own else R.string.signal_path_stage_bass_platform,
    )

    is ProcessingStage.Virtualizer -> stringResource(
        if (stage.ownDsp) R.string.signal_path_stage_widening_own else R.string.signal_path_stage_virtualizer,
    )

    ProcessingStage.Dynamics -> stringResource(R.string.signal_path_stage_dynamics)

    ProcessingStage.Mono -> stringResource(R.string.eq_mono)

    is ProcessingStage.Crossfeed -> stringResource(R.string.signal_path_stage_crossfeed, crossfeedName(stage.preset))

    is ProcessingStage.Balance -> stringResource(R.string.signal_path_stage_balance, stage.value)

    is ProcessingStage.OutputLevel -> stringResource(R.string.signal_path_stage_level, stage.percent)

    is ProcessingStage.ReplayGain -> stringResource(R.string.signal_path_stage_replay_gain, decibels(stage.db))
}

@Composable
private fun crossfeedName(preset: CrossfeedPreset): String = stringResource(
    when (preset) {
        CrossfeedPreset.OFF -> R.string.eq_crossfeed_off
        CrossfeedPreset.DEFAULT -> R.string.eq_crossfeed_default
        CrossfeedPreset.CHU_MOY -> R.string.eq_crossfeed_chu_moy
        CrossfeedPreset.JAN_MEIER -> R.string.eq_crossfeed_jan_meier
    },
)

@Composable
private fun outputFormatLabel(ui: SignalPathUi, facts: FileFacts): String {
    val output = ui.path.output ?: return stringResource(R.string.signal_path_output_pending)
    // The meter keeps its last reading once the pure path stops feeding it.
    val dithered = ui.policy.mode != OutputMode.PURE &&
        ui.dsp.dithering &&
        !output.offload &&
        output.encoding == C.ENCODING_PCM_16BIT
    val parts = listOfNotNull(
        trackEncodingLabel(output),
        stringResource(
            if (ui.dsp.noiseShaping) R.string.signal_path_output_dither_shaped else R.string.signal_path_output_dither,
        ).takeIf { dithered },
        output.sampleRate.takeIf { it > 0 }?.let(facts::sampleRate),
        channelsLabel(output.channelCount),
        ui.path.speed.takeIf { it != 1f }?.let {
            stringResource(R.string.signal_path_speed, "%.2f".format(LocalConfiguration.current.locales[0], it))
        },
    )
    return parts.joinToString(SEPARATOR)
}

@Composable
private fun trackEncodingLabel(output: AudioTrackFormat): String = when {
    output.offload -> stringResource(R.string.signal_path_output_offload)

    output.encoding == C.ENCODING_PCM_FLOAT -> stringResource(R.string.signal_path_output_float)

    else -> pcmBits(output.encoding)?.let { stringResource(R.string.signal_path_output_pcm, it) }
        ?: stringResource(R.string.signal_path_output_encoded)
}

@Composable
private fun deviceLabel(ui: SignalPathUi): String =
    activeOutputLabel(ui.address, ui.profile) + SEPARATOR + outputModeLabel(ui.policy.mode)

@Composable
private fun channelsLabel(count: Int): String? = when {
    count <= 0 -> null
    count == 1 -> stringResource(R.string.signal_path_mono)
    count == 2 -> stringResource(R.string.signal_path_stereo)
    else -> stringResource(R.string.signal_path_channels, count)
}

/** A mismatch between the mode asked for and what the path can do, said once under the chain. */
@Composable
private fun pathNote(ui: SignalPathUi, input: StreamFormat): String? {
    val bits = pcmBits(input.pcmEncoding) ?: ui.sourceBits ?: 0
    val hiRes = bits > CD_BITS || input.sampleRate > HI_RES_RATE_HZ
    return when {
        ui.policy.mode == OutputMode.PROCESSING && hiRes && ui.path.output?.encoding == C.ENCODING_PCM_16BIT ->
            stringResource(R.string.signal_path_note_hi_res)

        ui.policy.mode == OutputMode.BATTERY && ui.path.output?.offload == false ->
            stringResource(R.string.signal_path_note_no_offload)

        else -> null
    }
}

private fun pcmBits(encoding: Int): Int? = when (encoding) {
    C.ENCODING_PCM_8BIT -> PCM_8
    C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> PCM_16
    C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> PCM_24
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> PCM_32
    else -> null
}

private fun formatName(mimeType: String?): String? = when (mimeType) {
    null -> null
    MimeTypes.AUDIO_FLAC -> "FLAC"
    MimeTypes.AUDIO_MPEG -> "MP3"
    MimeTypes.AUDIO_AAC -> "AAC"
    MimeTypes.AUDIO_OPUS -> "Opus"
    MimeTypes.AUDIO_VORBIS -> "Vorbis"
    MimeTypes.AUDIO_ALAC -> "ALAC"
    MimeTypes.AUDIO_RAW -> "PCM"
    else -> mimeType.substringAfter('/').uppercase()
}

private fun decibels(db: Float): String = "%+.1f".format(Locale.getDefault(), db)

private const val SEPARATOR = " · "
private const val PCM_8 = 8
private const val PCM_16 = 16
private const val PCM_24 = 24
private const val PCM_32 = 32
private const val CD_BITS = 16
private const val HI_RES_RATE_HZ = 48_000

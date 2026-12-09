package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.encodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeParametricBands

/** Starting points for a kind of output. A template switches the profile on and writes only what it is about. */
enum class OutputTemplate(val key: String) {
    /** A cabin loses the low end (bass shelf up); road noise calls for even levels and no crossfade. */
    CAR("car"),

    /** A phone speaker cannot reproduce bass below ~150 Hz and only distorts, so the low end is cut. */
    PHONE_SPEAKER("phone_speaker"),

    /** Pure mode: the signal is passed through untouched. */
    USB_DAC("usb_dac"),
    ;

    companion object {
        fun fromKey(key: String?): OutputTemplate? = entries.firstOrNull { it.key == key }
    }
}

fun DeviceProfileEntity.withTemplate(template: OutputTemplate): DeviceProfileEntity = when (template) {
    OutputTemplate.CAR -> copy(
        isActive = true,
        outputMode = OutputMode.PROCESSING.key,
        replayGainMode = ReplayGainMode.AUTO.key,
        allowsCrossfade = false,
    ).withBands(listOf(ParametricBand(CAR_BASS_HZ, CAR_BASS_MB, SHELF_Q, BandShape.LOW_SHELF)))

    OutputTemplate.PHONE_SPEAKER -> copy(
        isActive = true,
        outputMode = OutputMode.PROCESSING.key,
        dynamicsEnabled = true,
        dynamicsPreset = SPEAKER_DYNAMICS_PRESET,
    ).withBands(listOf(ParametricBand(SPEAKER_BASS_HZ, SPEAKER_BASS_MB, SHELF_Q, BandShape.LOW_SHELF)))

    OutputTemplate.USB_DAC -> copy(isActive = true, outputMode = OutputMode.PURE.key)
}

/** Writes the curve as parametric bands and graphic levels, as picking a preset does; platform effects off. */
private fun DeviceProfileEntity.withBands(bands: List<ParametricBand>) = copy(
    eqMode = AudioEffectsService.EQ_MODE_PARAMETRIC,
    eqPreset = AudioEffectsService.CUSTOM_PRESET,
    parametricBands = encodeParametricBands(bands),
    customBandLevels = encodeBandLevels(EqualizerManager.graphicLevelsOf(bands)),
    bassBoost = 0,
    virtualizer = 0,
)

private const val SHELF_Q = 0.7f
private const val CAR_BASS_HZ = 100
private const val CAR_BASS_MB = 200
private const val SPEAKER_BASS_HZ = 150
private const val SPEAKER_BASS_MB = -600

/** The gentlest compressor of the dynamics presets: 2:1 from −20 dB. */
private const val SPEAKER_DYNAMICS_PRESET = "music"

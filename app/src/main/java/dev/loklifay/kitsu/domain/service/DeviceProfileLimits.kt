package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.clamped
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import dev.loklifay.kitsu.domain.model.encodeBandLevels
import dev.loklifay.kitsu.domain.model.encodeParametricBands

/** The ranges a stored profile is held in, shared by the settings screen and every write. */
object DeviceProfileLimits {
    /** Millibel range the presets are authored in; the device's own range clamps it on apply. */
    const val MIN_LEVEL_MB = ParametricBand.MIN_GAIN_MB
    const val MAX_LEVEL_MB = ParametricBand.MAX_GAIN_MB

    /** Android's AudioEffect strength scale. */
    const val MAX_STRENGTH = 1000

    /** Playback speed in percent; the speed wheel in the player menu offers the same range. */
    const val MIN_SPEED_PERCENT = 50
    const val MAX_SPEED_PERCENT = 200
    const val DEFAULT_SPEED_PERCENT = 100

    /** How far the A/V-sync offset reaches in either direction. */
    const val MAX_DELAY_MS = 500
}

/** Every value brought inside the range the audio chain accepts; an unknown key becomes its default. */
fun DeviceProfileEntity.normalized() = copy(
    eqMode = if (eqMode == AudioEffectsService.EQ_MODE_PARAMETRIC) eqMode else AudioEffectsService.EQ_MODE_GRAPHIC,
    customBandLevels = normalizedBandLevels(customBandLevels),
    parametricBands = normalizedParametricBands(parametricBands),
    bassBoost = bassBoost.coerceIn(0, DeviceProfileLimits.MAX_STRENGTH),
    virtualizer = virtualizer.coerceIn(0, DeviceProfileLimits.MAX_STRENGTH),
    balance = balance.coerceIn(AudioDspConfig.MIN_BALANCE, AudioDspConfig.MAX_BALANCE),
    outputGain = outputGain.coerceIn(0, AudioDspConfig.MAX_GAIN_PERCENT),
    crossfeed = CrossfeedPreset.fromKey(crossfeed).key,
    dynamicsPreset = DynamicsProcessingManager.PRESETS.firstOrNull { it.name == dynamicsPreset }?.name
        ?: DynamicsProcessingManager.PRESETS.first().name,
    outputMode = OutputMode.fromKey(outputMode).key,
    replayGainMode = OutputPolicy.replayGainOverride(replayGainMode)?.key.orEmpty(),
    processingOutput = OutputPolicy.processingOutputOverride(processingOutput)?.key.orEmpty(),
    playbackSpeed = playbackSpeed.coerceIn(
        DeviceProfileLimits.MIN_SPEED_PERCENT,
        DeviceProfileLimits.MAX_SPEED_PERCENT,
    ),
    bluetoothDelayMs = bluetoothDelayMs.coerceIn(-DeviceProfileLimits.MAX_DELAY_MS, DeviceProfileLimits.MAX_DELAY_MS),
)

/** Ten levels in range; a curve already in shape keeps its text. */
fun normalizedBandLevels(json: String): String {
    val levels = decodeBandLevels(json)
    val ten = EqualizerManager.tenBandLevels(levels.orEmpty())
    return if (ten == levels) json else encodeBandLevels(ten)
}

/** Every band clamped; bands already in range keep their text. */
fun normalizedParametricBands(json: String): String {
    val bands = decodeParametricBands(json)
    val clamped = bands.map { it.clamped() }
    return if (clamped == bands) json else encodeParametricBands(clamped)
}

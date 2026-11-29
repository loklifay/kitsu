package dev.loklifay.kitsu.domain.service

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import dev.loklifay.kitsu.domain.model.DynamicsProcessingPreset
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton

/** Limiter and multi-band compressor presets over [DynamicsProcessing] (API 28+). */
@Singleton
// Every DynamicsProcessing call is vendor code that throws unchecked exceptions on some devices;
// each failure degrades to "effect unavailable".
@Suppress("TooGenericExceptionCaught")
class DynamicsProcessingManager @Inject constructor() {

    private var dynamicsProcessing: DynamicsProcessing? = null
    private var audioSessionId: Int = 0

    val isRunning: Boolean
        get() = dynamicsProcessing != null

    val isAvailable: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    /**
     * Builds the engine for the session when [presetName] asks for one and releases it otherwise.
     */
    fun apply(sessionId: Int, presetName: String?) {
        if (!isAvailable || sessionId == 0 || presetName == null) {
            release()
            return
        }
        if (sessionId != audioSessionId || dynamicsProcessing == null) {
            release()
            audioSessionId = sessionId
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    createDynamicsProcessing(sessionId)
                } catch (e: Exception) {
                    KitsuLog.e(TAG, "Failed to create DynamicsProcessing", e, category = ErrorCategory.PLAYBACK)
                }
            }
        }
        applyPreset(presetName)
        setEnabled(true)
    }

    fun release() {
        try {
            dynamicsProcessing?.release()
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Failed to release DynamicsProcessing", e, category = ErrorCategory.PLAYBACK)
        }
        dynamicsProcessing = null
        audioSessionId = 0
    }

    private fun setEnabled(enabled: Boolean) {
        try {
            dynamicsProcessing?.enabled = enabled
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Failed to switch DynamicsProcessing", e, category = ErrorCategory.PLAYBACK)
        }
    }

    private fun applyPreset(presetName: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val dp = dynamicsProcessing ?: return
        val preset = PRESETS.find { it.name == presetName } ?: PRESETS.first()

        try {
            applyPresetConfig(dp, preset)
        } catch (e: Exception) {
            KitsuLog.e(
                TAG,
                "Failed to apply DynamicsProcessing preset: ${preset.name}",
                e,
                category = ErrorCategory.PLAYBACK,
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun createDynamicsProcessing(sessionId: Int) {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            1,
            true,
            MBC_BAND_COUNT,
            true,
            MBC_BAND_COUNT,
            true,
            MBC_BAND_COUNT,
            true,
        ).build()

        dynamicsProcessing = DynamicsProcessing(0, sessionId, config).apply {
            enabled = false
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyPresetConfig(dp: DynamicsProcessing, preset: DynamicsProcessingPreset) {
        val limiter = dp.getLimiterByChannelIndex(0)
        limiter.isEnabled = preset.limiterEnabled
        limiter.threshold = preset.limiterThresholdDb
        limiter.attackTime = preset.limiterAttackTimeMs
        limiter.releaseTime = preset.limiterReleaseTimeMs
        limiter.postGain = preset.postGainDb
        dp.setLimiterAllChannelsTo(limiter)

        for (band in 0 until dp.config.mbcBandCount) {
            val mbc = dp.getMbcBandByChannelIndex(0, band)
            mbc.isEnabled = preset.compressorEnabled
            mbc.threshold = preset.compressorThresholdDb
            mbc.ratio = preset.compressorRatio
            mbc.attackTime = preset.compressorAttackTimeMs
            mbc.releaseTime = preset.compressorReleaseTimeMs
            dp.setMbcBandAllChannelsTo(band, mbc)
        }

        val channel = dp.getChannelByChannelIndex(0)
        channel.inputGain = preset.preGainDb
        dp.setChannelTo(0, channel)
        // Mono output has no second channel; the engine throws rather than ignoring the write.
        try {
            dp.setChannelTo(1, channel)
        } catch (e: Exception) {
            KitsuLog.d(TAG, "No second channel to configure: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "DynamicsProcessing"
        private const val MBC_BAND_COUNT = 4

        val PRESETS: List<DynamicsProcessingPreset> = listOf(
            DynamicsProcessingPreset(
                name = "default",
                limiterEnabled = true,
                limiterThresholdDb = -1f,
                limiterAttackTimeMs = 1f,
                limiterReleaseTimeMs = 50f,
                compressorEnabled = false,
            ),
            DynamicsProcessingPreset(
                name = "loudness",
                limiterEnabled = true,
                limiterThresholdDb = -0.5f,
                limiterAttackTimeMs = 0.5f,
                limiterReleaseTimeMs = 30f,
                compressorEnabled = true,
                compressorThresholdDb = -15f,
                compressorRatio = 4f,
                compressorAttackTimeMs = 5f,
                compressorReleaseTimeMs = 50f,
                preGainDb = 3f,
                postGainDb = 2f,
            ),
            DynamicsProcessingPreset(
                name = "podcast",
                limiterEnabled = true,
                limiterThresholdDb = -2f,
                limiterAttackTimeMs = 2f,
                limiterReleaseTimeMs = 100f,
                compressorEnabled = true,
                compressorThresholdDb = -25f,
                compressorRatio = 3f,
                compressorAttackTimeMs = 15f,
                compressorReleaseTimeMs = 150f,
                preGainDb = 2f,
            ),
            DynamicsProcessingPreset(
                name = "music",
                limiterEnabled = true,
                limiterThresholdDb = -1f,
                limiterAttackTimeMs = 1f,
                limiterReleaseTimeMs = 50f,
                compressorEnabled = true,
                compressorThresholdDb = -20f,
                compressorRatio = 2f,
                compressorAttackTimeMs = 10f,
                compressorReleaseTimeMs = 80f,
            ),
            DynamicsProcessingPreset(
                name = "night_mode",
                limiterEnabled = true,
                limiterThresholdDb = -3f,
                limiterAttackTimeMs = 1f,
                limiterReleaseTimeMs = 40f,
                compressorEnabled = true,
                compressorThresholdDb = -10f,
                compressorRatio = 6f,
                compressorAttackTimeMs = 5f,
                compressorReleaseTimeMs = 30f,
                preGainDb = -2f,
            ),
            DynamicsProcessingPreset(
                name = "cinema",
                limiterEnabled = true,
                limiterThresholdDb = -0.5f,
                limiterAttackTimeMs = 0.5f,
                limiterReleaseTimeMs = 20f,
                compressorEnabled = true,
                compressorThresholdDb = -18f,
                compressorRatio = 3f,
                compressorAttackTimeMs = 8f,
                compressorReleaseTimeMs = 60f,
                preGainDb = 1f,
                postGainDb = 1f,
            ),
        )
    }
}

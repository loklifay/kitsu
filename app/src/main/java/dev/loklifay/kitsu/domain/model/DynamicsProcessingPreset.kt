package dev.loklifay.kitsu.domain.model

data class DynamicsProcessingPreset(
    val name: String,
    val limiterEnabled: Boolean = true,
    val limiterThresholdDb: Float = -1f,
    val limiterAttackTimeMs: Float = 1f,
    val limiterReleaseTimeMs: Float = 50f,
    val compressorEnabled: Boolean = false,
    val compressorThresholdDb: Float = -20f,
    val compressorRatio: Float = 2f,
    val compressorAttackTimeMs: Float = 10f,
    val compressorReleaseTimeMs: Float = 100f,
    val preGainDb: Float = 0f,
    val postGainDb: Float = 0f,
)

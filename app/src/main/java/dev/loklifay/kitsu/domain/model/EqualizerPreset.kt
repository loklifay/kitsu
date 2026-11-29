package dev.loklifay.kitsu.domain.model

/**
 * Ten bands is the canonical shape; the device's engine may expose a different count, and
 * `EqualizerManager.mapPresetToDeviceBands` bridges the two.
 */
data class EqualizerPreset(val name: String, val bandLevels: List<Int>, val isCustom: Boolean = false)

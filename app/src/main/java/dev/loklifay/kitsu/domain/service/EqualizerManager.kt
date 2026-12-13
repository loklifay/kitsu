package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.EqualizerPreset
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.responseCurveDb
import dev.loklifay.kitsu.util.uniqueFileName
import kotlin.math.roundToInt

/** Built-in ten-band presets in millibels at [TARGET_FREQUENCIES]. */
object EqualizerManager {

    /** The platform Equalizer reports its own band count; presets are written for ten bands. */
    const val BAND_COUNT = 10

    /** Center frequencies of the ten bands, in Hz. */
    val TARGET_FREQUENCIES = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    /** Exactly [BAND_COUNT] levels in range: a missing band is flat, a surplus one dropped. */
    fun tenBandLevels(levels: List<Int>): List<Int> = List(BAND_COUNT) { index ->
        levels.getOrElse(index) { 0 }.coerceIn(ParametricBand.MIN_GAIN_MB, ParametricBand.MAX_GAIN_MB)
    }

    val PRESETS: List<EqualizerPreset> = listOf(
        EqualizerPreset(
            name = "Flat",
            bandLevels = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
        ),
        EqualizerPreset(
            name = "Rock",
            bandLevels = listOf(500, 400, 300, 100, -50, -50, 100, 300, 400, 500),
        ),
        EqualizerPreset(
            name = "Pop",
            bandLevels = listOf(-200, -100, 0, 200, 400, 400, 200, 0, -100, -200),
        ),
        EqualizerPreset(
            name = "Jazz",
            bandLevels = listOf(300, 200, 100, 200, -100, -100, 0, 100, 300, 400),
        ),
        EqualizerPreset(
            name = "Classical",
            bandLevels = listOf(400, 300, 200, 100, -100, -100, 0, 200, 350, 450),
        ),
        EqualizerPreset(
            name = "Bass Boost",
            bandLevels = listOf(1000, 800, 600, 300, 100, 0, 0, 0, 0, 0),
        ),
        EqualizerPreset(
            name = "Treble Boost",
            bandLevels = listOf(0, 0, 0, 0, 0, 100, 300, 500, 700, 900),
        ),
        EqualizerPreset(
            name = "Vocal",
            bandLevels = listOf(-200, -300, -200, 100, 400, 500, 400, 200, 0, -100),
        ),
        EqualizerPreset(
            name = "Electronic",
            bandLevels = listOf(500, 400, 200, 0, -100, 100, 200, 400, 500, 600),
        ),
        EqualizerPreset(
            name = "Hip Hop",
            bandLevels = listOf(600, 500, 300, 100, -100, -50, 100, 200, 300, 400),
        ),
        EqualizerPreset(
            name = "R&B",
            bandLevels = listOf(400, 500, 400, 200, -100, -100, 100, 300, 350, 300),
        ),
        EqualizerPreset(
            name = "Acoustic",
            bandLevels = listOf(300, 200, 100, 50, 0, 50, 100, 200, 300, 250),
        ),
        EqualizerPreset(
            name = "Piano",
            bandLevels = listOf(200, 100, 0, 100, 200, 300, 300, 200, 300, 200),
        ),
        EqualizerPreset(
            name = "Deep Bass",
            bandLevels = listOf(1200, 1000, 700, 400, 100, 0, 0, 0, 0, 0),
        ),
        EqualizerPreset(
            name = "Loudness",
            bandLevels = listOf(600, 500, 300, 0, -100, -100, 0, 300, 500, 600),
        ),
    )

    fun getPreset(name: String): EqualizerPreset = findPreset(name) ?: PRESETS.first()

    /** Null for an unknown name, which is one of the user's own presets. */
    fun findPreset(name: String): EqualizerPreset? = PRESETS.find { it.name == name }

    /** The ten levels a profile's graphic curve stands at: its named preset's, else its own, else flat. */
    fun effectiveBandLevels(profile: DeviceProfileEntity): List<Int> = tenBandLevels(
        findPreset(profile.eqPreset)?.bandLevels
            ?: decodeBandLevels(profile.customBandLevels)
            ?: PRESETS.first().bandLevels,
    )

    /**
     * Peaking bands at Q = √2 (one octave, the band spacing), so a preset sounds the same in both modes.
     * Shelves would reach only half their gain at the corner and weaken "Bass Boost".
     */
    fun parametricBandsOf(levels: List<Int>): List<ParametricBand> =
        levels.take(BAND_COUNT).mapIndexed { index, level ->
            ParametricBand(
                frequencyHz = TARGET_FREQUENCIES[index],
                gainMb = level,
                q = OCTAVE_Q,
                shape = BandShape.PEAKING,
            )
        }

    /** One octave of bandwidth, which is the spacing of [TARGET_FREQUENCIES]. */
    private const val OCTAVE_Q = 1.414f

    /**
     * The inverse, for a curve that was never faders: the bands' response at each fader's frequency.
     * Coarser than the bands.
     */
    fun graphicLevelsOf(bands: List<ParametricBand>): List<Int> =
        bands.responseCurveDb(TARGET_FREQUENCIES.map(Int::toDouble).toDoubleArray(), REFERENCE_SAMPLE_RATE)
            .map { decibels ->
                (decibels * MILLIBEL_PER_DB).roundToInt()
                    .coerceIn(ParametricBand.MIN_GAIN_MB, ParametricBand.MAX_GAIN_MB)
            }

    private const val REFERENCE_SAMPLE_RATE = 48_000
    private const val MILLIBEL_PER_DB = 100

    /**
     * The preset name for an AutoEQ correction for [model]: the model's name, so a re-import replaces it.
     * Suffixed, and numbered after that, where a built-in or a hand-saved preset owns the name.
     */
    fun autoEqPresetName(model: String, saved: List<EqPresetEntity>): String {
        val name = model.trim().ifEmpty { AUTOEQ }
        val taken = { candidate: String ->
            findPreset(candidate) != null ||
                candidate == AudioEffectsService.CUSTOM_PRESET ||
                saved.any { it.name == candidate && it.source != EqPresetEntity.SOURCE_AUTOEQ }
        }
        return if (taken(name)) uniqueFileName("$name ($AUTOEQ)", extension = "", isTaken = taken) else name
    }

    /** A product name, the same in every language. */
    private const val AUTOEQ = "AutoEQ"

    /** A preset's ten levels interpolated to the band count of the device's Equalizer. */
    fun mapPresetToDeviceBands(preset: EqualizerPreset, deviceBandCount: Int): List<Int> {
        if (deviceBandCount == BAND_COUNT) return preset.bandLevels

        val result = mutableListOf<Int>()
        for (i in 0 until deviceBandCount) {
            val position = i.toFloat() / (deviceBandCount - 1) * (BAND_COUNT - 1)
            val lower = position.toInt().coerceIn(0, BAND_COUNT - 2)
            val upper = (lower + 1).coerceIn(0, BAND_COUNT - 1)
            val fraction = position - lower
            val interpolated =
                (preset.bandLevels[lower] * (1 - fraction) + preset.bandLevels[upper] * fraction).toInt()
            result.add(interpolated)
        }
        return result
    }
}

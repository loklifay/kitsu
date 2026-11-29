package dev.loklifay.kitsu.domain.model

import kotlin.math.roundToInt

/**
 * The bands of an AutoEQ `ParametricEQ.txt`, or null for a file with a filter the equalizer cannot shape.
 * `Preamp:` is ignored: the DSP already compensates the curve's peak.
 */
fun parseAutoEqParametric(text: String): List<ParametricBand>? {
    val filters = text.lineSequence()
        .map { it.trim() }
        .filter { FILTER_PREFIX.containsMatchIn(it) && !DISABLED_FILTER.containsMatchIn(it) }
        .toList()
    if (filters.isEmpty()) return null
    return filters.map { parseFilter(it) ?: return null }
}

private fun parseFilter(line: String): ParametricBand? {
    val groups = FILTER_LINE.find(line)?.groups ?: return null
    val shape = groups["shape"]?.value?.uppercase()?.let(SHAPES::get)
    val frequency = groups["frequency"]?.value?.toDoubleOrNull()
    val q = groups["q"]?.value?.toFloatOrNull()
    if (shape == null || frequency == null || q == null) return null
    val gainDb = groups["gain"]?.value?.toDoubleOrNull() ?: 0.0
    return ParametricBand(
        frequencyHz = frequency.roundToInt().coerceIn(ParametricBand.MIN_FREQUENCY_HZ, ParametricBand.MAX_FREQUENCY_HZ),
        gainMb = (gainDb * MILLIBEL_PER_DB).roundToInt()
            .coerceIn(ParametricBand.MIN_GAIN_MB, ParametricBand.MAX_GAIN_MB),
        q = q.coerceIn(ParametricBand.MIN_Q, ParametricBand.MAX_Q),
        shape = shape,
    )
}

/**
 * `Filter 1: ON PK Fc 105 Hz Gain -2.4 dB Q 0.70`. Only what AutoEQ writes is read: Equalizer APO's
 * other shelf forms place the frequency or the slope differently.
 */
private val FILTER_LINE = Regex(
    """^Filter\s*\d*\s*:\s*ON\s+(?<shape>[A-Z]+)\s+Fc\s+(?<frequency>[\d.]+)\s*Hz""" +
        """(?:\s+Gain\s+(?<gain>[-+]?[\d.]+)\s*dB)?(?:\s+Q\s+(?<q>[\d.]+))?""",
    RegexOption.IGNORE_CASE,
)

private val FILTER_PREFIX = Regex("""^Filter\s*\d*\s*:""", RegexOption.IGNORE_CASE)
private val DISABLED_FILTER = Regex("""^Filter\s*\d*\s*:\s*OFF\b""", RegexOption.IGNORE_CASE)

private val SHAPES = mapOf(
    "PK" to BandShape.PEAKING,
    "LSC" to BandShape.LOW_SHELF,
    "HSC" to BandShape.HIGH_SHELF,
)

private const val MILLIBEL_PER_DB = 100

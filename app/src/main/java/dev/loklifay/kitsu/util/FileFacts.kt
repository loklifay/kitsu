package dev.loklifay.kitsu.util

import android.content.res.Resources
import dev.loklifay.kitsu.R
import java.util.Locale

/** A holder because the track list builds its subtitle inside `buildString`, where `stringResource` is unavailable. */
class FileFacts internal constructor(
    private val kbps: String,
    private val kilohertz: String,
    private val gigabytes: String,
    private val megabytes: String,
    private val kilobytes: String,
    private val bytes: String,
) {
    fun bitrate(bitsPerSecond: Int): String = "${bitsPerSecond / BITS_PER_KILOBIT} $kbps"

    /** "48", not "48.0"; "44.1" with the interface language's decimal mark. */
    fun sampleRate(hertz: Int): String {
        val kilo = hertz / HZ_PER_KHZ
        val value = if (kilo % 1.0 == 0.0) "${kilo.toInt()}" else "%.1f".format(Locale.getDefault(), kilo)
        return "$value $kilohertz"
    }

    fun fileSize(byteCount: Long): String = when {
        byteCount >= GIB -> "%.2f %s".format(Locale.getDefault(), byteCount / GIB.toDouble(), gigabytes)
        byteCount >= MIB -> "%.1f %s".format(Locale.getDefault(), byteCount / MIB.toDouble(), megabytes)
        byteCount >= KIB -> "%.0f %s".format(Locale.getDefault(), byteCount / KIB.toDouble(), kilobytes)
        else -> "$byteCount $bytes"
    }

    companion object {
        fun of(resources: Resources): FileFacts = FileFacts(
            kbps = resources.getString(R.string.rule_unit_kbps),
            kilohertz = resources.getString(R.string.unit_kilohertz),
            gigabytes = resources.getString(R.string.unit_gigabytes),
            megabytes = resources.getString(R.string.unit_megabytes),
            kilobytes = resources.getString(R.string.unit_kilobytes),
            bytes = resources.getString(R.string.unit_bytes),
        )
    }
}

private const val BITS_PER_KILOBIT = 1000
private const val HZ_PER_KHZ = 1000.0
private const val KIB = 1024L
private const val MIB = KIB * 1024
private const val GIB = MIB * 1024

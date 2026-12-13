package dev.loklifay.kitsu.data.datastore

import androidx.datastore.preferences.core.Preferences
import dev.loklifay.kitsu.util.KitsuLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One headset's own values. The compatibility-mode ones fall back to the general setting when null
 * or empty; the volume gestures exist only per headset, since a volume step names no device.
 */
@Serializable
data class HeadsetButtonProfile(
    val name: String,
    val keys: Set<Int> = emptySet(),
    val clickWindowMs: Int? = null,
    val longPressMs: Int? = null,
    val volumeGestures: Boolean = false,
    val volumeUpUpAction: String = "next",
    val volumeDownDownAction: String = "previous",
    val volumeMixedAction: String = "play_pause",
    val volumeHoldUpAction: String = "none",
    val volumeHoldDownAction: String = "none",
    val volumeHeadsetOnly: Boolean = false,
    val volumeScreenOffOnly: Boolean = false,
    /** Keeps the resting volume off the scale ends so a double-press there still broadcasts a step. */
    val volumeReserveEdges: Boolean = true,
)

/** What compatibility mode counts presses with for one headset. Empty [keys] means the built-in pair. */
data class HeadsetButtonSettings(val keys: Set<Int>, val clickWindowMs: Int, val longPressMs: Int)

/** The values for the headset at [address]: its own where it has them, the general ones elsewhere. */
fun BluetoothPreferences.buttonSettingsFor(address: String?): HeadsetButtonSettings {
    val own = address?.let(headsetProfiles::get)
    return HeadsetButtonSettings(
        keys = own?.keys?.takeIf { it.isNotEmpty() } ?: headsetButtonKeys,
        clickWindowMs = own?.clickWindowMs ?: experimentalClickWindow,
        longPressMs = own?.longPressMs ?: headsetLongPressMs,
    )
}

/** Tolerates unknown fields, so a `.ks` from a newer build stays readable. */
private val profilesJson = Json { ignoreUnknownKeys = true }

internal fun decodeHeadsetProfiles(json: String?): Map<String, HeadsetButtonProfile> =
    readHeadsetProfiles(json).orEmpty()

/** Null when the stored value cannot be read; an edit leaves it untouched. */
internal fun readHeadsetProfiles(json: String?): Map<String, HeadsetButtonProfile>? {
    if (json.isNullOrBlank()) return emptyMap()
    return try {
        profilesJson.decodeFromString<Map<String, HeadsetButtonProfile>>(json).mapValues { it.value.withinRanges() }
    } catch (e: IllegalArgumentException) {
        KitsuLog.w(TAG, "Unreadable headset button profiles; using the general settings", e)
        null
    }
}

/** Clamps each timing to its general setting's range, which an imported profile string is not checked against. */
private fun HeadsetButtonProfile.withinRanges() = copy(
    clickWindowMs = clickWindowMs?.coerceIn(rangeOf(PreferenceKeys.EXPERIMENTAL_CLICK_WINDOW)),
    longPressMs = longPressMs?.coerceIn(rangeOf(PreferenceKeys.HEADSET_LONG_PRESS_MS)),
)

private fun rangeOf(key: Preferences.Key<Int>) = PreferenceKeys.INT_RANGES.getValue(key)

internal fun encodeHeadsetProfiles(profiles: Map<String, HeadsetButtonProfile>): String =
    profilesJson.encodeToString(profiles)

private const val TAG = "HeadsetButtonProfiles"

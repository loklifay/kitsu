package dev.loklifay.kitsu.data.datastore

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** A value already stored outside what the app can write must not reach a reader that throws on it. */
class PreferenceRangesTest {

    @Test
    fun `a stored number outside its range is read at the nearest end`() {
        val prefs = mutablePreferencesOf(PreferenceKeys.CUSTOM_ACCENT_HUE to -1, PreferenceKeys.UI_SCALE to 500)

        val read = withinRanges(prefs)

        assertEquals(0, read[PreferenceKeys.CUSTOM_ACCENT_HUE])
        assertEquals(130, read[PreferenceKeys.UI_SCALE])
    }

    @Test
    fun `values inside their ranges are read as they are`() {
        val prefs = mutablePreferencesOf(PreferenceKeys.CUSTOM_ACCENT_HUE to 200)

        assertSame(prefs, withinRanges(prefs))
    }
}

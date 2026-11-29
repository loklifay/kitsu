package dev.loklifay.kitsu.data.datastore

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AppearanceResetTest {

    private val resetKeys = PreferenceKeys.APPEARANCE_RESET

    @Test
    fun `a reset leaves the language, the app icon and other screens alone`() {
        val prefs = mutablePreferencesOf(
            PreferenceKeys.THEME_MODE to "dark",
            PreferenceKeys.APP_LANGUAGE to "ru",
            PreferenceKeys.APP_ICON to "dark",
            PreferenceKeys.CROSSFADE_DURATION to 6,
        )

        prefs.clearKeys(resetKeys)

        assertNull(prefs[PreferenceKeys.THEME_MODE])
        assertEquals("ru", prefs[PreferenceKeys.APP_LANGUAGE])
        assertEquals("dark", prefs[PreferenceKeys.APP_ICON])
        assertEquals(6, prefs[PreferenceKeys.CROSSFADE_DURATION])
    }

    @Test
    fun `undo restores set values and keeps unset ones unset`() {
        val before = mutablePreferencesOf(
            PreferenceKeys.COVER_CORNER_RADIUS to 40,
            PreferenceKeys.AMOLED_MODE to true,
        ).toPreferences()
        val prefs = before.toMutablePreferences()
        prefs.clearKeys(resetKeys)
        // Changed after the reset, before the undo: the undo still returns to the snapshot.
        prefs[PreferenceKeys.UI_SCALE] = 130

        prefs.copyKeys(resetKeys, before)

        assertEquals(40, prefs[PreferenceKeys.COVER_CORNER_RADIUS])
        assertEquals(true, prefs[PreferenceKeys.AMOLED_MODE])
        assertFalse(prefs.contains(PreferenceKeys.UI_SCALE))
    }

    @Test
    fun `the reset list never holds a credential`() {
        assertFalse(resetKeys.any { PreferenceKeys.isSecret(it.name) })
    }
}

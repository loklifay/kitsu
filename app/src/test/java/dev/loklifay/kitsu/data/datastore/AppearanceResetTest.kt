package dev.loklifay.kitsu.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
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
    fun `every setting that changes the look is reset, but for the ones kept on purpose`() = runTest {
        val untouched = lookOf(emptyPreferences())

        val read = PreferenceKeys.BY_NAME.values.filter { typed ->
            SAMPLES.any { sample -> sampled(typed, sample)?.let { lookOf(it) != untouched } == true }
        }.map { it.key }

        assertEquals(emptySet<Preferences.Key<*>>(), read.toSet() - resetKeys - KEPT)
    }

    @Test
    fun `undo brings back the pinned preview and the old always-on preset`() = runTest {
        val before = mutablePreferencesOf(
            PreferenceKeys.PLAYER_PREVIEW to true,
            PreferenceKeys.AOD_STYLE to "visualizer",
        ).toPreferences()
        val prefs = before.toMutablePreferences()

        prefs.clearKeys(resetKeys)
        assertEquals(lookOf(emptyPreferences()), lookOf(prefs.toPreferences()))

        prefs.copyKeys(resetKeys, before)
        assertEquals(lookOf(before), lookOf(prefs.toPreferences()))
    }

    @Test
    fun `the reset list never holds a credential`() {
        assertFalse(resetKeys.any { PreferenceKeys.isSecret(it.name) })
    }

    private suspend fun lookOf(stored: Preferences): Pair<ThemePreferences, AppearancePreferences> {
        val repository = UserPreferencesRepository(
            dataStore = mockk<DataStore<Preferences>> { every { data } returns flowOf(stored) },
            credentialCrypto = mockk(),
        )
        return repository.themePreferences.first() to repository.appearancePreferences.first()
    }

    private fun <T : Any> sampled(typed: TypedPreferenceKey<T>, sample: String): Preferences? =
        typed.parse(sample)?.let { value -> mutablePreferencesOf().also { typed.write(it, value) }.toPreferences() }

    private companion object {
        /** Values of every key type, at least one of them not a default. "cover" is an AOD_STYLE preset. */
        val SAMPLES = listOf("true", "false", "0", "3", "50", "90", "cover", "[]")

        val KEPT = setOf(PreferenceKeys.APP_ICON, PreferenceKeys.ALBUMS_GRID_VIEW)
    }
}

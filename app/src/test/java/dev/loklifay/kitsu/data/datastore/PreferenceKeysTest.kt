package dev.loklifay.kitsu.data.datastore

import androidx.datastore.preferences.core.Preferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A key missing from [PreferenceKeys.BY_NAME] restores as nothing; reflection is safe here on the JVM, unlike under R8.
 * A device finding belongs to no backup, and [PreferenceKeys.isDeviceFact] makes that deliberate.
 */
class PreferenceKeysTest {

    private val declaredKeys: List<Preferences.Key<*>> = PreferenceKeys::class.java.declaredFields
        .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
        .map {
            it.isAccessible = true
            it.get(PreferenceKeys) as Preferences.Key<*>
        }
        .filterNot { PreferenceKeys.isDeviceFact(it.name) }

    @Test
    fun `every declared key is in the registry`() {
        val missing = declaredKeys.filter { it.name !in PreferenceKeys.BY_NAME }

        assertTrue(missing.isEmpty()) { "not registered in BY_NAME: ${missing.map { it.name }}" }
    }

    @Test
    fun `the registry holds nothing that is not declared`() {
        assertEquals(declaredKeys.map { it.name }.toSet(), PreferenceKeys.BY_NAME.keys)
    }

    @Test
    fun `stored names are unique`() {
        assertEquals(declaredKeys.size, PreferenceKeys.BY_NAME.size)
    }

    @Test
    fun `both credentials are marked secret`() {
        assertTrue(PreferenceKeys.isSecret(PreferenceKeys.LISTENBRAINZ_TOKEN.name))
        assertTrue(PreferenceKeys.isSecret(PreferenceKeys.WIFI_TRANSFER_PIN.name))
    }
}

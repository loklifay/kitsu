package dev.loklifay.kitsu.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import app.cash.turbine.test
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SecretPreferenceFlowTest {

    private val stored = MutableStateFlow(preferencesOf(PreferenceKeys.WIFI_TRANSFER_PIN to "sealed 1234"))
    private val repository = UserPreferencesRepository(
        dataStore = mockk<DataStore<Preferences>> { every { data } returns stored },
        credentialCrypto = mockk { every { decrypt(any()) } answers { firstArg<String>().removePrefix("sealed ") } },
    )

    @Test
    fun `a followed secret comes decrypted and falls back to the default once cleared`() = runTest {
        repository.preferenceFlow(PreferenceKeys.WIFI_TRANSFER_PIN, "").test {
            assertEquals("1234", awaitItem())
            stored.value = emptyPreferences()
            assertEquals("", awaitItem())
        }
    }
}

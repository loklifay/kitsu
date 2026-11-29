package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A headset added from the list and the speaker opened in the equalizer get their profiles made alike. */
@RunWith(RobolectricTestRunner::class)
class DeviceProfileSeedTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var seed: DeviceProfileSeed

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-profiles", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
        val preferences = mockk<UserPreferencesRepository> {
            every { bluetoothPreferences } returns flowOf(BluetoothPreferences(bluetoothAudioDelay = DELAY_MS))
        }
        seed = DeviceProfileSeed(database.deviceProfileDao(), preferences)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a headset added from the list inherits the app-wide offset, off, typed by its address`() = runTest {
        seed.ensure(HEADSET, name = "XM4")

        val profile = requireNotNull(database.deviceProfileDao().getProfileByAddress(HEADSET))
        assertEquals("XM4", profile.name)
        assertEquals("bluetooth", profile.deviceType)
        assertEquals(DELAY_MS, profile.bluetoothDelayMs)
        assertEquals(false, profile.isActive)
    }

    @Test
    fun `an existing profile is left as it is`() = runTest {
        seed.ensure(AudioEffectsService.SPEAKER_ADDRESS)
        val first = requireNotNull(database.deviceProfileDao().getProfileByAddress(AudioEffectsService.SPEAKER_ADDRESS))

        seed.ensure(AudioEffectsService.SPEAKER_ADDRESS, name = "Again")

        assertEquals(first, database.deviceProfileDao().getProfileByAddress(AudioEffectsService.SPEAKER_ADDRESS))
        assertEquals("speaker", first.deviceType)
    }

    private companion object {
        const val HEADSET = "AA:BB:CC:DD:EE:FF"
        const val DELAY_MS = -120
    }
}

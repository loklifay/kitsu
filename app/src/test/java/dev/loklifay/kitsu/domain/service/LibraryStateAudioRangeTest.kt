package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A `.ks` is not trusted to hold sane numbers: a speed of zero reaches Media3, which refuses it. */
@RunWith(RobolectricTestRunner::class)
class LibraryStateAudioRangeTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-audio-range", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `an imported profile is brought into range`() = runTest {
        val state = LibraryStateExport(
            audioProfiles = listOf(
                exportedProfile("AA:01", playbackSpeed = 0),
                exportedProfile("AA:02", playbackSpeed = -5),
                exportedProfile("AA:03", playbackSpeed = 1000, outputGain = 400, balance = -300, delayMs = 60_000),
            ),
        )

        val counts = restore(state)

        assertEquals(3, counts.profiles)
        val dao = database.deviceProfileDao()
        assertEquals(DeviceProfileLimits.MIN_SPEED_PERCENT, dao.getProfileByAddress("AA:01")?.playbackSpeed)
        assertEquals(DeviceProfileLimits.MIN_SPEED_PERCENT, dao.getProfileByAddress("AA:02")?.playbackSpeed)
        val loud = dao.getProfileByAddress("AA:03")
        assertEquals(DeviceProfileLimits.MAX_SPEED_PERCENT, loud?.playbackSpeed)
        assertEquals(AudioDspConfig.MAX_GAIN_PERCENT, loud?.outputGain)
        assertEquals(AudioDspConfig.MIN_BALANCE, loud?.balance)
        assertEquals(DeviceProfileLimits.MAX_DELAY_MS, loud?.bluetoothDelayMs)
    }

    @Test
    fun `an imported preset band out of range is clamped`() = runTest {
        val state = LibraryStateExport(
            eqPresets = listOf(
                EqPresetExport(
                    name = "Громко",
                    bandLevels = "[9000,0,0,0,0,0,0,0,0,0]",
                    parametricBands = """[{"frequencyHz":80,"gainMb":9000,"q":1.0,"shape":"PEAKING"}]""",
                ),
            ),
        )

        restore(state)

        val restored = database.eqPresetDao().getByName("Громко")
        assertEquals("[1500,0,0,0,0,0,0,0,0,0]", restored?.bandLevels)
        assertEquals(
            listOf(ParametricBand.MAX_GAIN_MB),
            decodeParametricBands(restored?.parametricBands.orEmpty()).map { it.gainMb },
        )
    }

    private suspend fun restore(state: LibraryStateExport) =
        libraryStateBackup(database, mockk(relaxed = true)).restore(state, TrackMatcher(emptyList()))

    private fun exportedProfile(
        address: String,
        playbackSpeed: Int,
        outputGain: Int = 100,
        balance: Int = 0,
        delayMs: Int = 0,
    ) = AudioProfileExport(
        name = address,
        deviceAddress = address,
        deviceType = "bluetooth",
        eqPreset = "Flat",
        customBandLevels = "[0,0,0,0,0,0,0,0,0,0]",
        bassBoost = 0,
        virtualizer = 0,
        dynamicsEnabled = false,
        dynamicsPreset = "default",
        isActive = true,
        balance = balance,
        outputGain = outputGain,
        playbackSpeed = playbackSpeed,
        bluetoothDelayMs = delayMs,
    )
}

package dev.loklifay.kitsu.data.datastore

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A headset's own values win where it has them and the general ones fill the rest.
 * A press can only be traced back to the address of the output playing.
 */
class HeadsetButtonProfilesTest {

    private val general = BluetoothPreferences(
        experimentalClickWindow = 400,
        headsetButtonKeys = setOf(85),
        headsetLongPressMs = 600,
        headsetProfiles = mapOf(
            "AA:BB" to HeadsetButtonProfile(name = "G435", keys = setOf(126, 127), clickWindowMs = 250),
        ),
    )

    @Test
    fun `a headset's own values win and the rest come from the general settings`() {
        assertEquals(
            HeadsetButtonSettings(keys = setOf(126, 127), clickWindowMs = 250, longPressMs = 600),
            general.buttonSettingsFor("AA:BB"),
        )
    }

    @Test
    fun `an unknown or unreadable output uses the general settings`() {
        val expected = HeadsetButtonSettings(keys = setOf(85), clickWindowMs = 400, longPressMs = 600)

        assertEquals(expected, general.buttonSettingsFor("CC:DD"))
        assertEquals(expected, general.buttonSettingsFor(null))
    }

    @Test
    fun `profiles survive the round trip, and a damaged value means none rather than a crash`() {
        assertEquals(general.headsetProfiles, decodeHeadsetProfiles(encodeHeadsetProfiles(general.headsetProfiles)))
        assertEquals(emptyMap<String, HeadsetButtonProfile>(), decodeHeadsetProfiles("{not json"))
    }

    @Test
    fun `a profile saved before volume gestures existed reads with them off`() {
        val stored = decodeHeadsetProfiles("""{"AA:BB":{"name":"G435","clickWindowMs":250}}""")

        val profile = stored.getValue("AA:BB")
        assertEquals(false, profile.volumeGestures)
        assertEquals("next", profile.volumeUpUpAction)
        assertEquals("play_pause", profile.volumeMixedAction)
        assertEquals(true, profile.volumeReserveEdges)
    }

    @Test
    fun `timings outside what the app writes read back at the nearest end`() {
        val stored = decodeHeadsetProfiles(
            """{"AA:BB":{"name":"G435","clickWindowMs":2147483647,"longPressMs":-5}}""",
        )

        val profile = stored.getValue("AA:BB")
        assertEquals(1000, profile.clickWindowMs)
        assertEquals(300, profile.longPressMs)
    }

    @Test
    fun `a field written by a newer build does not make the profiles unreadable`() {
        val stored = readHeadsetProfiles("""{"AA:BB":{"name":"G435","futureOption":true}}""")

        assertEquals("G435", stored?.getValue("AA:BB")?.name)
    }

    @Test
    fun `a damaged value reads as unknown, so an edit can refuse to overwrite it`() {
        assertNull(readHeadsetProfiles("{not json"))
        assertEquals(emptyMap<String, HeadsetButtonProfile>(), readHeadsetProfiles(null))
    }
}

package dev.loklifay.kitsu.util

import java.util.Locale
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ExtensionsTest {

    private lateinit var previousLocale: Locale

    @BeforeEach
    fun setUp() {
        // Pin the locale so String.format's decimal separator is deterministic across machines.
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(previousLocale)
    }

    @Test
    fun `formatDuration under an hour uses m ss`() {
        assertEquals("0:00", 0L.formatDuration())
        assertEquals("0:05", 5_000L.formatDuration())
        assertEquals("3:45", (3 * 60_000L + 45_000L).formatDuration())
    }

    @Test
    fun `formatDuration over an hour uses h mm ss`() {
        val oneHourTwoMinThreeSec = 3_600_000L + 2 * 60_000L + 3_000L
        assertEquals("1:02:03", oneHourTwoMinThreeSec.formatDuration())
        // Without the hour, an audiobook chapter would read "125:33".
        val twoHoursFiveMinThirtyThreeSec = 2 * 3_600_000L + 5 * 60_000L + 33_000L
        assertEquals("2:05:33", twoHoursFiveMinThirtyThreeSec.formatDuration())
    }

    @Test
    fun `formatDuration reads a position it does not know yet as zero`() {
        assertEquals("0:00", (-1L).formatDuration())
    }
}

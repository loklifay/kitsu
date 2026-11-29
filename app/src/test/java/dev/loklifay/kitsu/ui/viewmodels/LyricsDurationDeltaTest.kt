package dev.loklifay.kitsu.ui.viewmodels

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An LRCLIB upload's timing fits only a recording of about the same length, so the preview says how far off it is. */
class LyricsDurationDeltaTest {

    @Test
    fun `the difference is in whole seconds, positive when the upload is longer`() {
        assertEquals(3, durationDeltaSeconds(213.4, 210_000))
        assertEquals(-12, durationDeltaSeconds(198.0, 210_000))
        assertEquals(0, durationDeltaSeconds(210.2, 210_000))
    }

    @Test
    fun `without both lengths there is nothing to say`() {
        assertNull(durationDeltaSeconds(null, 210_000))
        assertNull(durationDeltaSeconds(210.0, 0))
    }
}

package dev.loklifay.kitsu.ui.screens.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CopyrightYearsTest {

    @Test
    fun `the first year stands alone`() {
        assertEquals("2026", copyrightYears(2026))
    }

    @Test
    fun `later years become a range from the first`() {
        assertEquals("2026–2028", copyrightYears(2028))
    }
}

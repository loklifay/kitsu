package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AppReleaseTest {

    @Test
    fun `a tag gives the version code of its build date`() {
        assertEquals(20_261_213, versionCodeOfTag("v2026.12.13"))
        assertEquals(20_270_105, versionCodeOfTag("2027.1.5"))
    }

    @Test
    fun `a tag of another shape gives nothing`() {
        assertNull(versionCodeOfTag("v2026.12"))
        assertNull(versionCodeOfTag("v2026.12.13-beta"))
    }
}

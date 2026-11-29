package dev.loklifay.kitsu

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An activity built in Russian must not be rebuilt before the stored choice is even read. */
class LanguageToApplyTest {

    @Test
    fun `nothing read yet changes nothing`() {
        assertNull(languageToApply(stored = null, applied = "ru"))
    }

    @Test
    fun `the language already applied changes nothing`() {
        assertNull(languageToApply(stored = "ru", applied = "ru"))
    }

    @Test
    fun `a new choice is applied`() {
        assertEquals("en", languageToApply(stored = "en", applied = "ru"))
    }
}

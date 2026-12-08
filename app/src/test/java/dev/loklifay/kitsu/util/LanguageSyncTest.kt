package dev.loklifay.kitsu.util

import java.util.Locale
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** One language for every entry point: the stored choice, the cache and the system's per-app locales agree. */
class LanguageSyncTest {

    @Test
    fun `an in-app choice is handed to the system`() {
        assertEquals(LanguageSync.Apply("en"), languageSyncOf(stored = "en", synced = "ru", system = "ru"))
    }

    @Test
    fun `a choice made in the system settings is followed`() {
        assertEquals(
            LanguageSync.Follow(AppLanguage.SYSTEM),
            languageSyncOf(stored = "ru", synced = "ru", system = AppLanguage.SYSTEM),
        )
    }

    @Test
    fun `a choice stored before the first sync is handed to the system`() {
        assertEquals(
            LanguageSync.Apply("ru"),
            languageSyncOf(stored = "ru", synced = null, system = AppLanguage.SYSTEM),
        )
    }

    @Test
    fun `a system choice made before the first sync wins over the default`() {
        assertEquals(
            LanguageSync.Follow("en"),
            languageSyncOf(stored = AppLanguage.SYSTEM, synced = null, system = "en"),
        )
    }

    @Test
    fun `an agreed choice changes nothing`() {
        assertEquals(LanguageSync.InSync, languageSyncOf(stored = "ru", synced = "ru", system = "ru"))
    }

    @Test
    fun `below Android 13 a new choice is cached`() {
        assertEquals(LanguageSync.Apply("en"), languageSyncOf(stored = "en", synced = "ru", system = null))
        assertEquals(
            LanguageSync.Apply(AppLanguage.SYSTEM),
            languageSyncOf(stored = AppLanguage.SYSTEM, synced = null, system = null),
        )
    }

    @Test
    fun `below Android 13 a cached choice changes nothing`() {
        assertEquals(LanguageSync.InSync, languageSyncOf(stored = "ru", synced = "ru", system = null))
    }

    @Test
    fun `only a shipped language maps to a locale`() {
        assertEquals(Locale.forLanguageTag("en"), AppLanguage.localeOf("en"))
        assertEquals(Locale.forLanguageTag("ru"), AppLanguage.localeOf("ru"))
        assertNull(AppLanguage.localeOf(AppLanguage.SYSTEM))
        assertNull(AppLanguage.localeOf("de"))
        assertNull(AppLanguage.localeOf(null))
    }

    @Test
    fun `a per-app locale maps back to its language`() {
        assertEquals("ru", AppLanguage.choiceOf(Locale.forLanguageTag("ru-RU")))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.choiceOf(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.choiceOf(Locale.forLanguageTag("de")))
    }
}

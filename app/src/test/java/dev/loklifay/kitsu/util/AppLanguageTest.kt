package dev.loklifay.kitsu.util

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Below Android 13 every component context is built in the cached language; from 13 the system does it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en")
class AppLanguageTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a choice maps to the per-app locales the system is given`() {
        assertEquals(LocaleList(Locale.forLanguageTag("ru")), AppLanguage.localesOf("ru"))
        assertTrue(AppLanguage.localesOf(AppLanguage.SYSTEM).isEmpty)
        assertTrue(AppLanguage.localesOf("de").isEmpty)
    }

    @Test
    fun `the override carries the locale and leaves everything else to the system`() {
        val override = checkNotNull(AppLanguage.overrideOf("ru"))

        assertEquals(LocaleList(Locale.forLanguageTag("ru")), override.locales)
        assertEquals(Configuration.UI_MODE_TYPE_UNDEFINED or Configuration.UI_MODE_NIGHT_UNDEFINED, override.uiMode)
        assertEquals(0f, override.fontScale)
        assertEquals(Configuration.DENSITY_DPI_UNDEFINED, override.densityDpi)
        assertEquals(Configuration.ORIENTATION_UNDEFINED, override.orientation)
        assertNull(AppLanguage.overrideOf(AppLanguage.SYSTEM))
    }

    @Test
    fun `below Android 13 a context is built in the chosen language`() {
        val wrapped = AppLanguage.wrap(context, choice = "ru", sdk = Build.VERSION_CODES.S_V2)

        assertEquals(Locale.forLanguageTag("ru"), wrapped.resources.configuration.locales[0])
    }

    @Test
    fun `from Android 13 a context is left to the system`() {
        assertSame(context, AppLanguage.wrap(context, choice = "ru", sdk = Build.VERSION_CODES.TIRAMISU))
        assertSame(context, AppLanguage.wrap(context, choice = AppLanguage.SYSTEM, sdk = Build.VERSION_CODES.S_V2))
    }

    @Test
    fun `below Android 13 a remembered choice is what the next context is built in`() {
        AppLanguage.remember(context, "ru", sdk = Build.VERSION_CODES.S_V2)

        assertEquals("ru", AppLanguage.applied.value)
        assertEquals("ru", AppLanguage.synced(context, sdk = Build.VERSION_CODES.S_V2))
    }

    @Test
    fun `the next process starts in the cached language`() {
        val defaultLocale = Locale.getDefault()
        try {
            AppLanguage.remember(context, "ru", sdk = Build.VERSION_CODES.S_V2)
            AppLanguage.remember(context, AppLanguage.SYSTEM, sdk = Build.VERSION_CODES.TIRAMISU)

            val wrapped = AppLanguage.wrapApplication(context, sdk = Build.VERSION_CODES.S_V2)

            assertEquals("ru", AppLanguage.applied.value)
            assertEquals(Locale.forLanguageTag("ru"), wrapped.resources.configuration.locales[0])
            assertEquals(Locale.forLanguageTag("ru"), Locale.getDefault())
        } finally {
            Locale.setDefault(defaultLocale)
        }
    }

    @Test
    fun `a cache from before Android 13 is not taken for an agreement with the system`() {
        AppLanguage.remember(context, "ru", sdk = Build.VERSION_CODES.S_V2)

        assertNull(AppLanguage.synced(context, sdk = Build.VERSION_CODES.TIRAMISU))
    }
}

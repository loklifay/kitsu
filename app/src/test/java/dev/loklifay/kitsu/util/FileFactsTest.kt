package dev.loklifay.kitsu.util

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sizes outside Compose, such as the Wi-Fi notification's, use the interface language's units. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ru")
class FileFactsTest {

    private val facts = FileFacts.of(ApplicationProvider.getApplicationContext<Context>().resources)

    @Test
    fun `a size read from resources carries the translated unit`() {
        assertTrue(facts.fileSize(5L * 1024 * 1024).endsWith(" МБ"))
        assertTrue(facts.fileSize(512).endsWith(" Б"))
    }
}

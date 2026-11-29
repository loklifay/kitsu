package dev.loklifay.kitsu.service

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Files opened from outside the library get made-up ids, which the player screens key their state by. */
@RunWith(RobolectricTestRunner::class)
class ExternalMediaResolverTest {

    private val resolver = ExternalMediaResolver(ApplicationProvider.getApplicationContext())

    @Test
    fun `files opened one after another never share an id, and none is a library id`() {
        val first = resolver.parseUri(Uri.parse("file:///storage/emulated/0/Download/a.mp3"))
        val second = resolver.parseUri(Uri.parse("file:///storage/emulated/0/Download/b.mp3"))
        val reopened = resolver.parseUri(Uri.parse("file:///storage/emulated/0/Download/a.mp3"))

        assertEquals(3, setOf(first.id, second.id, reopened.id).size)
        assertTrue(listOf(first, second, reopened).all { it.id < 0 })
    }
}

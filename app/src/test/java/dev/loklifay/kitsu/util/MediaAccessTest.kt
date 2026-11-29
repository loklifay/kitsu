package dev.loklifay.kitsu.util

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The automatic scans wait on this, so a grant on the first run must reach them without a restart. */
@RunWith(RobolectricTestRunner::class)
class MediaAccessTest {

    private val application = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `a grant made after the process started shows once rechecked`() {
        shadowOf(application).denyPermissions(mediaReadPermission)
        val access = MediaAccess(application)
        assertFalse(access.granted.value)

        shadowOf(application).grantPermissions(mediaReadPermission)
        access.recheck()

        assertTrue(access.granted.value)
    }
}

package dev.loklifay.kitsu.util

import android.app.Application
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SystemCalendarDaysTest {

    private val zone = TimeZone.getDefault()

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    @Test
    fun `a new time zone is announced, the same day again is not`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))

        SystemCalendarDays(context).observe().test {
            assertEquals(ZoneId.of("Europe/Berlin"), awaitItem().zone)

            context.sendBroadcast(Intent(Intent.ACTION_TIME_CHANGED))
            shadowOf(Looper.getMainLooper()).idle()
            expectNoEvents()

            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
            context.sendBroadcast(Intent(Intent.ACTION_TIMEZONE_CHANGED))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(ZoneId.of("Asia/Tokyo"), awaitItem().zone)
            cancelAndIgnoreRemainingEvents()
        }
    }
}

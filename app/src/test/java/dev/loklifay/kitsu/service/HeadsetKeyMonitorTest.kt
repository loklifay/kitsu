package dev.loklifay.kitsu.service

import android.view.KeyEvent
import app.cash.turbine.test
import dev.loklifay.kitsu.ui.viewmodels.recordedKeys
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A recording takes exactly one press: its DOWN is what gets stored, and neither half of it may
 * also toggle playback. Outside a recording every key passes through untouched.
 */
class HeadsetKeyMonitorTest {

    private val monitor = HeadsetKeyMonitor()

    private fun key(keyCode: Int, action: Int, repeat: Int = 0) = mockk<KeyEvent> {
        every { this@mockk.keyCode } returns keyCode
        every { this@mockk.action } returns action
        every { repeatCount } returns repeat
    }

    @Test
    fun `outside a recording no key is taken`() {
        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN)))
        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_UP)))
    }

    @Test
    fun `a recording stores the first press and swallows both of its halves`() = runTest {
        monitor.recorded.test {
            monitor.startRecording()

            assertTrue(monitor.offer(key(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN)))
            assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, awaitItem())
            assertFalse(monitor.recording.value)
            assertTrue(monitor.offer(key(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_UP)))

            assertFalse(monitor.offer(key(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.ACTION_DOWN)))
        }
    }

    @Test
    fun `holding the recorded key swallows its repeats and release, and the next press passes`() {
        monitor.startRecording()
        monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN))

        assertTrue(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeat = 1)))
        assertTrue(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeat = 2)))
        assertTrue(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP)))

        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN)))
        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeat = 1)))
    }

    @Test
    fun `a headset that sends no release is not left with its keys taken`() {
        monitor.startRecording()
        monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN))

        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN)))
        assertFalse(monitor.wantsActivityKeys())
        assertFalse(monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP)))
    }

    @Test
    fun `the activity offers keys only while a recording is open or ending`() {
        assertFalse(monitor.wantsActivityKeys())

        monitor.startRecording()
        assertTrue(monitor.wantsActivityKeys())

        monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN))
        assertTrue(monitor.wantsActivityKeys())

        monitor.offer(key(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP))
        assertFalse(monitor.wantsActivityKeys())
    }

    @Test
    fun `recording play or pause claims both, since a toggling headset sends them by turns`() {
        val both = setOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE)

        assertEquals(both, recordedKeys(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(setOf(KeyEvent.KEYCODE_MEDIA_NEXT), recordedKeys(KeyEvent.KEYCODE_MEDIA_NEXT))
    }
}

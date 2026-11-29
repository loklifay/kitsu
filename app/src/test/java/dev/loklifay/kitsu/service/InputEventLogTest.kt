package dev.loklifay.kitsu.service

import android.view.KeyEvent
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The input monitor reads this log newest first, and a phone left recording all day must not grow
 * it without bound.
 */
class InputEventLogTest {

    private var now = 1_000L
    private val log = InputEventLog { now }

    @Test
    fun `the newest event comes first, stamped with when it arrived`() {
        log.record(InputSource.SESSION, "MEDIA_PLAY_PAUSE ↓")
        now = 1_250L
        log.record(InputSource.PLAYER, "PAUSE", "USER_REQUEST")

        val events = log.events.value
        assertEquals(listOf("PAUSE", "MEDIA_PLAY_PAUSE ↓"), events.map { it.name })
        assertEquals(listOf(1_250L, 1_000L), events.map { it.atMs })
        assertTrue(events[0].id > events[1].id)
    }

    @Test
    fun `the oldest events fall off once the log is full`() {
        repeat(250) { log.record(InputSource.ACTIVITY, "KEY $it") }

        val events = log.events.value
        assertEquals(200, events.size)
        assertEquals("KEY 249", events.first().name)
        assertEquals("KEY 50", events.last().name)
    }

    @Test
    fun `clearing empties the log and later events keep counting up`() {
        log.record(InputSource.CONTROLLER, "PLAY_PAUSE", "com.android.bluetooth")
        val before = log.events.value.single().id

        log.clear()
        log.record(InputSource.CONTROLLER, "SEEK_TO_NEXT", "com.android.bluetooth")

        assertTrue(log.events.value.single().id > before)
    }

    @Test
    fun `before any volume key the phone has pressed none`() {
        now = 5_000_000L

        assertFalse(log.sawLocalVolumeKeyWithin(300))
    }

    @Test
    fun `a volume key in the window marks only the steps right after it`() {
        mockkStatic(KeyEvent::class)
        try {
            every { KeyEvent.keyCodeToString(any()) } returns "KEYCODE_VOLUME_UP"
            val key = mockk<KeyEvent>(relaxed = true) {
                every { keyCode } returns KeyEvent.KEYCODE_VOLUME_UP
                every { action } returns KeyEvent.ACTION_DOWN
            }
            log.recordKey(key, InputSource.ACTIVITY)

            now += 100
            assertTrue(log.sawLocalVolumeKeyWithin(300))
            now += 400
            assertFalse(log.sawLocalVolumeKeyWithin(300))
        } finally {
            unmockkStatic(KeyEvent::class)
        }
    }
}

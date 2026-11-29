package dev.loklifay.kitsu.service

import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import dev.loklifay.kitsu.data.datastore.HeadsetButtonSettings
import dev.loklifay.kitsu.domain.model.GestureAction
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What one headset taught the counter about key-ups, and the presses it left pending, stay with that headset. */
@RunWith(RobolectricTestRunner::class)
class HeadsetButtonHandlerTest {

    private val actions = mutableListOf<String>()
    private val handler = HeadsetButtonHandler(onAction = actions::add)
    private val settings = HeadsetButtonSettings(keys = emptySet(), clickWindowMs = 300, longPressMs = 600)

    private fun press(source: String, action: Int) {
        val now = SystemClock.uptimeMillis()
        handler.handleMediaButton(KeyEvent(now, now, action, KeyEvent.KEYCODE_HEADSETHOOK, 0), settings, source)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    @Test
    fun `a headset without key-ups counts its press at once after another headset sent them`() {
        press("buds", KeyEvent.ACTION_DOWN)
        press("buds", KeyEvent.ACTION_UP)
        idle()

        press("g435", KeyEvent.ACTION_DOWN)
        idle()

        assertEquals(listOf(GestureAction.PLAY_PAUSE.key, GestureAction.PLAY_PAUSE.key), actions)
    }

    @Test
    fun `a press pending on one headset is not counted into another's`() {
        press("buds", KeyEvent.ACTION_DOWN)
        press("g435", KeyEvent.ACTION_DOWN)
        idle()

        assertEquals(listOf(GestureAction.PLAY_PAUSE.key), actions)
    }
}

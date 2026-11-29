package dev.loklifay.kitsu.service.playback

import android.media.AudioManager
import dev.loklifay.kitsu.data.datastore.BehaviorPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Which interruption preference answers which focus loss. A call is exclusive transient focus, a
 * notification is CAN_DUCK; swapped, the default would keep music playing quietly through a call.
 */
class AudioFocusMappingTest {

    private val prefs = BehaviorPreferences(onPhoneCall = "pause", onNotification = "duck")

    @Test
    fun `a call is answered by the phone-call preference`() {
        assertEquals(
            "pause",
            AudioFocusController.interruptionFor(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, prefs),
        )
    }

    @Test
    fun `a duckable interruption is answered by the notification preference`() {
        assertEquals(
            "duck",
            AudioFocusController.interruptionFor(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK, prefs),
        )
    }

    @Test
    fun `permanent loss is not an interruption and is handled on its own`() {
        assertNull(AudioFocusController.interruptionFor(AudioManager.AUDIOFOCUS_LOSS, prefs))
    }

    @Test
    fun `regaining focus is not an interruption either`() {
        assertNull(AudioFocusController.interruptionFor(AudioManager.AUDIOFOCUS_GAIN, prefs))
    }
}

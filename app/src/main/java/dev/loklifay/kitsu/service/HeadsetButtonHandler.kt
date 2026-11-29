package dev.loklifay.kitsu.service

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.HeadsetButtonSettings
import dev.loklifay.kitsu.data.datastore.buttonSettingsFor
import dev.loklifay.kitsu.domain.model.GestureAction

/**
 * Multi-press detection for headsets that do not signal it themselves (Logitech G-series): counts
 * presses inside the click window, then hands the configured action key to [onAction].
 */
class HeadsetButtonHandler(private val onAction: (String) -> Unit) {

    private val handler = Handler(Looper.getMainLooper())
    private var clickCount = 0
    private var longPressFired = false
    private var awaitingKeyUp = false

    // Some headsets only deliver ACTION_DOWN: until a source's ACTION_UP is seen its press counts at once, or it
    // would wait for an "up" that never comes and fire as a long press.
    private val sourcesSendingKeyUp = mutableSetOf<String>()
    private var source: String? = null
    private val deviceSendsKeyUp: Boolean get() = source in sourcesSendingKeyUp

    var preferences: BluetoothPreferences = BluetoothPreferences()

    /** The pressing headset's own values, set with each event: the same press must not switch halfway. */
    private var settings: HeadsetButtonSettings = BluetoothPreferences().buttonSettingsFor(null)

    private val resolveClicksRunnable = Runnable { resolveClicks() }
    private val longPressRunnable = Runnable {
        longPressFired = true
        awaitingKeyUp = false
        handler.removeCallbacks(resolveClicksRunnable)
        handleLongPress()
    }

    private var keyDownTime = 0L

    /** [source] names the pressing headset; a press from another one drops whatever the previous left pending. */
    fun handleMediaButton(event: KeyEvent, settings: HeadsetButtonSettings, source: String): Boolean {
        if (source != this.source) {
            release()
            this.source = source
        }
        if (event.action == KeyEvent.ACTION_DOWN && clickCount == 0 && !awaitingKeyUp) this.settings = settings

        when (event.action) {
            KeyEvent.ACTION_DOWN -> handleKeyDown(event)
            KeyEvent.ACTION_UP -> handleKeyUp()
        }
        return true
    }

    private fun handleKeyDown(event: KeyEvent) {
        if (event.repeatCount > 0) {
            // The key is being held: auto-repeat is the only long-press signal on ACTION_DOWN.
            if (!longPressFired) longPressRunnable.run()
            return
        }

        keyDownTime = SystemClock.uptimeMillis()
        longPressFired = false

        if (deviceSendsKeyUp) {
            awaitingKeyUp = true
            handler.postDelayed(longPressRunnable, settings.longPressMs.toLong())
        } else {
            registerClick()
        }
    }

    private fun handleKeyUp() {
        val wasWaiting = awaitingKeyUp
        val heldFor = SystemClock.uptimeMillis() - keyDownTime
        source?.let(sourcesSendingKeyUp::add)
        awaitingKeyUp = false
        handler.removeCallbacks(longPressRunnable)

        if (longPressFired) {
            longPressFired = false
            return
        }
        if (wasWaiting && heldFor < settings.longPressMs) registerClick()
    }

    private fun registerClick() {
        clickCount++
        handler.removeCallbacks(resolveClicksRunnable)
        handler.postDelayed(resolveClicksRunnable, settings.clickWindowMs.toLong())
    }

    private fun resolveClicks() {
        val count = clickCount
        clickCount = 0

        when (count) {
            0 -> Unit
            2 -> onAction(preferences.doubleTapAction)
            3 -> onAction(preferences.tripleTapAction)
            else -> onAction(GestureAction.PLAY_PAUSE.key)
        }
    }

    private fun handleLongPress() {
        clickCount = 0
        onAction(preferences.longPressAction)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        clickCount = 0
        awaitingKeyUp = false
        longPressFired = false
    }
}

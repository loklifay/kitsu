package dev.loklifay.kitsu.service

import android.view.KeyEvent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sees every headset key before anything acts on it, and can record the next one. Bluetooth keys go straight to the
 * session while wired and USB keys pass the activity first, so `KitsuLibraryCallback` and `MainActivity` both offer
 * here.
 */
@Singleton
class HeadsetKeyMonitor @Inject constructor() {

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val _recorded = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val recorded: SharedFlow<Int> = _recorded.asSharedFlow()

    // The key that ended a recording; its auto-repeats and release must not reach the player either.
    @Volatile
    private var swallowUpOf: Int? = null

    fun startRecording() {
        _recording.value = true
    }

    fun stopRecording() {
        _recording.value = false
    }

    /** Whether the activity has to offer its keys: only while a recording is open or ending. */
    fun wantsActivityKeys(): Boolean = _recording.value || swallowUpOf != null

    /** True when the event was taken by a recording and must not act. */
    fun offer(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP && swallowUpOf == event.keyCode) {
            swallowUpOf = null
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && swallowUpOf != null) {
            if (event.repeatCount > 0 && swallowUpOf == event.keyCode) return true
            // A fresh press: the recorded one ended without a release, as on headsets that send none.
            swallowUpOf = null
        }
        if (!_recording.value || event.action != KeyEvent.ACTION_DOWN) return false
        _recording.value = false
        swallowUpOf = event.keyCode
        _recorded.tryEmit(event.keyCode)
        return true
    }
}

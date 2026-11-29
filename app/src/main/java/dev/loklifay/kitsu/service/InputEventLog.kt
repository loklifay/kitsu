package dev.loklifay.kitsu.service

import android.view.KeyEvent
import androidx.media3.common.Player
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Where an input was seen, in the order a press travels. */
enum class InputSource {
    /** A key the focused window received: wired and USB headsets, keyboards, volume keys. */
    ACTIVITY,

    /** A media key the session was handed by the system: Bluetooth AVRCP, and what the window left. */
    SESSION,

    /** A player command from a controller: the notification, a watch, a car, Bluetooth transport controls. */
    CONTROLLER,

    /**
     * A step of the music volume, and the gesture two of them made. A headset that keeps its own
     * volume reports only the new level over AVRCP, never a key; this is all the app sees of it.
     */
    VOLUME,

    /** A motion gesture: the phone turned over or shaken. */
    SENSOR,

    /** What the player did in response, whatever asked for it. */
    PLAYER,
}

data class InputEvent(val id: Long, val atMs: Long, val source: InputSource, val name: String, val detail: String)

/**
 * Every input the app sees and what the player made of it, newest first. A diagnostic: a press
 * that reaches none of the [InputSource]s never reached the app at all.
 */
@Singleton
class InputEventLog @Inject constructor(private val clock: WallClock) {

    private val _events = MutableStateFlow<List<InputEvent>>(emptyList())
    val events: StateFlow<List<InputEvent>> = _events.asStateFlow()

    private var nextId = 0L

    @Volatile
    private var lastLocalVolumeKeyMs: Long? = null

    fun record(source: InputSource, name: String, detail: String = "") {
        KitsuLog.i(TAG, "$source $name $detail")
        val event = synchronized(this) { InputEvent(nextId++, clock.nowMs(), source, name, detail) }
        _events.update { (listOf(event) + it).take(CAPACITY) }
    }

    fun recordKey(event: KeyEvent, source: InputSource) {
        if (source == InputSource.ACTIVITY && event.keyCode in VOLUME_KEYS) lastLocalVolumeKeyMs = clock.nowMs()
        val action = if (event.action == KeyEvent.ACTION_DOWN) "↓" else "↑"
        val repeat = if (event.repeatCount > 0) " ×${event.repeatCount}" else ""
        record(
            source = source,
            name = "${KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")} $action$repeat",
            detail = event.device?.name.orEmpty(),
        )
    }

    /** A phone volume key the system handed to the session rather than to the window. */
    fun recordPhoneVolumeKey(name: String) {
        lastLocalVolumeKeyMs = clock.nowMs()
        record(InputSource.VOLUME, name, "phone key")
    }

    /** Whether the phone's own volume key was seen this recently: that step is not the headset's. */
    fun sawLocalVolumeKeyWithin(windowMs: Long): Boolean =
        lastLocalVolumeKeyMs?.let { clock.nowMs() - it < windowMs } == true

    /** The newest thing that asked for something, as opposed to what the player did about it. */
    fun lastCause(): InputEvent? = _events.value.firstOrNull { it.source != InputSource.PLAYER }

    fun clear() {
        _events.value = emptyList()
    }

    private companion object {
        const val TAG = "InputEventLog"
        const val CAPACITY = 200
        val VOLUME_KEYS = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)
    }
}

fun playerCommandName(command: Int): String = PLAYER_COMMAND_NAMES[command] ?: "COMMAND_$command"

private val PLAYER_COMMAND_NAMES = mapOf(
    Player.COMMAND_PLAY_PAUSE to "PLAY_PAUSE",
    Player.COMMAND_PREPARE to "PREPARE",
    Player.COMMAND_STOP to "STOP",
    Player.COMMAND_SEEK_TO_DEFAULT_POSITION to "SEEK_TO_DEFAULT_POSITION",
    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM to "SEEK_IN_CURRENT_MEDIA_ITEM",
    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM to "SEEK_TO_PREVIOUS_MEDIA_ITEM",
    Player.COMMAND_SEEK_TO_PREVIOUS to "SEEK_TO_PREVIOUS",
    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM to "SEEK_TO_NEXT_MEDIA_ITEM",
    Player.COMMAND_SEEK_TO_NEXT to "SEEK_TO_NEXT",
    Player.COMMAND_SEEK_TO_MEDIA_ITEM to "SEEK_TO_MEDIA_ITEM",
    Player.COMMAND_SEEK_BACK to "SEEK_BACK",
    Player.COMMAND_SEEK_FORWARD to "SEEK_FORWARD",
    Player.COMMAND_SET_SPEED_AND_PITCH to "SET_SPEED_AND_PITCH",
    Player.COMMAND_SET_SHUFFLE_MODE to "SET_SHUFFLE_MODE",
    Player.COMMAND_SET_REPEAT_MODE to "SET_REPEAT_MODE",
    Player.COMMAND_SET_VOLUME to "SET_VOLUME",
    Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS to "SET_DEVICE_VOLUME",
    Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS to "ADJUST_DEVICE_VOLUME",
    Player.COMMAND_SET_MEDIA_ITEM to "SET_MEDIA_ITEM",
    Player.COMMAND_CHANGE_MEDIA_ITEMS to "CHANGE_MEDIA_ITEMS",
    Player.COMMAND_RELEASE to "RELEASE",
)

package dev.loklifay.kitsu.ui.navigation

import dev.loklifay.kitsu.ui.screens.settings.SettingsTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The setting a sub-screen should scroll to and flash after a settings search hit. Addressed by screen as well as
 * title, since one title exists on several screens; the target drops it after the flash.
 */
object SettingsSearchRequest {
    private val _pending = MutableStateFlow<Pending?>(null)
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    fun request(target: SettingsTarget, title: String, parent: String? = null) {
        _pending.value = Pending(target, title, parent)
    }

    fun consume() {
        _pending.value = null
    }

    /** [parent] is the setting [title] is drawn under; the screen falls back to it while [title] is hidden. */
    data class Pending(val target: SettingsTarget, val title: String, val parent: String? = null)
}

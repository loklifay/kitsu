package dev.loklifay.kitsu.service.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Keeps shuffle and repeat across service instances. It watches the player, so the widget, Android Auto
 * and the headset persist the modes like the player screen does.
 */
@UnstableApi
@ServiceScoped
class PlaybackModePersistence @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    /** True while the stored modes are put back, which must not write themselves back. */
    private var restoring = false

    /** A mode someone changed while the stored ones were still being read wins over them. */
    private var changedBeforeRestore = false
    private var restored = false

    private val playerListener = object : Player.Listener {
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = onModeChanged()

        override fun onRepeatModeChanged(repeatMode: Int) = onModeChanged()
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        host.sessionPlayer.addListener(playerListener)
        scope.launch {
            val shuffle = userPreferencesRepository.readPreference(PreferenceKeys.SHUFFLE_ENABLED, false)
            val repeat = userPreferencesRepository.readPreference(PreferenceKeys.REPEAT_MODE, Player.REPEAT_MODE_OFF)
            // Re-read: detach may have run while the preferences were being read.
            val player = this@PlaybackModePersistence.host?.sessionPlayer ?: return@launch
            if (!changedBeforeRestore) {
                restoring = true
                player.shuffleModeEnabled = shuffle
                player.repeatMode = repeat
                restoring = false
            }
            restored = true
        }
    }

    private fun onModeChanged() {
        if (restoring) return
        if (!restored) changedBeforeRestore = true
        persist()
    }

    override fun detach() {
        host?.sessionPlayer?.removeListener(playerListener)
        host = null
    }

    private fun persist() {
        val player = host?.sessionPlayer ?: return
        val shuffle = player.shuffleModeEnabled
        val repeat = player.repeatMode
        scope.launch {
            userPreferencesRepository.updatePreference(PreferenceKeys.SHUFFLE_ENABLED, shuffle)
            userPreferencesRepository.updatePreference(PreferenceKeys.REPEAT_MODE, repeat)
        }
    }
}

@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator

/**
 * What a headset press or a volume gesture can be set to do. [key] is the stored value, the one
 * `SessionCommandCoordinator.perform(key)` runs, so any of these works on any press.
 */
enum class PressAction(val key: String, @param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    PLAY_PAUSE(GestureAction.PLAY_PAUSE.key, R.string.gesture_action_play_pause, Lucide.drawable.lucide_ic_circle_play),
    NEXT(GestureAction.NEXT.key, R.string.gesture_action_next, Lucide.drawable.lucide_ic_skip_forward),
    PREVIOUS(GestureAction.PREVIOUS.key, R.string.gesture_action_previous, Lucide.drawable.lucide_ic_skip_back),
    SEEK_FORWARD(
        GestureAction.SEEK_FORWARD.key,
        R.string.gesture_action_seek_forward,
        Lucide.drawable.lucide_ic_fast_forward,
    ),
    SEEK_BACK(GestureAction.SEEK_BACK.key, R.string.gesture_action_seek_back, Lucide.drawable.lucide_ic_rewind),
    FAVORITE(GestureAction.FAVORITE.key, R.string.gesture_action_favorite, Lucide.drawable.lucide_ic_heart),
    SHUFFLE(GestureAction.SHUFFLE.key, R.string.gesture_action_shuffle, Lucide.drawable.lucide_ic_shuffle),
    ASSISTANT(SessionCommandCoordinator.ASSISTANT_ACTION, R.string.bt_voice_assistant, Lucide.drawable.lucide_ic_mic),
    NONE(GestureAction.NONE.key, R.string.gesture_action_none, Lucide.drawable.lucide_ic_ban),
    ;

    companion object {
        /** A stored key nothing here knows does nothing when pressed, which is what [NONE] says. */
        fun of(key: String): PressAction = entries.firstOrNull { it.key == key } ?: NONE

        val DOUBLE_TAP_CHOICES = listOf(NEXT, PREVIOUS, SEEK_FORWARD, SEEK_BACK, FAVORITE, SHUFFLE, NONE)
        val TRIPLE_TAP_CHOICES = listOf(PREVIOUS, NEXT, SEEK_BACK, SEEK_FORWARD, FAVORITE, SHUFFLE, NONE)
        val LONG_PRESS_CHOICES = listOf(ASSISTANT, FAVORITE, SHUFFLE, NEXT, PREVIOUS, NONE)
        val VOLUME_CHOICES = listOf(PLAY_PAUSE, NEXT, PREVIOUS, SEEK_FORWARD, SEEK_BACK, FAVORITE, SHUFFLE, NONE)
    }
}

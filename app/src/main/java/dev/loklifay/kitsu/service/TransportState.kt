@file:OptIn(UnstableApi::class)

package dev.loklifay.kitsu.service

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util

/**
 * Whether the player means to play, buffering included, as a toggle press acts on it. Listening time
 * and timers read [Player.isPlaying] instead.
 */
internal fun Player.showsPause(): Boolean = !Util.shouldShowPlayButton(this)

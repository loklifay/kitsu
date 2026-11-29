package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.KitsuLog

/** A player for files outside the queue; [onEnded] at the end or on error, [onInterrupted] on focus loss. */
internal fun previewPlayer(context: Context, onEnded: () -> Unit, onInterrupted: () -> Unit): ExoPlayer =
    ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .also { it.addListener(previewListener(onEnded, onInterrupted)) }

internal fun previewListener(onEnded: () -> Unit, onInterrupted: () -> Unit) = object : Player.Listener {
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) onEnded()
    }

    override fun onPlayerError(error: PlaybackException) {
        KitsuLog.w("PreviewPlayer", "Preview could not play", error, category = ErrorCategory.PLAYBACK)
        onEnded()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && reason in SYSTEM_PAUSES) onInterrupted()
    }
}

private val SYSTEM_PAUSES = setOf(
    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS,
    Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
)

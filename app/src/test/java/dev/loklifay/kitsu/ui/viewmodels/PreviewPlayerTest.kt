package dev.loklifay.kitsu.ui.viewmodels

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Listening to a copy or a trim is playback like any other: it holds focus, and a file that will not play ends it. */
@RunWith(RobolectricTestRunner::class)
class PreviewPlayerTest {

    @Test
    fun `a preview plays as music and asks for focus`() {
        val player = previewPlayer(ApplicationProvider.getApplicationContext(), onEnded = {}, onInterrupted = {})

        assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
        assertEquals(C.AUDIO_CONTENT_TYPE_MUSIC, player.audioAttributes.contentType)
        player.release()
    }

    @Test
    fun `a file that will not play ends the preview instead of leaving it running`() {
        var ended = false
        val listener = previewListener(onEnded = { ended = true }, onInterrupted = {})

        listener.onPlayerError(PlaybackException("unreadable", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))

        assertTrue(ended)
    }

    @Test
    fun `focus lost or headphones pulled pause the preview, a tap on pause does not count`() {
        var interrupted = 0
        val listener = previewListener(onEnded = {}, onInterrupted = { interrupted++ })

        listener.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        listener.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
        listener.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        assertEquals(2, interrupted)
    }
}

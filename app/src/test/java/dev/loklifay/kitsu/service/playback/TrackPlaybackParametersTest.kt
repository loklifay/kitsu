package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The speed and pitch kept for single tracks live in one preference as JSON and win over the base speed. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackPlaybackParametersTest {

    private val player = mockk<Player>(relaxed = true)
    private val listener = slot<Player.Listener>()
    private var playing = PlaybackParameters(1f, 1.1f)

    private fun item(id: Long) = MediaItem.Builder().setMediaId(id.toString()).build()

    private fun attach(): TrackPlaybackParameters {
        every { player.addListener(capture(listener)) } returns Unit
        every { player.currentMediaItem } returns null
        every { player.playbackParameters } answers { playing }
        every { player.setPlaybackParameters(any()) } answers { playing = firstArg() }
        every { player.setPlaybackSpeed(any()) } answers { playing = playing.withSpeed(firstArg()) }
        val preferences = mockk<UserPreferencesRepository> {
            every { preferenceFlow(PreferenceKeys.TRACK_PLAYBACK_PARAMS, "") } returns
                flowOf(encodeTrackParameters(mapOf(7L to PlaybackParameters(1.25f, 0.9f))))
        }
        return TrackPlaybackParameters(preferences, TestScope(UnconfinedTestDispatcher())).apply {
            attach(
                PlaybackHost(
                    exoPlayer = mockk<ExoPlayer>(relaxed = true),
                    endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                    sessionPlayer = player,
                    session = mockk<MediaLibrarySession>(relaxed = true),
                ),
            )
        }
    }

    @Test
    fun `what is written reads back`() {
        val kept = mapOf(7L to PlaybackParameters(1.25f, 0.9f), 12L to PlaybackParameters(0.8f, 1f))

        assertEquals(kept, decodeTrackParameters(encodeTrackParameters(kept)))
    }

    @Test
    fun `nothing stored or a damaged value keeps nothing`() {
        assertTrue(decodeTrackParameters("").isEmpty())
        assertTrue(decodeTrackParameters("[1,2]").isEmpty())
    }

    @Test
    fun `an entry it cannot read is dropped, the rest survive`() {
        val decoded = decodeTrackParameters("""{"x":[1.5,1],"3":[0,1],"4":[1.5]}""")

        assertEquals(mapOf(4L to PlaybackParameters(1.5f, 1f)), decoded)
    }

    @Test
    fun `an output speed on a track without its own pair applies at once and keeps the pitch`() {
        val parameters = attach()
        listener.captured.onMediaItemTransition(item(8), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)

        assertTrue(parameters.setBaseSpeed(1.5f))

        assertEquals(PlaybackParameters(1.5f, 1.1f), playing)
    }

    @Test
    fun `a kept track plays on at its own pair and the output speed waits for the next track`() {
        val parameters = attach()
        listener.captured.onMediaItemTransition(item(7), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)

        parameters.setBaseSpeed(1.5f)

        assertEquals(PlaybackParameters(1.25f, 0.9f), playing)
        assertEquals(PlaybackParameters(1.5f, 1.1f), parameters.effectiveFor(item(8), playing))
        listener.captured.onMediaItemTransition(item(8), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertEquals(PlaybackParameters(1.5f, 1.1f), playing)
    }

    @Test
    fun `an output speed on a kept track is announced as the new base`() {
        val parameters = attach()
        listener.captured.onMediaItemTransition(item(7), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)

        parameters.setBaseSpeed(1.5f)

        assertEquals(PlaybackParameters(1.5f, 1.1f), parameters.baseline.value)
    }
}

package dev.loklifay.kitsu.service.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.domain.model.CrossfadeMode
import dev.loklifay.kitsu.domain.model.FadeCurve
import dev.loklifay.kitsu.util.Constants
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Which transitions are faded: an album in order is gapless in the album-aware modes however the
 * queue was built, a shuffled album is not, and seamless joints keep near-silent folder neighbours gapless.
 */
class CrossfadeSettingsTest {

    @Test
    fun `the next track of the same album and disc continues it`() {
        assertTrue(continuesAlbum(track(album = 1, number = 3), track(album = 1, number = 4)))
    }

    @Test
    fun `tracks of one album out of order do not continue it`() {
        assertFalse(continuesAlbum(track(album = 1, number = 7), track(album = 1, number = 3)))
    }

    @Test
    fun `a new disc or another album does not continue it`() {
        assertFalse(continuesAlbum(track(album = 1, number = 12, disc = 1), track(album = 1, number = 13, disc = 2)))
        assertFalse(continuesAlbum(track(album = 1, number = 3), track(album = 2, number = 4)))
    }

    @Test
    fun `a missing disc is the first one and missing numbers leave the album to decide`() {
        assertTrue(continuesAlbum(track(album = 1, number = 3, disc = null), track(album = 1, number = 4, disc = 1)))
        assertTrue(continuesAlbum(track(album = 1, number = null), track(album = 1, number = 9)))
    }

    @Test
    fun `tracks without an album never continue one`() {
        assertFalse(continuesAlbum(track(album = null, number = 3), track(album = null, number = 4)))
    }

    @Test
    fun `each mode fades what it says`() {
        val inOrder = track(album = 1, number = 3) to track(album = 1, number = 4)
        val unrelated = track(album = 1, number = 3) to track(album = 2, number = 1)

        CrossfadeMode.entries.forEach { mode ->
            val settings = CrossfadeSettings(durationMs = 6_000L, curve = FadeCurve.LINEAR, mode = mode)
            val expected = when (mode) {
                CrossfadeMode.ALWAYS -> listOf(true, true, true)
                CrossfadeMode.SHUFFLE_ONLY -> listOf(false, true, false)
                CrossfadeMode.EXCEPT_ALBUM, CrossfadeMode.SMART -> listOf(false, false, true)
            }
            val actual = listOf(
                settings.fades(inOrder.first, inOrder.second, shuffled = false),
                settings.fades(inOrder.first, inOrder.second, shuffled = true),
                settings.fades(unrelated.first, unrelated.second, shuffled = false),
            )
            assertEquals(expected, actual, "$mode")
        }
    }

    @Test
    fun `tracks of one folder with next to no silence between them join seamlessly`() {
        assertTrue(joinsSeamlessly(track(folder = 4), track(folder = 4), gapMs = 300L))
    }

    @Test
    fun `a pause, another folder or an unmeasured joint is not seamless`() {
        assertFalse(joinsSeamlessly(track(folder = 4), track(folder = 4), gapMs = SEAMLESS_GAP_MS))
        assertFalse(joinsSeamlessly(track(folder = 4), track(folder = 5), gapMs = 0L))
        assertFalse(joinsSeamlessly(track(folder = 4), track(folder = 4), gapMs = null))
    }

    @Test
    fun `a seamless joint is kept only in the album-aware modes and only when asked`() {
        val outgoing = track(folder = 4)
        val incoming = track(folder = 4)

        CrossfadeMode.entries.forEach { mode ->
            val kept = CrossfadeSettings(6_000L, FadeCurve.LINEAR, mode, keepsSeamlessJoints = true)
            val ignored = kept.copy(keepsSeamlessJoints = false)
            val keepsAlbums = mode == CrossfadeMode.EXCEPT_ALBUM || mode == CrossfadeMode.SMART
            assertEquals(!keepsAlbums, kept.fades(outgoing, incoming, shuffled = true, gapMs = 0L), "$mode")
            assertTrue(ignored.fades(outgoing, incoming, shuffled = true, gapMs = 0L), "$mode")
        }
    }

    @Test
    fun `a pause after each track turns the crossfade off`() {
        val settings = CrossfadeSettings.of(PlaybackPreferences(crossfadeDuration = 6, pauseAfterEachTrack = true))

        assertFalse(settings.enabled)
        assertFalse(settings.followsSilence)
    }

    @Test
    fun `an output that rules crossfading out turns it off the same way`() {
        val settings = CrossfadeSettings.of(PlaybackPreferences(crossfadeDuration = 6), allowed = false)

        assertFalse(settings.enabled)
        assertFalse(settings.followsSilence)
    }

    @Test
    fun `an unknown stored mode reads as smart`() {
        CrossfadeMode.entries.forEach { assertEquals(it, CrossfadeMode.fromKey(it.key)) }
        assertEquals(CrossfadeMode.SMART, CrossfadeMode.fromKey("sometimes"))
    }

    /** The album and folder ids travel in the extras, and a JVM test has no real [Bundle]. */
    private fun track(album: Long? = null, number: Int? = null, disc: Int? = 1, folder: Long? = null): MediaItem {
        val extras = mockk<Bundle> {
            every { getLong(Constants.EXTRA_ALBUM_ID) } returns (album ?: 0L)
            every { getLong(Constants.EXTRA_FOLDER_ID) } returns (folder ?: 0L)
        }
        return MediaItem.Builder()
            .setMediaId("${album}_${number}_$folder")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTrackNumber(number)
                    .setDiscNumber(disc)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }
}

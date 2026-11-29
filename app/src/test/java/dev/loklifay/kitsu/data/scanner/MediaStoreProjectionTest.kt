package dev.loklifay.kitsu.data.scanner

import android.provider.MediaStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `genre`, `bitrate`, `album_artist` are API 30 and `samplerate`/`bits_per_sample` API 36 (`api-versions.xml`);
 * a provider rejects the whole query on an unknown column, so the projection is per-platform with a fallback.
 */
class MediaStoreProjectionTest {

    @Test
    fun `below API 30 nothing beyond the original columns is asked for`() {
        val projections = audioProjections(sdkInt = 26)

        assertEquals(1, projections.size)
        assertFalse(MediaStore.Audio.Media.GENRE in projections.single())
        assertFalse(MediaStore.Audio.Media.ALBUM_ARTIST in projections.single())
    }

    @Test
    fun `from API 30 the indexed tags are asked for, with the plain columns to fall back to`() {
        val projections = audioProjections(sdkInt = 30)

        assertEquals(2, projections.size)
        assertTrue(MediaStore.Audio.Media.GENRE in projections.first())
        assertTrue(MediaStore.Audio.Media.BITRATE in projections.first())
        assertTrue(MediaStore.Audio.Media.ALBUM_ARTIST in projections.first())
        assertFalse(MediaStore.Audio.AudioColumns.SAMPLERATE in projections.first())
    }

    @Test
    fun `the flagged format columns are tried first on API 36 and dropped on rejection`() {
        val projections = audioProjections(sdkInt = 36)

        assertEquals(3, projections.size)
        assertTrue(MediaStore.Audio.AudioColumns.SAMPLERATE in projections[0])
        assertTrue(MediaStore.Audio.AudioColumns.BITS_PER_SAMPLE in projections[0])
        // Dropping them must not cost the API 30 columns as well.
        assertTrue(MediaStore.Audio.Media.GENRE in projections[1])
        assertFalse(MediaStore.Audio.AudioColumns.SAMPLERATE in projections[1])
    }

    @Test
    fun `every projection carries the columns a track cannot be built without`() {
        val required = listOf(
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_MODIFIED,
        )

        for (projection in audioProjections(sdkInt = 36)) {
            assertTrue(projection.toList().containsAll(required)) { projection.joinToString() }
        }
    }
}

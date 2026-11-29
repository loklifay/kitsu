package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * A trim cuts the file the editor opened or nothing: once the track's row names another file, or the file is
 * no longer the version that was opened, the file now at that path is left as it is.
 */
class AudioTrimmerSourceTest {

    @TempDir
    lateinit var folder: File

    private var rowPath = ""
    private val database = mockk<KitsuDatabase> {
        every { trackDao() } returns mockk {
            coEvery { getTrackById(TRACK_ID) } answers {
                TrackEntity(
                    id = TRACK_ID,
                    title = "Song",
                    artist = "Artist",
                    duration = 60_000,
                    filePath = rowPath,
                    fileName = File(rowPath).name,
                    fileSize = 1024,
                )
            }
        }
    }
    private val trimmedLyrics = mockk<TrimmedLyrics>(relaxed = true)
    private val trimmer = AudioTrimmer(
        context = mockk(relaxed = true),
        fileTagWriter = mockk(relaxed = true),
        fileReplacer = mockk(relaxed = true),
        fileMutations = FileMutations(),
        mediaScannerService = mockk(relaxed = true),
        userPreferencesRepository = mockk(relaxed = true),
        database = database,
        bookmarkDao = mockk(relaxed = true),
        trackStatsDao = mockk(relaxed = true),
        waveformCacheService = mockk { coEvery { cachedWaveform(any()) } returns null },
        replacedFiles = mockk(relaxed = true),
        trimmedLyrics = trimmedLyrics,
    )
    private val plan = TrimPlan.of(sourceDurationUs = 60_000_000, startUs = 5_000_000, endUs = 60_000_000)

    @Test
    fun `a replace of a path the track has moved away from is refused`() = runTest {
        val opened = File(folder, "song.mp3").apply { writeText("another track") }
        rowPath = File(folder, "moved.mp3").path

        val result = trimmer.trim(TRACK_ID, opened.path, plan, TrimMode.REPLACE)

        assertEquals(TrimResult.Failed(TrimFailure.SOURCE_CHANGED), result)
        assertEquals("another track", opened.readText())
        coVerify(exactly = 0) { trimmedLyrics.capture(any()) }
    }

    @Test
    fun `a replace of a file rewritten after the editor opened is refused`() = runTest {
        val source = File(folder, "song.mp3").apply { writeText("audio") }
        rowPath = source.path
        val opened = FileVersion.of(source)
        source.writeText("rewritten elsewhere")

        val result = trimmer.trim(TRACK_ID, source.path, plan, TrimMode.REPLACE, opened = opened)

        assertEquals(TrimResult.Failed(TrimFailure.SOURCE_CHANGED), result)
        assertEquals("rewritten elsewhere", source.readText())
    }

    private companion object {
        const val TRACK_ID = 3L
    }
}

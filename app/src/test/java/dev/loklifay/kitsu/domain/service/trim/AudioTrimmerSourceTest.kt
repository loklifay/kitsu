package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test

/**
 * A trim cuts the file the editor opened or nothing: once the track's row names another file, or the file is
 * no longer the version that was opened, the file now at that path is left as it is.
 */
class AudioTrimmerSourceTest {

    /** Not a `@TempDir`: Windows keeps a mapped file open, and JUnit fails on a folder it cannot delete. */
    private val folder = Files.createTempDirectory("kitsu-trim-source").toFile()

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
    private val fileReplacer = mockk<FileReplacer>(relaxed = true)
    private val trimmer = AudioTrimmer(
        context = mockk(relaxed = true) { every { cacheDir } answers { File(folder, "cache") } },
        fileTagWriter = mockk(relaxed = true),
        fileReplacer = fileReplacer,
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
    private val shortPlan = TrimPlan.edges(sourceDurationUs = 2_000_000, headUs = 0, tailUs = 500_000)

    @AfterEach
    fun tearDown() {
        folder.deleteRecursively()
    }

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

    @Test
    fun `a share of a path the track has moved away from is refused`() = runTest {
        val opened = tone("song.wav")
        rowPath = File(folder, "moved.wav").path

        val result = trimmer.renderForSharing(TRACK_ID, opened.path, shortPlan)

        assertEquals(TrimResult.Failed(TrimFailure.SOURCE_CHANGED), result)
    }

    @Test
    fun `a share is rendered from the opened version of the file only`() = runTest {
        val source = tone("song.wav")
        rowPath = source.path
        val opened = FileVersion.of(source)

        assertInstanceOf(
            TrimResult.Done::class.java,
            trimmer.renderForSharing(TRACK_ID, source.path, shortPlan, opened),
        )
        assertEquals(
            TrimResult.Failed(TrimFailure.SOURCE_CHANGED),
            trimmer.renderForSharing(TRACK_ID, source.path, shortPlan, opened.copy(length = opened.length - 1)),
        )
    }

    @Test
    fun `a flac damaged in the middle is not replaced by the part before the damage`() = runTest {
        val source = tone("song.flac")
        rowPath = source.path
        val damaged = source.readBytes().also { bytes ->
            val middleFrame = FlacCutter.parse(ByteBuffer.wrap(bytes)).frames.let { it[it.size / 2] }
            val at = middleFrame.offset + middleFrame.size / 2
            bytes[at] = (bytes[at].toInt() xor 0xFF).toByte()
        }
        source.writeBytes(damaged)

        val result = trimmer.trim(TRACK_ID, source.path, shortPlan, TrimMode.REPLACE)

        assertEquals(TrimResult.Failed(TrimFailure.UNSUPPORTED), result)
        assertArrayEquals(damaged, source.readBytes())
        coVerify(exactly = 0) { fileReplacer.replace(any(), any(), any()) }
    }

    /** A two-second tone. */
    private fun tone(name: String): File = File(folder, name).also { file ->
        val stream = requireNotNull(javaClass.getResourceAsStream("/trimfixtures/tone.${file.extension}"))
        stream.use { input -> file.outputStream().use(input::copyTo) }
    }

    private companion object {
        const val TRACK_ID = 3L
    }
}

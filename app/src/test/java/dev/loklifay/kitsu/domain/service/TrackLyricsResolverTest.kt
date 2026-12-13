package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.LyricsPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * A track with its own lyrics never costs a request, and the user's own version wins. LRCLIB text is
 * written next to the file only on request and only when synced; the offline path stops at the cache.
 */
class TrackLyricsResolverTest {

    @TempDir
    lateinit var folder: File

    private val lyricsService = mockk<LyricsService>(relaxed = true)
    private val preferences = mockk<UserPreferencesRepository>()
    private val userLyricsDao = mockk<UserLyricsDao> { coEvery { find(any()) } returns null }
    private val rows = mutableMapOf<Long, TrackEntity>()
    private val trackDao = mockk<TrackDao> { coEvery { getTrackById(any()) } answers { rows[firstArg()] } }

    @Test
    fun `the user's own version comes before the lrc beside the file`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("[00:05.00]Из файла")
        coEvery { userLyricsDao.find(TRACK_ID) } returns own(savedAt = 1L)

        val resolved = resolver(saveLrc = false).resolve(track(audio))

        assertEquals(LyricsOrigin.USER, resolved?.origin)
        assertEquals(listOf("Своё"), resolved?.lines?.map { it.text })
    }

    @Test
    fun `an empty own version hides the lrc and the cache`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("[00:05.00]Из файла")
        coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Из кэша", provider = LyricsService.PROVIDER_LRCLIB)
        coEvery { userLyricsDao.find(TRACK_ID) } returns UserLyricsEntity(TRACK_ID, "", timed = true, savedAt = 1L)

        val resolved = resolver(saveLrc = false).resolveOffline(track(audio))

        assertEquals(LyricsOrigin.USER, resolved?.origin)
        assertEquals(emptyList<LyricsLine>(), resolved?.lines)
    }

    @Test
    fun `a blank untimed own version counts as none`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("[00:05.00]Из файла")
        coEvery { userLyricsDao.find(TRACK_ID) } returns UserLyricsEntity(TRACK_ID, "", timed = false, savedAt = 1L)

        val resolved = resolver(saveLrc = false).resolveOffline(track(audio))

        assertEquals(LyricsOrigin.LOCAL_FILE, resolved?.origin)
    }

    @Test
    fun `an lrc written after the user's version is offered, an older one is not`() = runTest {
        val audio = audioFile()
        val lrc = File(folder, "song.lrc").apply { writeText("[00:05.00]Новый файл") }
        coEvery { userLyricsDao.find(TRACK_ID) } returns own(savedAt = 10_000)

        lrc.setLastModified(20_000)
        assertTrue(resolver(saveLrc = false).hasNewerSidecar(track(audio)))

        lrc.setLastModified(5_000)
        assertFalse(resolver(saveLrc = false).hasNewerSidecar(track(audio)))
    }

    @Test
    fun `the offline path takes the cache and never asks the network`() = runTest {
        val audio = audioFile()
        coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Из кэша", provider = LyricsService.PROVIDER_LRCLIB)

        val resolved = resolver(saveLrc = false).resolveOffline(track(audio))

        assertEquals(listOf("Из кэша"), resolved?.lines?.map { it.text })
        coVerify(exactly = 0) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `an lrc beside the file keeps the network out of it`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("[00:05.00]Своё")

        val resolved = resolver(saveLrc = false).resolve(track(audio))

        assertEquals(LyricsOrigin.LOCAL_FILE, resolved?.origin)
        assertTrue(resolver(saveLrc = false).prefetch(track(audio)))
        coVerify(exactly = 0) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    /** The screen reads such a file as empty and goes on; the read-ahead must not stop at it either. */
    @Test
    fun `an lrc with nothing timed in it does not keep the prefetch off the network`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("[ar:Artist]\n[ti:Song]")
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        assertTrue(resolver(saveLrc = false).prefetch(track(audio)))

        coVerify(exactly = 1) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `a copy on another album without an lrc asks the network, the next one reads the cache`() = runTest {
        val first = audioFile()
        File(folder, "song.lrc").writeText("[00:05.00]Своё")
        val second = File(folder, "second.mp3").apply { writeText("not audio") }
        val third = File(folder, "third.mp3").apply { writeText("not audio") }
        val found = LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns found
        coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returns found

        val copies = listOf(track(first), track(second).copy(id = 8), track(third).copy(id = 9))
        rows[8] = entity(8, second)
        rows[9] = entity(9, third)

        assertTrue(resolver(saveLrc = true).prefetchCopies(copies))
        coVerify(exactly = 1) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
        assertEquals("[00:05.00]Найдено", File(folder, "third.lrc").readText())
    }

    @Test
    fun `copies wait for the next pass once the network gave no answer`() = runTest {
        val first = audioFile()
        val second = File(folder, "second.mp3").apply { writeText("not audio") }
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns null
        coEvery { lyricsService.cachedLyrics(any(), any(), any()) } returns null

        assertFalse(resolver(saveLrc = false).prefetchCopies(listOf(track(first), track(second).copy(id = 8))))

        coVerify(exactly = 1) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `a missing lrc is looked for once before the network and once under its hold`() = runTest {
        val audio = audioFile()
        val localLyrics = spyk(LocalLyrics(FileMutations()))
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        resolver(saveLrc = true, localLyrics).resolve(track(audio))

        verify(exactly = 2) { localLyrics.sidecar(audio.absolutePath) }
        assertEquals("[00:05.00]Найдено", File(folder, "song.lrc").readText())
    }

    @Test
    fun `an lrc that cannot be read gives way to the next source`() = runTest {
        val audio = audioFile()
        // Found by name, refused on reading: what a file without read access amounts to.
        File(folder, "song.lrc").mkdir()
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        val resolved = resolver(saveLrc = false).resolve(track(audio))

        assertEquals(LyricsOrigin.ONLINE, resolved?.origin)
        assertEquals(listOf("Найдено"), resolved?.lines?.map { it.text })
    }

    @Test
    fun `synced lyrics from LRCLIB are saved beside the file when asked to`() = runTest {
        val audio = audioFile()
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        val resolved = resolver(saveLrc = true).resolve(track(audio))

        assertEquals(LyricsOrigin.ONLINE, resolved?.origin)
        assertEquals("[00:05.00]Найдено", File(folder, "song.lrc").readText())
    }

    @Test
    fun `lyrics found while the track was renamed are saved under its new name`() = runTest {
        val audio = audioFile()
        val renamed = File(folder, "renamed.mp3")
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } answers {
            audio.renameTo(renamed)
            rows[TRACK_ID] = entity(TRACK_ID, renamed)
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)
        }

        val resolved = resolver(saveLrc = true).resolve(track(audio))

        assertEquals(File(folder, "renamed.lrc").absolutePath, resolved?.lrcPath)
        assertEquals(listOf("renamed.lrc", "renamed.mp3"), folder.list()?.sorted())
    }

    @Test
    fun `plain text is not saved as an lrc`() = runTest {
        val audio = audioFile()
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(plainLyrics = "Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        resolver(saveLrc = true).resolve(track(audio))

        assertFalse(File(folder, "song.lrc").exists())
    }

    @Test
    fun `an lrc of the user's without timestamps is not overwritten`() = runTest {
        val audio = audioFile()
        File(folder, "song.lrc").writeText("просто текст")
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        resolver(saveLrc = true).resolve(track(audio))

        assertEquals("просто текст", File(folder, "song.lrc").readText())
    }

    @Test
    fun `nothing is written unless the user asked`() = runTest {
        val audio = audioFile()
        coEvery { lyricsService.fetchLyrics(any(), any(), any(), any()) } returns
            LyricsResult(syncedLyrics = "[00:05.00]Найдено", provider = LyricsService.PROVIDER_LRCLIB)

        resolver(saveLrc = false).resolve(track(audio))

        assertFalse(File(folder, "song.lrc").exists())
    }

    private fun kotlinx.coroutines.test.TestScope.resolver(
        saveLrc: Boolean,
        localLyrics: LocalLyrics = LocalLyrics(FileMutations()),
    ): TrackLyricsResolver {
        every { preferences.lyricsPreferences } returns flowOf(LyricsPreferences(saveLrcFiles = saveLrc))
        val dispatcher = StandardTestDispatcher(testScheduler)
        return TrackLyricsResolver(
            UserLyrics(userLyricsDao, LyricsParserService(), { NOW_MS }, dispatcher),
            localLyrics,
            LyricsExport(trackDao, FileMutations(), localLyrics),
            lyricsService,
            LyricsParserService(),
            preferences,
            dispatcher,
        )
    }

    private fun own(savedAt: Long) = UserLyricsEntity(TRACK_ID, "[00:06.00] Своё", timed = true, savedAt = savedAt)

    /** Not audio at all: the tag reader gives up on it, which is what an untagged file amounts to here. */
    private fun audioFile() = File(folder, "song.mp3").apply {
        writeText("not audio")
        rows[TRACK_ID] = entity(TRACK_ID, this)
    }

    private fun entity(id: Long, file: File) = TrackEntity(
        id = id,
        title = "Song",
        artist = "Artist",
        duration = 200_000,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 9,
    )

    private fun track(file: File) = Track(
        id = TRACK_ID,
        title = "Song",
        artist = "Artist",
        duration = 200_000,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = file.length(),
    )

    private companion object {
        const val TRACK_ID = 7L
        const val NOW_MS = 30_000L
    }
}

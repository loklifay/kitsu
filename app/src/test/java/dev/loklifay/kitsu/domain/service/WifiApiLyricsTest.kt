package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * The API's lyrics status reads the sources in the lyrics screen's order, tags aside. A write is the user's own
 * version; only synced text becomes an `.lrc`, and only when asked.
 */
class WifiApiLyricsTest {

    @TempDir
    lateinit var folder: File

    private val rows = HashMap<Long, TrackEntity>()
    private val stored = HashMap<Long, UserLyricsEntity>()
    private val trackDao = mockk<TrackDao> {
        coEvery { getTrackById(any()) } answers { rows[firstArg()] }
        coEvery { getTrackMap(any()) } answers {
            firstArg<Collection<Long>>().mapNotNull { rows[it] }.associateBy { it.id }
        }
    }
    private val userLyricsDao = mockk<UserLyricsDao> {
        coEvery { findIn(any()) } answers { firstArg<List<Long>>().mapNotNull { stored[it] } }
        coEvery { replace(any(), any(), any(), any()) } answers {
            stored[arg(0)] = UserLyricsEntity(arg(0), arg(1), arg(2), arg(3))
            true
        }
        coEvery { clear(any()) } answers { stored.remove(firstArg<Long>()) }
    }
    private val cached = HashMap<Long, LyricsResult>()
    private val lyricsService = mockk<LyricsService> {
        coEvery { cachedLyricsOf(any()) } answers {
            firstArg<Collection<TrackEntity>>().mapNotNull { track -> cached[track.id]?.let { track.id to it } }.toMap()
        }
    }

    @Test
    fun `the status follows the order the lyrics screen reads in`() = runTest {
        val own = track(1, "own.mp3")
        stored[own.id] = UserLyricsEntity(own.id, "[00:06.00] Своё", timed = true, savedAt = 1L)
        File(folder, "own.lrc").writeText("[00:05.00]Из файла")
        track(2, "sidecar.mp3")
        File(folder, "sidecar.lrc").writeText("[00:05.00]Из файла")
        val online = track(3, "online.mp3")
        cached[online.id] = LyricsResult(plainLyrics = "Строка", provider = LyricsService.PROVIDER_LRCLIB)
        track(4, "none.mp3")

        val statuses = lyrics().statuses(listOf(4, 3, 2, 1, UNKNOWN_ID))

        assertEquals(
            listOf(
                ApiLyricsStatus.MISSING,
                ApiLyricsStatus(LyricsState.PLAIN, LyricsOrigin.ONLINE),
                ApiLyricsStatus(LyricsState.SYNCED, LyricsOrigin.LOCAL_FILE),
                ApiLyricsStatus(LyricsState.SYNCED, LyricsOrigin.USER),
                null,
            ),
            statuses,
        )
        coVerify(exactly = 1) {
            lyricsService.cachedLyricsOf(match { tracks -> tracks.map { it.id } == listOf(4L, 3L) })
        }
    }

    @Test
    fun `a blank own edit counts as none, an empty timed one is instrumental`() = runTest {
        val blank = track(1, "blank.mp3")
        stored[blank.id] = UserLyricsEntity(blank.id, "", timed = false, savedAt = 1L)
        val instrumental = track(2, "instrumental.mp3")
        stored[instrumental.id] = UserLyricsEntity(instrumental.id, "", timed = true, savedAt = 1L)

        val statuses = lyrics().statuses(listOf(1, 2))

        assertEquals(
            listOf(ApiLyricsStatus.MISSING, ApiLyricsStatus(LyricsState.INSTRUMENTAL, LyricsOrigin.USER)),
            statuses,
        )
    }

    @Test
    fun `a cue track does not take the lrc of its album's image`() = runTest {
        val image = File(folder, "image.flac").apply { writeText("audio") }
        File(folder, "image.lrc").writeText("[00:05.00]Весь альбом")
        rows[1] = entity(1, image).copy(cueTrack = 2, cueSheet = "image.cue")

        assertEquals(listOf(ApiLyricsStatus.MISSING), lyrics().statuses(listOf(1)))
    }

    @Test
    fun `synced text is saved as the user's own and as an lrc on request`() = runTest {
        track(1, "song.mp3")

        val outcome = lyrics().write(listOf(ApiLyricsWrite(1, "[00:12.30] Первая\n[00:15.80] Вторая")), saveLrc = true)

        assertEquals(listOf(ApiLyricsOutcome.Saved(LyricsState.SYNCED, "song.lrc")), outcome)
        assertTrue(stored.getValue(1).timed)
        assertTrue(File(folder, "song.lrc").readText().contains("Вторая"))
    }

    @Test
    fun `a track deleted just before its text is stored is refused`() = runTest {
        track(1, "song.mp3")
        coEvery { userLyricsDao.replace(any(), any(), any(), any()) } returns false

        val outcome = lyrics().write(listOf(ApiLyricsWrite(1, "[00:12.30] Первая")), saveLrc = true)

        assertEquals(listOf(ApiLyricsOutcome.Refused(ApiErrorCode.NOT_FOUND)), outcome)
        assertFalse(File(folder, "song.lrc").exists())
    }

    @Test
    fun `plain text is never written as an lrc`() = runTest {
        track(1, "song.mp3")

        val outcome = lyrics().write(listOf(ApiLyricsWrite(1, "Первая\nВторая")), saveLrc = true)

        assertEquals(listOf(ApiLyricsOutcome.Saved(LyricsState.PLAIN, null)), outcome)
        assertFalse(stored.getValue(1).timed)
        assertFalse(File(folder, "song.lrc").exists())
    }

    @Test
    fun `null removes the user's version, a blank text or an unknown track is refused`() = runTest {
        val song = track(1, "song.mp3")
        stored[song.id] = UserLyricsEntity(song.id, "[00:06.00] Своё", timed = true, savedAt = 1L)

        val outcomes = lyrics().write(
            listOf(ApiLyricsWrite(UNKNOWN_ID, "Текст"), ApiLyricsWrite(1, "  \n "), ApiLyricsWrite(1, null)),
            saveLrc = false,
        )

        assertEquals(
            listOf(
                ApiLyricsOutcome.Refused(ApiErrorCode.NOT_FOUND),
                ApiLyricsOutcome.Refused(ApiErrorCode.EMPTY_TEXT),
                ApiLyricsOutcome.Cleared,
            ),
            outcomes,
        )
        assertNull(stored[1])
    }

    private fun TestScope.lyrics(): WifiApiLyrics {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val parser = LyricsParserService()
        val fileMutations = FileMutations()
        val localLyrics = LocalLyrics(fileMutations)
        return WifiApiLyrics(
            trackDao,
            UserLyrics(userLyricsDao, parser, { NOW_MS }, dispatcher),
            localLyrics,
            lyricsService,
            mockk(),
            LyricsExport(trackDao, fileMutations, localLyrics),
            parser,
            dispatcher,
        )
    }

    private fun track(id: Long, name: String): TrackEntity {
        val entity = entity(id, File(folder, name).apply { writeText("audio") })
        rows[id] = entity
        return entity
    }

    private fun entity(id: Long, file: File) = TrackEntity(
        id = id,
        title = "Song $id",
        artist = "Artist",
        duration = 200_000,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 5,
    )

    private companion object {
        const val UNKNOWN_ID = 99L
        const val NOW_MS = 30_000L
    }
}

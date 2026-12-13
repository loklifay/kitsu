package dev.loklifay.kitsu.domain.service.trim

import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.domain.service.LyricsOrigin
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.ResolvedLyrics
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A trim that replaced the file takes the synced lyrics along as the track's own version, like the
 * bookmarks, and its undo puts back exactly what the track had before, nothing included.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrimmedLyricsTest {

    private val parser = LyricsParserService()
    private val stored = mutableMapOf<Long, UserLyricsEntity>()
    private val userLyricsDao = mockk<UserLyricsDao> {
        coEvery { find(any()) } answers { stored[firstArg()] }
        coEvery { save(any(), any(), any(), any()) } answers {
            stored[firstArg()] = UserLyricsEntity(firstArg(), secondArg(), thirdArg(), arg(3))
            true
        }
        coEvery { saveIf(any(), any(), any(), any(), any()) } coAnswers { callOriginal() }
        coEvery { clear(any()) } answers { stored.remove(firstArg<Long>()) }
    }
    private var durationMs = 60_000L
    private val trackDao = mockk<TrackDao> {
        coEvery { getTrackById(TRACK_ID) } answers {
            TrackEntity(
                id = TRACK_ID,
                title = "Song",
                artist = "Artist",
                duration = durationMs,
                filePath = "/music/song.flac",
                fileName = "song.flac",
                fileSize = 1024,
            )
        }
    }
    private val offsets = mockk<LyricsOffsetDao> { coEvery { offsetOf(any()) } returns null }
    private val resolver = mockk<TrackLyricsResolver>()

    /** The first 5 s cut away. */
    private val plan = TrimPlan.of(sourceDurationUs = 60_000_000, startUs = 5_000_000, endUs = 60_000_000)
    private val tailCut = TrimPlan.edges(sourceDurationUs = 60_000_000, headUs = 0, tailUs = 5_000_000)

    @Test
    fun `synced lyrics follow the audio as the track's own version`() = runTest {
        resolving("[00:10.00]Раз\n[00:20.00]Два")

        val moved = trimmedLyrics().carried()

        assertNull(moved?.previous)
        assertEquals("[00:05.00] Раз\n[00:15.00] Два\n", stored[TRACK_ID]?.lyrics)
    }

    /** The cache matches an online answer by duration, which the rescan of the trimmed file has already changed. */
    @Test
    fun `lyrics cached for the old duration still follow once the row has the new one`() = runTest {
        coEvery { resolver.resolveOffline(match { it.duration == 60_000L }) } returns
            ResolvedLyrics(parser.parseLrc("[00:10.00]Раз"), LyricsOrigin.ONLINE)
        coEvery { resolver.resolveOffline(match { it.duration != 60_000L }) } returns null
        val trimmed = trimmedLyrics()

        val before = requireNotNull(trimmed.capture(TRACK_ID))
        durationMs = 55_000L
        trimmed.follow(before, plan)

        assertEquals("[00:05.00] Раз\n", stored[TRACK_ID]?.lyrics)
    }

    @Test
    fun `undo puts back what the track had, or nothing`() = runTest {
        resolving("[00:10.00]Раз")
        val trimmed = trimmedLyrics()

        val moved = requireNotNull(trimmed.carried())
        trimmed.undo(moved)
        testScheduler.advanceUntilIdle()

        assertNull(stored[TRACK_ID])
    }

    @Test
    fun `a trim that cut every line leaves an empty version, and undo puts back the old one`() = runTest {
        resolving("[00:02.00]Раз\n[00:04.00]Два")
        val previous = UserLyricsEntity(TRACK_ID, "[00:02.00] Раз\n[00:04.00] Два\n", timed = true, savedAt = 7L)
        stored[TRACK_ID] = previous
        val trimmed = trimmedLyrics()

        val moved = requireNotNull(trimmed.carried())

        assertEquals(UserLyricsEntity(TRACK_ID, "", timed = true, savedAt = 0L), stored[TRACK_ID])
        trimmed.undo(moved)
        testScheduler.advanceUntilIdle()
        assertEquals(previous, stored[TRACK_ID])
    }

    @Test
    fun `cached lyrics whose times did not move still become the track's own, and undo takes them away`() = runTest {
        resolving("[00:10.00]Раз\n[00:20.00]Два")
        val trimmed = trimmedLyrics()

        val moved = requireNotNull(trimmed.carried(tailCut))

        assertEquals("[00:10.00] Раз\n[00:20.00] Два\n", stored[TRACK_ID]?.lyrics)
        trimmed.undo(moved)
        testScheduler.advanceUntilIdle()
        assertNull(stored[TRACK_ID])
    }

    @Test
    fun `lyrics the trimmed file still has are not copied when their times did not move`() = runTest {
        listOf(LyricsOrigin.LOCAL_FILE, LyricsOrigin.EMBEDDED, LyricsOrigin.USER).forEach { origin ->
            resolving("[00:10.00]Раз", origin)

            assertNull(trimmedLyrics().carried(tailCut), origin.name)
            assertNull(stored[TRACK_ID], origin.name)
        }
    }

    @Test
    fun `lyrics saved or cleared while the file was being cut are left as they are`() = runTest {
        val old = UserLyricsEntity(TRACK_ID, "[00:10.00] Раз\n", timed = true, savedAt = 7L)
        val newer = UserLyricsEntity(TRACK_ID, "[00:12.00] Два\n", timed = true, savedAt = 8L)
        resolving("[00:10.00]Раз")
        listOf(null to newer, old to newer, old to null).forEach { (captured, current) ->
            stored.replace(captured)
            val trimmed = trimmedLyrics()
            val before = requireNotNull(trimmed.capture(TRACK_ID))
            stored.replace(current)

            assertNull(trimmed.follow(before, plan))
            assertEquals(current, stored[TRACK_ID])
        }
    }

    @Test
    fun `untimed cached lyrics become the track's own whole, and undo takes them away`() = runTest {
        resolvingPlain("Раз\nДва", LyricsOrigin.ONLINE)
        val trimmed = trimmedLyrics()

        val moved = requireNotNull(trimmed.carried())

        assertEquals(UserLyricsEntity(TRACK_ID, "Раз\nДва", timed = false, savedAt = 0L), stored[TRACK_ID])
        trimmed.undo(moved)
        testScheduler.advanceUntilIdle()
        assertNull(stored[TRACK_ID])
    }

    @Test
    fun `untimed lyrics the trimmed file still has, and an instrumental answer, are not copied`() = runTest {
        resolvingPlain("", LyricsOrigin.ONLINE)
        assertNull(trimmedLyrics().carried())
        listOf(LyricsOrigin.EMBEDDED, LyricsOrigin.USER).forEach { origin ->
            resolvingPlain("Раз\nДва", origin)

            assertNull(trimmedLyrics().carried(), origin.name)
        }
        assertNull(stored[TRACK_ID])
    }

    private suspend fun TrimmedLyrics.carried(through: TrimPlan = plan): MovedLyrics? =
        capture(TRACK_ID)?.let { follow(it, through) }

    private fun MutableMap<Long, UserLyricsEntity>.replace(version: UserLyricsEntity?) {
        if (version == null) remove(TRACK_ID) else put(TRACK_ID, version)
    }

    private fun resolving(lrc: String, origin: LyricsOrigin = LyricsOrigin.ONLINE) {
        coEvery { resolver.resolveOffline(any()) } returns ResolvedLyrics(parser.parseLrc(lrc), origin)
    }

    private fun resolvingPlain(text: String, origin: LyricsOrigin) {
        coEvery { resolver.resolveOffline(any()) } returns ResolvedLyrics(parser.parsePlainText(text), origin)
    }

    private fun TestScope.trimmedLyrics() = TrimmedLyrics(
        trackDao = trackDao,
        resolver = resolver,
        userLyrics = UserLyrics(userLyricsDao, parser, { 0L }, StandardTestDispatcher(testScheduler)),
        offsets = offsets,
        scope = this,
    )

    private companion object {
        const val TRACK_ID = 3L
    }
}

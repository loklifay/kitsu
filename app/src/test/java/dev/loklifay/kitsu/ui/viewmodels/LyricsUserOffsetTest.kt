package dev.loklifay.kitsu.ui.viewmodels

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.datastore.LyricsPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.CachedLyricsVersion
import dev.loklifay.kitsu.domain.service.LocalLyrics
import dev.loklifay.kitsu.domain.service.LyricsExport
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.LyricsResult
import dev.loklifay.kitsu.domain.service.LyricsRomanizer
import dev.loklifay.kitsu.domain.service.LyricsSearchResult
import dev.loklifay.kitsu.domain.service.LyricsService
import dev.loklifay.kitsu.domain.service.PickedLyrics
import dev.loklifay.kitsu.domain.service.RelocatedFiles
import dev.loklifay.kitsu.domain.service.Relocation
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.service.LivePosition
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.QueueEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The offset moves the clock, never the lines: a tap seeks to where a line now plays and an exported
 * `.lrc` bakes it in. A moved line becomes the track's own version, removed by undo.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsUserOffsetTest {

    private val dispatcher = StandardTestDispatcher()
    private val position = MutableStateFlow(POSITION_MS)
    private val playback = MutableStateFlow(PlaybackState(currentTrack = TRACK))
    private val playbackManager = mockk<PlaybackManager>(relaxed = true) {
        every { playbackState } returns playback
        every { positionMs } returns position
        every { livePosition() } returns LivePosition(mediaId = "1", positionMs = POSITION_MS, isPlaying = true)
    }
    private val offsets = mockk<LyricsOffsetDao>(relaxed = true)
    private val localLyrics = mockk<LocalLyrics> {
        every { sidecar(any()) } returns null
        every { readSidecar(any()) } answers { firstArg<File>().readText() }
        every { embedded(any()) } returns null
    }
    private val lyricsExport = mockk<LyricsExport>()
    private val parser = LyricsParserService()
    private val lyricsService = mockk<LyricsService>(relaxed = true) {
        coEvery { fetchLyrics(any(), any(), any(), any()) } returns LyricsResult(
            syncedLyrics = "[00:10.00]Первая\n[00:10.00]First\n[00:20.00]Вторая\n[00:30.00]Третья",
            provider = "lrclib",
        )
    }

    /** `track_lyrics` as a map, so what the view model stores is what the resolver reads back. */
    private val stored = mutableMapOf<Long, UserLyricsEntity>()
    private val userLyricsDao = mockk<UserLyricsDao> {
        coEvery { find(any()) } answers { stored[firstArg()] }
        coEvery { save(any(), any(), any(), any()) } answers {
            stored[firstArg()] = UserLyricsEntity(firstArg(), secondArg(), thirdArg(), arg(3))
        }
        coEvery { replace(any(), any(), any(), any()) } answers {
            stored[firstArg()] = UserLyricsEntity(firstArg(), secondArg(), thirdArg(), arg(3))
        }
        coEvery { clear(any()) } answers { stored.remove(firstArg<Long>()) }
        coEvery { clearIf(any(), any(), any()) } answers {
            val row = stored[firstArg()]?.takeIf { it.lyrics == secondArg<String>() && it.timed == thirdArg<Boolean>() }
            if (row == null) 0 else 1.also { stored.remove(row.trackId) }
        }
        coEvery { touch(any(), any()) } answers {
            stored.computeIfPresent(firstArg()) { _, row -> row.copy(savedAt = secondArg()) }
        }
    }
    private val userLyrics = UserLyrics(userLyricsDao, parser, { 0L }, dispatcher)
    private val relocatedFiles = RelocatedFiles()
    private val trackRepository = mockk<TrackRepository> {
        coEvery { getByIds(listOf(TRACK.id)) } returns listOf(RENAMED_TRACK)
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `holding a line and taking the whole text sets the offset by it`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)

        viewModel.timing.hold(1)
        viewModel.timing.retimeHeld(RetimeScope.WHOLE_TEXT)
        testScheduler.advanceUntilIdle()

        assertEquals(20_000L - POSITION_MS, viewModel.timing.offsetMs.value)
        assertEquals(1, viewModel.currentLineIndex.value)
        assertNull(viewModel.timing.held.value)
        coVerify { offsets.save(TRACK.id, 20_000L - POSITION_MS) }
    }

    @Test
    fun `this line and the rest move together and become the track's own version`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)

        viewModel.timing.hold(1)
        viewModel.timing.retimeHeld(RetimeScope.FROM_HERE)
        testScheduler.advanceUntilIdle()

        assertEquals(
            listOf(10_000L, POSITION_MS, POSITION_MS + 10_000),
            viewModel.lyricsLines.value.map { it.timestampMs },
        )
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
        assertEquals(1, viewModel.currentLineIndex.value)
        assertEquals(3, userLyrics.lines(TRACK.id)?.size)
    }

    @Test
    fun `undo takes the retimed lines and the track's own version away`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        val events = mutableListOf<LyricsEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }

        viewModel.timing.hold(2)
        viewModel.timing.retimeHeld(RetimeScope.ONLY_LINE)
        testScheduler.advanceUntilIdle()
        val undoable = events.filterIsInstance<LyricsEvent.Undoable>().single()
        viewModel.restore(undoable.before)
        testScheduler.advanceUntilIdle()

        assertEquals(LyricsChange.LinesRetimed, undoable.change)
        assertEquals(listOf(10_000L, 20_000L, 30_000L), viewModel.lyricsLines.value.map { it.timestampMs })
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertNull(stored[TRACK.id])
    }

    @Test
    fun `an undo pressed after a skip goes back to the track it was made on`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        val events = mutableListOf<LyricsEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        viewModel.timing.hold(1)
        viewModel.timing.retimeHeld(RetimeScope.WHOLE_TEXT)
        testScheduler.advanceUntilIdle()

        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        testScheduler.advanceUntilIdle()
        viewModel.restore(events.filterIsInstance<LyricsEvent.Undoable>().single().before)
        testScheduler.advanceUntilIdle()

        assertEquals(0L, viewModel.timing.offsetMs.value)
        assertNull(stored[NEXT_TRACK.id])
        coVerify { offsets.clear(TRACK.id) }
        coVerify(exactly = 0) { offsets.clear(NEXT_TRACK.id) }
        coVerify(exactly = 0) { offsets.save(NEXT_TRACK.id, any()) }
    }

    @Test
    fun `back to the original drops the track's own version and loads what it replaced`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Своё", timed = true, savedAt = 0L)
        val viewModel = loaded(storedOffsetMs = null)
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)

        viewModel.revertToSource()
        testScheduler.advanceUntilIdle()

        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
    }

    @Test
    fun `undoing a picked result puts back the cached answer it replaced, after a skip too`() = runTest(dispatcher) {
        val replaced = CachedLyricsVersion("track", "artist", 178_000L, 182_000L, rows = emptyList())
        coEvery { lyricsService.selectSearchResult(any(), any(), any(), any(), any()) } returns
            PickedLyrics(LyricsResult(syncedLyrics = "[00:05.00]Другая", provider = "lrclib"), replaced)
        val viewModel = loaded(storedOffsetMs = null)
        val events = mutableListOf<LyricsEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }

        viewModel.selectSearchResult(
            LyricsSearchResult(id = 1, trackName = "Track", artistName = "Artist", provider = "lrclib"),
        )
        testScheduler.advanceUntilIdle()
        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        testScheduler.advanceUntilIdle()
        viewModel.restore(events.filterIsInstance<LyricsEvent.Undoable>().single().before)
        testScheduler.advanceUntilIdle()

        coVerify { lyricsService.restoreVersion(replaced) }
    }

    @Test
    fun `saving empty text drops the track's own version and loads what it replaced`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Своё", timed = true, savedAt = 0L)
        val viewModel = loaded(storedOffsetMs = null)

        viewModel.openEditor(LyricsEditorMode.EDIT)
        viewModel.editText = ""
        viewModel.saveEditedLyrics()
        testScheduler.advanceUntilIdle()

        assertNull(stored[TRACK.id])
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
    }

    @Test
    fun `another writer's change read back after a skip leaves the next track's lines alone`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        val readBack = CompletableDeferred<Unit>()
        coEvery { userLyricsDao.find(TRACK.id) } coAnswers {
            readBack.await()
            stored[TRACK.id]
        }

        userLyrics.save(TRACK.id, parser.parseLrc("[00:11.00]Чужое"))
        testScheduler.advanceUntilIdle()
        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        testScheduler.advanceUntilIdle()
        readBack.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
    }

    @Test
    fun `a clear read back after a skip does not reload the track it was made on`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Своё", timed = true, savedAt = 0L)
        stored[NEXT_TRACK.id] = UserLyricsEntity(NEXT_TRACK.id, "[00:12.00] Следующая", timed = true, savedAt = 0L)
        val viewModel = loaded(storedOffsetMs = null)
        val readBack = CompletableDeferred<Unit>()
        coEvery { userLyricsDao.find(TRACK.id) } coAnswers {
            readBack.await()
            stored[TRACK.id]
        }

        userLyrics.clear(TRACK.id)
        testScheduler.advanceUntilIdle()
        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        testScheduler.advanceUntilIdle()
        readBack.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals("Следующая", viewModel.lyricsLines.value.single().text)
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
        coVerify(exactly = 0) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `typed text survives a skip and is saved for the track the editor was opened on`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.openEditor(LyricsEditorMode.EDIT)
        viewModel.editText = "Новое"

        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        testScheduler.advanceUntilIdle()

        assertEquals("Новое", viewModel.editText)
        assertTrue(viewModel.editState.value.isEditing)
        assertEquals(TRACK, viewModel.shownTrack.value)
        viewModel.saveEditedLyrics()
        testScheduler.advanceUntilIdle()
        assertEquals("Новое", stored[TRACK.id]?.lyrics)
        assertNull(stored[NEXT_TRACK.id])
        assertEquals(NEXT_TRACK, viewModel.shownTrack.value)
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
    }

    @Test
    fun `a change made elsewhere while the editor is open reaches the panel once it closes`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Своё", timed = true, savedAt = 0L)
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.openEditor(LyricsEditorMode.EDIT)

        userLyrics.clear(TRACK.id)
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.editState.value.isEditing)
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
        viewModel.closeEditor()
        testScheduler.advanceUntilIdle()
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
    }

    @Test
    fun `sync taps survive a skip`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.openEditor(LyricsEditorMode.SYNC)
        viewModel.sync.tap()

        playback.value = PlaybackState(currentTrack = NEXT_TRACK)
        every { playbackManager.livePosition() } returns
            LivePosition(mediaId = "2", positionMs = POSITION_MS, isPlaying = true)
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.editState.value.isSyncing)
        assertTrue(viewModel.sync.hasTaps)
        assertEquals(POSITION_MS, viewModel.lyricsLines.value.first().timestampMs)
    }

    @Test
    fun `a frozen sync goes back to its nearest occurrence a little before the pointer's line`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        backgroundScope.launch { viewModel.syncedTrackQueueIndex.collect {} }
        viewModel.openEditor(LyricsEditorMode.SYNC)
        viewModel.sync.tap()

        every { playbackManager.queue.getQueueEntries() } returns queueOf(TRACK, OTHER_TRACK, NEXT_TRACK, TRACK)
        skipTo(NEXT_TRACK, index = 2)
        viewModel.returnToSyncedTrack()

        assertEquals(3, viewModel.syncedTrackQueueIndex.value)
        verify { playbackManager.seekTo(3, 17_000L) }
    }

    @Test
    fun `a frozen sync on an untimed line goes back to the start of its track`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "Своё\nВторое", timed = false, savedAt = 0L)
        val viewModel = loaded(storedOffsetMs = null)
        backgroundScope.launch { viewModel.syncedTrackQueueIndex.collect {} }
        viewModel.openEditor(LyricsEditorMode.SYNC)

        every { playbackManager.queue.getQueueEntries() } returns queueOf(TRACK, NEXT_TRACK)
        skipTo(NEXT_TRACK, index = 1)
        viewModel.returnToSyncedTrack()

        verify { playbackManager.seekTo(0, 0L) }
    }

    @Test
    fun `a frozen sync offers no way back once the queue no longer holds its track`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        backgroundScope.launch { viewModel.syncedTrackQueueIndex.collect {} }
        viewModel.openEditor(LyricsEditorMode.SYNC)

        every { playbackManager.queue.getQueueEntries() } returns queueOf(NEXT_TRACK, OTHER_TRACK)
        skipTo(NEXT_TRACK, index = 0)
        viewModel.returnToSyncedTrack()

        assertNull(viewModel.syncedTrackQueueIndex.value)
        verify(exactly = 0) { playbackManager.seekTo(any<Int>(), any()) }
    }

    @Test
    fun `own lyrics and an offset a backup brought in reach the loaded panel`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Из копии", timed = true, savedAt = 0L)
        coEvery { offsets.offsetOf(TRACK.id) } returns 900L

        userLyrics.announce(listOf(TRACK.id))
        testScheduler.advanceUntilIdle()

        assertEquals("Из копии", viewModel.lyricsLines.value.single().text)
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
        assertEquals(900L, viewModel.timing.offsetMs.value)
    }

    @Test
    fun `a text written over the Wi-Fi API reaches the open panel without the old text's offset`() =
        runTest(dispatcher) {
            val viewModel = loaded(storedOffsetMs = 2_000L)
            assertEquals(2_000L, viewModel.timing.offsetMs.value)
            coEvery { offsets.offsetOf(TRACK.id) } returns null

            userLyrics.replace(TRACK.id, parser.parseLrc("[00:10.00] Новая строка"))
            testScheduler.advanceUntilIdle()

            assertEquals("Новая строка", viewModel.lyricsLines.value.single().text)
            assertEquals(0L, viewModel.timing.offsetMs.value)
            assertEquals(10_000L, viewModel.timing.seekTarget(viewModel.lyricsLines.value.single()))
        }

    @Test
    fun `an offset alone a backup brought in moves the loaded panel's clock`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        coEvery { offsets.offsetOf(TRACK.id) } returns 900L

        userLyrics.announce(listOf(TRACK.id))
        testScheduler.advanceUntilIdle()

        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertEquals(900L, viewModel.timing.offsetMs.value)
    }

    @Test
    fun `an empty own version shows as the user's, with no lines`() = runTest(dispatcher) {
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "", timed = true, savedAt = 0L)

        val viewModel = loaded(storedOffsetMs = null)

        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
        assertTrue(viewModel.lyricsLines.value.isEmpty())
    }

    @Test
    fun `a newer lrc beside the track is offered until the user keeps theirs`() = runTest(dispatcher) {
        val lrc = File.createTempFile("kitsu-lyrics", ".lrc").apply {
            writeText("[00:05.00]Из файла")
            deleteOnExit()
        }
        every { localLyrics.sidecar(TRACK.filePath) } returns lrc
        stored[TRACK.id] = UserLyricsEntity(TRACK.id, "[00:11.00] Своё", timed = true, savedAt = lrc.lastModified() - 1)
        val viewModel = loaded(storedOffsetMs = null)
        assertTrue(viewModel.newerLrc.value)

        viewModel.keepOwnLyrics()
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.newerLrc.value)
        coVerify { userLyricsDao.touch(TRACK.id, any()) }
    }

    @Test
    fun `a renamed track keeps its lines and goes on under its new path`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = 1_500)

        relocatedFiles.announce(Relocation.Tracks(setOf(TRACK.id)))
        testScheduler.advanceUntilIdle()

        assertEquals(RENAMED_TRACK, viewModel.shownTrack.value)
        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertEquals(1_500L, viewModel.timing.offsetMs.value)
        coVerify(exactly = 1) { lyricsService.fetchLyrics(any(), any(), any(), any()) }
    }

    @Test
    fun `an open editor keeps its draft while its track moves to a new path`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.openEditor(LyricsEditorMode.EDIT)
        viewModel.editText = "Новое"

        relocatedFiles.announce(Relocation.Tracks(setOf(TRACK.id)))
        testScheduler.advanceUntilIdle()

        assertEquals(RENAMED_TRACK, viewModel.shownTrack.value)
        assertTrue(viewModel.editState.value.isEditing)
        assertEquals("Новое", viewModel.editText)
    }

    @Test
    fun `a tap seeks to where the line plays with the offset`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = 1_500)

        viewModel.seekToLine(viewModel.lyricsLines.value[1])

        verify { playbackManager.seekTo(18_500) }
    }

    @Test
    fun `an export takes the offset into the file and keeps none on top`() = runTest(dispatcher) {
        val written = slot<String>()
        coEvery { lyricsExport.write(TRACK.id, capture(written)) } returns "/music/1.lrc"
        val viewModel = loaded(storedOffsetMs = 1_500)

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()

        assertTrue(written.captured.startsWith("[00:08.50] Первая\n[00:08.50] First\n[00:18.50] Вторая"))
        assertEquals(0L, viewModel.timing.offsetMs.value)
        assertEquals(8_500L, viewModel.lyricsLines.value.first().timestampMs)
        coVerify { offsets.clearIf(TRACK.id, 1_500) }
    }

    @Test
    fun `an export that could not be written keeps the user's version and the offset`() = runTest(dispatcher) {
        coEvery { lyricsExport.write(TRACK.id, any()) } returns null
        val viewModel = loaded(storedOffsetMs = 1_500)
        viewModel.timing.hold(1)
        viewModel.timing.retimeHeld(RetimeScope.ONLY_LINE)
        testScheduler.advanceUntilIdle()

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()

        assertEquals(viewModel.lyricsLines.value, userLyrics.lines(TRACK.id))
        assertEquals(1_500L, viewModel.timing.offsetMs.value)
    }

    @Test
    fun `a version saved while the export is written stays the track's own`() = runTest(dispatcher) {
        val written = CompletableDeferred<String?>()
        coEvery { lyricsExport.write(TRACK.id, any()) } coAnswers { written.await() }
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.timing.hold(1)
        viewModel.timing.retimeHeld(RetimeScope.ONLY_LINE)
        testScheduler.advanceUntilIdle()

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()
        viewModel.timing.hold(2)
        viewModel.timing.nudgeHeld(100)
        testScheduler.advanceUntilIdle()
        written.complete("/music/1.lrc")
        testScheduler.advanceUntilIdle()

        assertEquals(30_100L, viewModel.lyricsLines.value[2].timestampMs)
        assertEquals(viewModel.lyricsLines.value, userLyrics.lines(TRACK.id))
        assertEquals(LyricsSource.USER, viewModel.lyricsSource.value)
    }

    @Test
    fun `an offset set while the export is written stays, and so do the lines it applies to`() = runTest(dispatcher) {
        val written = CompletableDeferred<String?>()
        coEvery { lyricsExport.write(TRACK.id, any()) } coAnswers { written.await() }
        val viewModel = loaded(storedOffsetMs = 1_500)

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()
        viewModel.timing.nudgeOffset(100)
        written.complete("/music/1.lrc")
        testScheduler.advanceUntilIdle()

        assertEquals(1_600L, viewModel.timing.offsetMs.value)
        assertEquals(10_000L, viewModel.lyricsLines.value.first().timestampMs)
        coVerify(exactly = 0) { offsets.clear(TRACK.id) }
    }

    @Test
    fun `an export finishing after a skip leaves the next track's lines and offset alone`() = runTest(dispatcher) {
        // The skip lands while the file is being written.
        coEvery { lyricsExport.write(TRACK.id, any()) } answers {
            playback.value = PlaybackState(currentTrack = NEXT_TRACK)
            "/music/1.lrc"
        }
        val viewModel = loaded(storedOffsetMs = 1_500)
        coEvery { offsets.offsetOf(NEXT_TRACK.id) } returns 700L

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()

        assertEquals(700L, viewModel.timing.offsetMs.value)
        assertEquals(10_000L, viewModel.lyricsLines.value.first().timestampMs)
        coVerify { offsets.clearIf(TRACK.id, 1_500) }
        coVerify(exactly = 0) { offsets.clearIf(NEXT_TRACK.id, any()) }
        coVerify(exactly = 0) { offsets.clear(NEXT_TRACK.id) }
    }

    private fun TestScope.loaded(storedOffsetMs: Long?): LyricsViewModel {
        coEvery { offsets.offsetOf(TRACK.id) } returns storedOffsetMs
        val preferences = mockk<UserPreferencesRepository> {
            every { lyricsPreferences } returns flowOf(LyricsPreferences())
        }
        val resolver = TrackLyricsResolver(userLyrics, localLyrics, lyricsService, parser, preferences, dispatcher)
        val viewModel = LyricsViewModel(
            playbackManager = playbackManager,
            lyricsParser = parser,
            lyricsService = lyricsService,
            lyricsResolver = resolver,
            lyricsExport = lyricsExport,
            romanizer = LyricsRomanizer(null),
            userLyrics = userLyrics,
            relocatedFiles = relocatedFiles,
            trackRepository = trackRepository,
            offsets = offsets,
            preferences = mockk(relaxed = true),
            ioDispatcher = dispatcher,
        )
        // The view model only looks lyrics up, and follows the position, while somebody reads them.
        backgroundScope.launch { viewModel.lyricsLines.collect {} }
        backgroundScope.launch { viewModel.currentLineIndex.collect {} }
        testScheduler.advanceUntilIdle()
        return viewModel
    }

    private fun queueOf(vararg tracks: Track): List<QueueEntry> = tracks.mapIndexed { index, track ->
        QueueEntry(MediaItem.Builder().setMediaId(track.id.toString()).build(), index)
    }

    private fun TestScope.skipTo(track: Track, index: Int) {
        playback.value = PlaybackState(currentTrack = track, currentIndex = index, queueVersion = 1)
        every { playbackManager.livePosition() } returns
            LivePosition(mediaId = track.id.toString(), positionMs = POSITION_MS, isPlaying = true)
        testScheduler.advanceUntilIdle()
    }

    private companion object {
        const val POSITION_MS = 41_000L
        val TRACK = Track(
            id = 1,
            title = "Track",
            artist = "Artist",
            duration = 180_000,
            filePath = "/music/1.mp3",
            fileName = "1.mp3",
            fileSize = 1024,
        )
        val RENAMED_TRACK = TRACK.copy(filePath = "/music/Renamed.mp3", fileName = "Renamed.mp3")
        val NEXT_TRACK = TRACK.copy(id = 2, filePath = "/music/2.mp3", fileName = "2.mp3")
        val OTHER_TRACK = TRACK.copy(id = 3, filePath = "/music/3.mp3", fileName = "3.mp3")
    }
}

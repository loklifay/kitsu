package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.service.LivePosition
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Lines are timed in milliseconds and stored in hundredths, so an own save never reads back as shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsReplacedTextTest : LyricsViewModelFixture() {

    @Test
    fun `lines synced between hundredths stay ready to publish after their own save`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)

        syncEveryLine(viewModel)

        assertTrue(viewModel.canPublish.value)
        assertEquals(SYNCED_MS, viewModel.lyricsLines.value.map { it.timestampMs })
        assertEquals(listOf(10_000L, 20_000L, 30_000L), userLyrics.lines(TRACK.id)?.map { it.timestampMs })
    }

    @Test
    fun `a line nudged between hundredths stays held after its own save`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        viewModel.timing.hold(1)

        viewModel.timing.nudgeHeld(103)
        testScheduler.advanceUntilIdle()
        viewModel.timing.nudgeHeld(103)
        testScheduler.advanceUntilIdle()

        assertEquals(20_206L, viewModel.timing.held.value?.line?.timestampMs)
        assertEquals(20_206L, viewModel.lyricsLines.value[1].timestampMs)
        assertEquals(20_200L, userLyrics.lines(TRACK.id)?.get(1)?.timestampMs)
    }

    @Test
    fun `another writer's text releases the held line, shorter or not`() = runTest(dispatcher) {
        for (text in listOf("[00:10.00]Одна", "[00:11.00]Раз\n[00:12.00]Два\n[00:13.00]Три")) {
            val viewModel = loaded(storedOffsetMs = null)
            viewModel.timing.hold(2)

            userLyrics.replace(TRACK.id, parser.parseLrc(text))
            testScheduler.advanceUntilIdle()
            assertNull(viewModel.timing.held.value)
            viewModel.timing.nudgeHeld(100)
            testScheduler.advanceUntilIdle()

            assertEquals(parser.parseLrc(text), viewModel.lyricsLines.value)
            assertEquals(parser.parseLrc(text), userLyrics.lines(TRACK.id))
            stored.clear()
        }
    }

    @Test
    fun `another writer's text is never published in place of the synced one`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)

        userLyrics.replace(TRACK.id, parser.parseLrc("[00:10.00]Чужое"))
        testScheduler.advanceUntilIdle()
        viewModel.publishToLrclib()
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.canPublish.value)
        coVerify(exactly = 0) { lyricsService.publish(any()) }
    }

    @Test
    fun `another writer's text between two nudges ends the hold`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)
        viewModel.timing.hold(1)
        viewModel.timing.nudgeHeld(103)
        testScheduler.advanceUntilIdle()
        assertTrue(viewModel.canPublish.value)

        userLyrics.replace(TRACK.id, parser.parseLrc("[00:10.00]Чужое"))
        testScheduler.advanceUntilIdle()
        viewModel.timing.nudgeHeld(103)
        testScheduler.advanceUntilIdle()

        assertNull(viewModel.timing.held.value)
        assertFalse(viewModel.canPublish.value)
        assertEquals("Чужое", viewModel.lyricsLines.value.single().text)
        assertEquals("[00:10.00] Чужое\n", stored[TRACK.id]?.lyrics)
    }

    @Test
    fun `another writer's text stored while an own save finishes takes its place`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)
        val finished = CompletableDeferred<Unit>()
        coEvery { userLyricsDao.save(any(), any(), any(), any()) } coAnswers {
            store(firstArg(), secondArg(), thirdArg(), arg(3)).also { finished.await() }
        }

        viewModel.timing.hold(1)
        viewModel.timing.nudgeHeld(103)
        testScheduler.advanceUntilIdle()
        userLyrics.replace(TRACK.id, parser.parseLrc("[00:10.00]Чужое"))
        testScheduler.advanceUntilIdle()
        finished.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertNull(viewModel.timing.held.value)
        assertFalse(viewModel.canPublish.value)
        assertEquals("Чужое", viewModel.lyricsLines.value.single().text)
    }

    @Test
    fun `another writer's text the user's own save replaced leaves the shown lines alone`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)
        val started = CompletableDeferred<Unit>()
        coEvery { userLyricsDao.save(any(), any(), any(), any()) } coAnswers {
            started.await()
            store(firstArg(), secondArg(), thirdArg(), arg(3))
        }

        viewModel.timing.hold(1)
        viewModel.timing.nudgeHeld(103)
        userLyrics.replace(TRACK.id, parser.parseLrc("[00:10.00]Чужое"))
        testScheduler.advanceUntilIdle()
        started.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(SYNCED_MS[1] + 103, viewModel.timing.held.value?.line?.timestampMs)
        assertTrue(viewModel.canPublish.value)
        assertEquals(3, userLyrics.lines(TRACK.id)?.size)
    }

    @Test
    fun `lyrics found automatically after a sync are not offered for publishing`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)

        viewModel.searchOnline()
        testScheduler.advanceUntilIdle()
        viewModel.publishToLrclib()
        testScheduler.advanceUntilIdle()

        assertEquals(LyricsSource.ONLINE, viewModel.lyricsSource.value)
        assertFalse(viewModel.canPublish.value)
        coVerify(exactly = 0) { lyricsService.publish(any()) }
    }

    @Test
    fun `an export drops the version it wrote though it was timed between hundredths`() = runTest(dispatcher) {
        coEvery { lyricsExport.write(TRACK.id, any()) } returns "/music/1.lrc"
        val viewModel = loaded(storedOffsetMs = null)
        syncEveryLine(viewModel)

        viewModel.exportLrc()
        testScheduler.advanceUntilIdle()

        assertNull(stored[TRACK.id])
    }

    @Test
    fun `a draft whose track left the library stays in the editor`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        val events = mutableListOf<LyricsEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        testScheduler.runCurrent()
        viewModel.openEditor(LyricsEditorMode.EDIT)
        viewModel.editText = "Новое"
        deletedTracks += TRACK.id

        viewModel.saveEditedLyrics()
        testScheduler.advanceUntilIdle()
        testScheduler.runCurrent()

        assertTrue(viewModel.editState.value.isEditing)
        assertEquals("Новое", viewModel.editText)
        assertEquals("Первая", viewModel.lyricsLines.value.first().text)
        assertEquals(listOf<LyricsEvent>(LyricsEvent.NotSaved), events)
    }

    @Test
    fun `only a library track is edited, and only one with a file of its own exported`() = runTest(dispatcher) {
        val viewModel = loaded(storedOffsetMs = null)
        val offered = listOf(
            TRACK,
            TRACK.copy(id = -1, filePath = "content://media/1"),
            TRACK.copy(id = 0, filePath = "https://radio/stream"),
            TRACK.copy(id = 4, cue = TrackCue(2, startUs = 0L, endUs = null, sheetPath = "1.cue")),
        ).map { track ->
            playback.value = PlaybackState(currentTrack = track)
            testScheduler.advanceUntilIdle()
            viewModel.canEdit.value to viewModel.canExportLrc.value
        }

        assertEquals(listOf(true to true, false to false, false to false, true to false), offered)
    }

    private fun TestScope.syncEveryLine(viewModel: LyricsViewModel) {
        viewModel.openEditor(LyricsEditorMode.SYNC)
        for (positionMs in SYNCED_MS) {
            every { playbackManager.livePosition() } returns
                LivePosition(mediaId = "1", positionMs = positionMs, isPlaying = true)
            viewModel.sync.tap()
        }
        testScheduler.advanceUntilIdle()
    }

    private companion object {
        val SYNCED_MS = listOf(10_003L, 20_007L, 30_009L)
    }
}

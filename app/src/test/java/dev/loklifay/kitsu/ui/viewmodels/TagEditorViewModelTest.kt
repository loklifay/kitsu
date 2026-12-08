package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.CurrentTags
import dev.loklifay.kitsu.domain.service.MusicBrainzLookup
import dev.loklifay.kitsu.domain.service.RemoteArtworkService
import dev.loklifay.kitsu.domain.service.TagEditResult
import dev.loklifay.kitsu.domain.service.TagEditorService
import dev.loklifay.kitsu.domain.service.TrackMetadata
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The editor's snapshot, its undo and its cover search each answer the state they started from, not a later one. */
@OptIn(ExperimentalCoroutinesApi::class)
class TagEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val foundCover = CompletableDeferred<String?>()
    private val lookup = CompletableDeferred<MusicBrainzLookup?>()
    private val idsA = MusicBrainzIds(recordingId = "recording-a")

    private val tagEditorService = mockk<TagEditorService>(relaxed = true) {
        every { currentTags(any()) } returns CurrentTags(
            fields = TrackMetadataUpdate(title = "Song", artist = "Band", album = "Record"),
            file = null,
        )
        coEvery { autoTagFromMusicBrainz(any(), any(), any()) } coAnswers { lookup.await() }
        coEvery { updateMetadata(any(), any(), any(), any(), any()) } returns TagEditResult.Success
    }
    private val trackDao = mockk<TrackDao>(relaxed = true) {
        every { getById(1L) } returns flowOf(
            TrackEntity(
                id = 1L,
                title = "Song",
                artist = "Band",
                duration = 180_000,
                filePath = "/music/song.mp3",
                fileName = "song.mp3",
                fileSize = 1024,
            ),
        )
    }
    private val remoteArtworkService = mockk<RemoteArtworkService> {
        coEvery { fetchAlbumCover(any(), any(), any(), any()) } coAnswers { foundCover.await() }
    }
    private val preferences = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns flowOf(ScannerPreferences())
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    private fun TestScope.openEditor(): TagEditorViewModel = TagEditorViewModel(
        tagEditorService = tagEditorService,
        trackDao = trackDao,
        musicBrainzDao = mockk(relaxed = true),
        remoteArtworkService = remoteArtworkService,
        preferences = preferences,
        consent = mockk(),
        ioDispatcher = dispatcher,
        savedStateHandle = SavedStateHandle(mapOf("trackId" to 1L)),
    ).also { testScheduler.advanceUntilIdle() }

    private fun TestScope.filledEvents(editor: TagEditorViewModel): List<TagEditorEvent.Filled> {
        val events = mutableListOf<TagEditorEvent.Filled>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            editor.events.collect { if (it is TagEditorEvent.Filled) events += it }
        }
        return events
    }

    private fun TestScope.autoTagWith(editor: TagEditorViewModel, found: TrackMetadata) {
        editor.autoTag()
        lookup.complete(MusicBrainzLookup.Matched(found))
        testScheduler.advanceUntilIdle()
    }

    private fun savedIds(ids: MusicBrainzIds?) {
        coVerify(exactly = 1) {
            tagEditorService.updateMetadata(any(), any(), match { it.musicBrainz == ids }, any(), any())
        }
    }

    @Test
    fun `a cover chosen by hand during a search outranks its late answer`() = runTest(dispatcher) {
        val editor = openEditor()

        editor.findCoverOnline()
        testScheduler.runCurrent()
        editor.setArtwork(ArtworkEdit.Remove)
        foundCover.complete("/covers/found.jpg")
        testScheduler.advanceUntilIdle()

        assertEquals(ArtworkEdit.Remove, editor.artworkEdit.value)
        assertFalse(editor.state.value.isFetchingCover)
    }

    @Test
    fun `a cover found for an album typed over since is dropped`() = runTest(dispatcher) {
        val editor = openEditor()

        editor.findCoverOnline()
        testScheduler.runCurrent()
        editor.fields.album.setTextAndPlaceCursorAtEnd("Another record")
        foundCover.complete("/covers/found.jpg")
        testScheduler.advanceUntilIdle()

        assertEquals(ArtworkEdit.Keep, editor.artworkEdit.value)
        assertFalse(editor.state.value.isFetchingCover)
    }

    @Test
    fun `undoing an auto-tag drops its ids though a later fill took its own snapshot`() = runTest(dispatcher) {
        val editor = openEditor()
        val filled = filledEvents(editor)
        every { tagEditorService.parseFromFilename(any()) } returns TrackMetadataUpdate(title = "From name")

        autoTagWith(editor, TrackMetadata(album = "Found", musicBrainz = idsA))
        editor.parseFromFilename()
        editor.restore(filled[0].previous)
        editor.save()
        testScheduler.advanceUntilIdle()

        assertNull(editor.state.value.musicBrainz)
        savedIds(null)
    }

    @Test
    fun `undoing the later fill first keeps the ids the earlier one brought`() = runTest(dispatcher) {
        val editor = openEditor()
        val filled = filledEvents(editor)
        every { tagEditorService.parseFromFilename(any()) } returns TrackMetadataUpdate(title = "From name")

        autoTagWith(editor, TrackMetadata(album = "Found", musicBrainz = idsA))
        editor.parseFromFilename()
        editor.restore(filled[1].previous)
        assertEquals(idsA, editor.state.value.musicBrainz)
        editor.restore(filled[0].previous)
        editor.save()
        testScheduler.advanceUntilIdle()

        assertNull(editor.state.value.musicBrainz)
        assertEquals("Record", editor.fields.album.text.toString())
        savedIds(null)
    }

    @Test
    fun `a save waits for a cover search still running`() = runTest(dispatcher) {
        val editor = openEditor()
        editor.fields.title.setTextAndPlaceCursorAtEnd("Edited")

        editor.findCoverOnline()
        testScheduler.runCurrent()
        editor.save()
        testScheduler.runCurrent()

        assertFalse(editor.state.value.isSaving)
        coVerify(exactly = 0) { tagEditorService.updateMetadata(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a save waits for a lookup still running`() = runTest(dispatcher) {
        val editor = openEditor()
        editor.fields.title.setTextAndPlaceCursorAtEnd("Edited")

        editor.autoTag()
        testScheduler.runCurrent()
        editor.save()
        testScheduler.runCurrent()

        assertFalse(editor.state.value.isSaving)
        coVerify(exactly = 0) { tagEditorService.updateMetadata(any(), any(), any(), any(), any()) }
    }
}

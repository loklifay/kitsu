package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import app.cash.turbine.test
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.CheckedCopies
import dev.loklifay.kitsu.domain.service.CheckedCopy
import dev.loklifay.kitsu.domain.service.DeleteJournal
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.TrackDeletion
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.ConsentOutcome
import dev.loklifay.kitsu.ui.MediaStoreConsent
import dev.loklifay.kitsu.ui.askInBatches
import dev.loklifay.kitsu.util.SharedStorage
import io.mockk.MockKMatcherScope
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The system deletes an agreed batch at once; whatever Kitsu deletes itself waits for every agreement. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackDeleteViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val trackDeletion = mockk<TrackDeletion> {
        coEvery { delete(any(), any()) } answers { firstArg<Collection<Long>>().toSet() }
        coEvery { forgetDeleted(any()) } answers { firstArg<Map<Long, String>>().keys }
    }
    private val journalDir = Files.createTempDirectory("kitsu-delete-journal").toFile()
    private val consent = mockk<MediaStoreConsent>()
    private val uris = HashMap<Uri, Track>()
    private val storage = mockk<SharedStorage> {
        every { deletesDirectly() } returns false
        every { audioContentUriOf(INDEXED.filePath) } returns INDEXED_URI
        every { audioContentUriOf(SECOND_INDEXED.filePath) } returns SECOND_INDEXED_URI
        every { audioContentUriOf(UNINDEXED.filePath) } returns null
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        journalDir.deleteRecursively()
    }

    private fun viewModel() = TrackDeleteViewModel(
        trackDeletion = trackDeletion,
        deleteJournal = DeleteJournal(File(journalDir, "journal"), trackDeletion),
        consent = consent,
        storage = storage,
        ioDispatcher = dispatcher,
    )

    @Test
    fun `with all-files access the files are deleted directly and MediaStore is never asked`() = runTest(dispatcher) {
        every { storage.deletesDirectly() } returns true
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.delete(listOf(INDEXED, UNINDEXED), CheckedCopies())

            assertEquals(TrackDeleteEvent.Deleted(2), awaitItem())
        }
        coVerify(exactly = 1) { trackDeletion.delete(listOf(INDEXED.id, UNINDEXED.id), any()) }
        verify(exactly = 0) { storage.audioContentUriOf(any()) }
        coVerify(exactly = 0) { consent.ask(any(), any(), any()) }
    }

    @Test
    fun `a refused consent leaves the files outside MediaStore alone`() = runTest(dispatcher) {
        coEvery { consent.ask(ConsentKind.DELETE, any(), any()) } returns ConsentOutcome(emptyList(), refused = true)

        viewModel().delete(listOf(INDEXED, UNINDEXED), CheckedCopies())
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { trackDeletion.delete(any(), any()) }
        coVerify(exactly = 0) { trackDeletion.forgetDeleted(any()) }
    }

    @Test
    fun `batches agreed to before a refusal are forgotten and the rest is kept`() = runTest(dispatcher) {
        coEvery { consent.ask(ConsentKind.DELETE, asked(INDEXED_URI, SECOND_INDEXED_URI), any()) } returns
            ConsentOutcome(listOf(listOf(INDEXED_URI)), refused = true)
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.delete(listOf(INDEXED, SECOND_INDEXED, UNINDEXED), CheckedCopies())

            assertEquals(TrackDeleteEvent.Partly(deleted = 1, total = 3), awaitItem())
        }
        coVerify(exactly = 1) { trackDeletion.forgetDeleted(mapOf(INDEXED.id to INDEXED.filePath)) }
        coVerify(exactly = 0) { trackDeletion.delete(any(), any()) }
    }

    @Test
    fun `the files outside MediaStore go once every batch was agreed to`() = runTest(dispatcher) {
        coEvery { consent.ask(ConsentKind.DELETE, asked(INDEXED_URI), any()) } returns
            ConsentOutcome(listOf(listOf(INDEXED_URI)), refused = false)
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.delete(listOf(INDEXED, UNINDEXED), CheckedCopies())

            assertEquals(TrackDeleteEvent.Deleted(2), awaitItem())
        }
        coVerify(exactly = 1) { trackDeletion.forgetDeleted(mapOf(INDEXED.id to INDEXED.filePath)) }
        coVerify(exactly = 1) { trackDeletion.delete(listOf(UNINDEXED.id), any()) }
    }

    @Test
    fun `files no system dialog covers wait for Kitsu's own confirmation`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.delete(listOf(UNINDEXED), CheckedCopies())
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { trackDeletion.delete(any(), any()) }
        assertEquals(listOf(UNINDEXED), viewModel.confirming.value?.tracks)

        viewModel.confirm()
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { trackDeletion.delete(listOf(UNINDEXED.id), any()) }
    }

    @Test
    fun `a batch is journalled before its dialog and cleared once its consent is handled`() = runTest(dispatcher) {
        var journalledDuringAsk = 0
        coEvery { consent.ask(ConsentKind.DELETE, asked(INDEXED_URI), any()) } coAnswers {
            thirdArg<suspend (List<Uri>) -> Boolean>().invoke(listOf(INDEXED_URI))
            journalledDuringAsk = journalEntries()
            ConsentOutcome(listOf(listOf(INDEXED_URI)), refused = false)
        }

        viewModel().delete(listOf(INDEXED), CheckedCopies())
        testScheduler.advanceUntilIdle()

        assertEquals(1, journalledDuringAsk)
        assertEquals(0, journalEntries())
        coVerify(exactly = 1) { trackDeletion.forgetDeleted(mapOf(INDEXED.id to INDEXED.filePath)) }
    }

    @Test
    fun `a refused batch leaves nothing in the journal`() = runTest(dispatcher) {
        var asked = false
        coEvery { consent.ask(ConsentKind.DELETE, asked(INDEXED_URI), any()) } coAnswers {
            asked = thirdArg<suspend (List<Uri>) -> Boolean>().invoke(listOf(INDEXED_URI))
            ConsentOutcome(emptyList(), refused = true)
        }

        viewModel().delete(listOf(INDEXED), CheckedCopies())
        testScheduler.advanceUntilIdle()

        assertTrue(asked)
        assertEquals(0, journalEntries())
    }

    @Test
    fun `the second batch of a group is asked for after the first took its copy`() = runTest(dispatcher) {
        val copies = givenCopies()
        val asked = askEachBatch { batch -> batch.forEach { File(it.filePath).delete() } }

        viewModel().delete(copies.drop(1), checked(copies))
        testScheduler.advanceUntilIdle()

        assertEquals(copies.drop(1).map { listOf(it.id) }, asked)
    }

    @Test
    fun `a kept copy gone during the first dialog stops the second`() = runTest(dispatcher) {
        val copies = givenCopies()
        val asked = askEachBatch { batch -> (batch + copies.first()).forEach { File(it.filePath).delete() } }
        val viewModel = viewModel()

        viewModel.events.test {
            viewModel.delete(copies.drop(1), checked(copies))

            assertEquals(TrackDeleteEvent.ChangedKept(1), awaitItem())
            assertEquals(TrackDeleteEvent.Partly(deleted = 1, total = 2), awaitItem())
        }
        assertEquals(listOf(listOf(copies[1].id)), asked)
    }

    @Test
    fun `an agreed file that is still there and was rewritten stops the next batch`() = runTest(dispatcher) {
        val copies = givenCopies()
        val asked = askEachBatch { batch -> batch.forEach { File(it.filePath).writeText("rewritten") } }

        viewModel().delete(copies.drop(1), checked(copies))
        testScheduler.advanceUntilIdle()

        assertEquals(listOf(listOf(copies[1].id)), asked)
    }

    @Test
    fun `the direct part of a group passes its check after the system took the rest`() = runTest(dispatcher) {
        val copies = givenCopies()
        every { storage.audioContentUriOf(copies.last().filePath) } returns null
        askEachBatch { batch -> batch.forEach { File(it.filePath).delete() } }
        var held = false
        coEvery { trackDeletion.delete(listOf(copies.last().id), any()) } answers {
            held = secondArg<CheckedCopies>().stillHold(listOf(copies.last().id))
            setOf(copies.last().id)
        }

        viewModel().delete(copies.drop(1), checked(copies))
        testScheduler.advanceUntilIdle()

        assertTrue(held)
    }

    /** Three equal files in MediaStore, the first one kept. */
    private fun givenCopies(): List<Track> = (1L..3L).map { id ->
        val file = File(journalDir, "copy-$id.flac").also { it.writeText("audio") }
        INDEXED.copy(id = id, filePath = file.path, fileName = file.name).also { copy ->
            val uri = mockk<Uri>()
            uris[uri] = copy
            every { storage.audioContentUriOf(copy.filePath) } returns uri
        }
    }

    private fun checked(copies: List<Track>) = CheckedCopies(
        listOf(copies.map { CheckedCopy(it.id, it.filePath, FileVersion.of(File(it.filePath))) }),
    )

    /** Agrees to one file per dialog and runs [onAgreed]. Returns the batches. */
    private fun askEachBatch(onAgreed: (List<Track>) -> Unit): List<List<Long>> {
        val asked = mutableListOf<List<Long>>()
        coEvery { consent.ask(ConsentKind.DELETE, any(), any()) } coAnswers {
            val beforeEach = thirdArg<suspend (List<Uri>) -> Boolean>()
            askInBatches(secondArg<Collection<Uri>>(), batchSize = 1) { batch ->
                beforeEach(batch).also { goesOn ->
                    if (goesOn) {
                        val tracks = batch.map(uris::getValue)
                        asked += tracks.map { it.id }
                        onAgreed(tracks)
                    }
                }
            }
        }
        return asked
    }

    private fun journalEntries() = File(journalDir, "journal").list().orEmpty().size

    private fun MockKMatcherScope.asked(vararg uris: Uri) = match<Collection<Uri>> { it.toList() == uris.toList() }

    private companion object {
        val INDEXED = Track(
            id = 1,
            title = "Indexed",
            artist = "Artist",
            duration = 180_000,
            filePath = "/music/1.mp3",
            fileName = "1.mp3",
            fileSize = 1024,
        )
        val SECOND_INDEXED = INDEXED.copy(id = 2, filePath = "/music/2.mp3", fileName = "2.mp3")
        val UNINDEXED = INDEXED.copy(id = 3, filePath = "/music/hidden/3.mp3", fileName = "3.mp3")
        val INDEXED_URI = mockk<Uri>()
        val SECOND_INDEXED_URI = mockk<Uri>()
    }
}

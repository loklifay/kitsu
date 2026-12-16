package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import app.cash.turbine.test
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.DuplicateFinder
import dev.loklifay.kitsu.domain.service.KeepRule
import dev.loklifay.kitsu.service.PlaybackManager
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The screen follows the library rather than the taps: a deletion the system dialog refused leaves
 * the copy on screen, and a group of three loses exactly the copy that went.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DuplicateGroupsTest {

    private val libraryIds = MutableStateFlow(listOf(1L, 2L, 3L, 4L, 5L))
    private val trackRepository = mockk<TrackRepository> {
        every { getAllTrackIds() } returns libraryIds
        every { getDuplicateCandidates() } returns flowOf(emptyList())
    }
    private val duplicateFinder = mockk<DuplicateFinder> {
        every { groupByTags(any(), any()) } returns listOf(
            listOf(track(1), track(2), track(3)),
            listOf(track(4), track(5)),
        )
    }

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a deleted copy leaves its group, and a group down to one copy closes`() = runTest {
        val viewModel = viewModel()

        viewModel.groups.test {
            var groups = awaitItem()
            while (groups.size < 2) groups = awaitItem()
            assertEquals(listOf(1L, 2L, 3L), groups.first().tracks.map { it.id })

            libraryIds.value = listOf(1L, 3L, 4L)
            groups = awaitItem()

            assertEquals(1, groups.size)
            assertEquals(1L, groups.single().key)
            assertEquals(listOf(1L, 3L), groups.single().tracks.map { it.id })
        }
    }

    @Test
    fun `a plan never marks the last copy of a group`() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.plan.collect {} }
        runCurrent()
        viewModel.groups.test {
            var groups = awaitItem()
            while (groups.size < 2) groups = awaitItem()

            viewModel.planBy(KeepRule.SHORTEST_PATH)
            val pair = groups.last()
            viewModel.toggleMark(pair, 4L)
            viewModel.toggleMark(pair, 5L)

            assertEquals(setOf(4L), viewModel.plan.value?.marked?.intersect(setOf(4L, 5L)))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a group whose kept copy left the library loses its marks, and the others keep theirs`() = runTest {
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.plan.collect {} }
        runCurrent()
        viewModel.groups.test {
            var groups = awaitItem()
            while (groups.size < 2) groups = awaitItem()
            viewModel.planBy(KeepRule.OLDEST)
            assertEquals(setOf(2L, 3L, 5L), viewModel.plan.value?.marked)

            libraryIds.value = listOf(2L, 3L, 4L, 5L)
            groups = awaitItem()
            assertEquals(setOf(5L), viewModel.plan.value?.marked)

            viewModel.toggleMark(groups.first(), 2L)
            viewModel.toggleMark(groups.first(), 3L)
            assertEquals(setOf(2L, 5L), viewModel.plan.value?.marked)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `copies whose kept file is gone from disk are held back, its row still there or not`() = runTest {
        val folder = Files.createTempDirectory("kitsu-duplicates").toFile()
        val copies = (1L..3L).map { id -> track(id).copy(filePath = File(folder, "$id.mp3").path) }
        val pair = (4L..5L).map { id -> track(id).copy(filePath = File(folder, "$id.mp3").path) }
        (copies + pair).forEach { File(it.filePath).writeText("audio") }
        every { duplicateFinder.groupByTags(any(), any()) } returns listOf(copies, pair)
        val viewModel = viewModel()
        viewModel.groups.test {
            do {
                val found = awaitItem()
            } while (found.size < 2)
            File(copies.first().filePath).delete()
            val deleted = CompletableDeferred<List<Long>>()
            var kept = 0

            viewModel.deleteCopies(
                tracks = copies.drop(1) + pair.last(),
                delete = { tracks, _ -> deleted.complete(tracks.map { it.id }) },
                onChanged = { kept = it },
            )

            assertEquals(listOf(5L), deleted.await())
            assertEquals(2, kept)
            cancelAndIgnoreRemainingEvents()
        }
        folder.deleteRecursively()
    }

    private fun viewModel() = DuplicatesViewModel(
        context = mockk<Context>(relaxed = true),
        trackRepository = trackRepository,
        duplicateFinder = duplicateFinder,
        playbackManager = mockk<PlaybackManager>(relaxed = true),
        defaultDispatcher = dispatcher,
    )

    private fun track(id: Long) = Track(
        id = id,
        title = "Track",
        artist = "Artist",
        duration = 200_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        dateAdded = id,
        fileSize = 1024L,
    )
}

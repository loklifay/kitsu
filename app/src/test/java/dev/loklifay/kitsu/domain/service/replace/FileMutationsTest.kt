package dev.loklifay.kitsu.domain.service.replace

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A folder rename or delete and the rewrites of the files inside it must take turns, both ways. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileMutationsTest {

    private val mutations = FileMutations()
    private val folder = File("music", "Album")
    private val song = File(folder, "song.flac")

    @Test
    fun `a folder waits for a file inside it that is being rewritten`() = runTest {
        val rewriteDone = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch {
            mutations.of(song) {
                rewriteDone.await()
                order += "rewrite"
            }
        }
        runCurrent()

        val folderJob = launch { mutations.ofTree(folder) { order += "folder" } }
        runCurrent()
        assertFalse(folderJob.isCompleted)

        rewriteDone.complete(Unit)
        folderJob.join()
        assertEquals(listOf("rewrite", "folder"), order)
    }

    @Test
    fun `a rewrite inside a held folder waits for the folder`() = runTest {
        val folderDone = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch {
            mutations.ofTree(folder) {
                folderDone.await()
                order += "folder"
            }
        }
        runCurrent()

        val rewrite = launch { mutations.of(song) { order += "rewrite" } }
        runCurrent()
        assertFalse(rewrite.isCompleted)

        folderDone.complete(Unit)
        rewrite.join()
        assertEquals(listOf("folder", "rewrite"), order)
    }

    @Test
    fun `a file outside the held folder or in a sibling of the same prefix goes ahead`() = runTest {
        val folderDone = CompletableDeferred<Unit>()
        launch { mutations.ofTree(folder) { folderDone.await() } }
        runCurrent()

        var rewritten = 0
        mutations.of(File("music", "Album 2/song.flac")) { rewritten++ }
        mutations.of(File("music", "other.flac")) { rewritten++ }

        assertEquals(2, rewritten)
        folderDone.complete(Unit)
    }

    /** A full reset holds the root, which already ends in a separator. */
    @Test
    fun `holding the root waits for a rewrite anywhere`() = runTest {
        val rewriteDone = CompletableDeferred<Unit>()
        launch { mutations.of(song) { rewriteDone.await() } }
        runCurrent()

        val reset = launch { mutations.ofTree(File(File.separator)) {} }
        runCurrent()
        assertFalse(reset.isCompleted)

        rewriteDone.complete(Unit)
        reset.join()
    }

    @Test
    fun `the folder's holder may rewrite the files inside it`() = runTest {
        val rewritten = mutations.ofTree(folder) { mutations.of(song) { true } }

        assertTrue(rewritten)
    }
}

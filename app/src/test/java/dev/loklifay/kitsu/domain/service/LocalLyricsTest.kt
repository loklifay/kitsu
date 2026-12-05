package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.service.replace.FileMutations
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** An exported `.lrc` replaces the one beside the track whole or not at all: it may be the user's only copy. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalLyricsTest {

    @TempDir
    lateinit var folder: File

    private val fileMutations = FileMutations()
    private val localLyrics = LocalLyrics(fileMutations)

    @Test
    fun `a write that fails leaves the lrc beside the track as it was`() = runTest {
        val audio = File(folder, "song.mp3").apply { writeText("audio") }
        val lrc = File(folder, "song.lrc").apply { writeText("[00:05.00]Своё") }
        // Where the new text would be staged is taken, so the write breaks off before the rename.
        File(folder, "song.lrc.part").mkdirs()

        assertNull(localLyrics.writeSidecar(audio.path, "[00:06.00]Новое"))

        assertEquals("[00:05.00]Своё", lrc.readText())
    }

    @Test
    fun `an automatic save keeps an lrc of the user's that appears while it waits for the hold`() = runTest {
        val audio = File(folder, "song.mp3").apply { writeText("audio") }
        val released = CompletableDeferred<Unit>()
        launch { fileMutations.of(File(folder, "song.lrc")) { released.await() } }
        runCurrent()
        val saved = async { localLyrics.writeSidecarIfAbsent(audio.path, "[00:06.00]Найдено") }
        runCurrent()
        val users = File(folder, "song.LRC").apply { writeText("[00:05.00]Своё") }

        released.complete(Unit)

        assertNull(saved.await())
        assertEquals("[00:05.00]Своё", users.readText())
    }

    @Test
    fun `an automatic save leaves an lrc of another case alone`() = runTest {
        val audio = File(folder, "song.mp3").apply { writeText("audio") }
        val users = File(folder, "song.LRC").apply { writeText("[00:05.00]Своё") }

        assertNull(localLyrics.writeSidecarIfAbsent(audio.path, "[00:06.00]Найдено"))

        assertEquals("[00:05.00]Своё", users.readText())
        assertEquals(listOf("song.LRC", "song.mp3"), folder.list()?.sorted())
    }
}

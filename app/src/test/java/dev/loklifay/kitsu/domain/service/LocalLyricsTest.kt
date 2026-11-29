package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.service.replace.FileMutations
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** An exported `.lrc` replaces the one beside the track whole or not at all: it may be the user's only copy. */
class LocalLyricsTest {

    @TempDir
    lateinit var folder: File

    private val localLyrics = LocalLyrics(FileMutations())

    @Test
    fun `a write that fails leaves the lrc beside the track as it was`() = runTest {
        val audio = File(folder, "song.mp3").apply { writeText("audio") }
        val lrc = File(folder, "song.lrc").apply { writeText("[00:05.00]Своё") }
        // Where the new text would be staged is taken, so the write breaks off before the rename.
        File(folder, "song.lrc.part").mkdirs()

        assertNull(localLyrics.writeSidecar(audio.path, "[00:06.00]Новое"))

        assertEquals("[00:05.00]Своё", lrc.readText())
    }
}

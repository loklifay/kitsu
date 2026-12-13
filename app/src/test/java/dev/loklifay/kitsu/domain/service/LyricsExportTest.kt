package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.mockk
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

/** An exported `.lrc` goes beside the file the track's row names when it is written, never beside a stale path. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsExportTest {

    @TempDir
    lateinit var folder: File

    private val fileMutations = FileMutations()
    private var row: TrackEntity? = null
    private val trackDao = mockk<TrackDao> { coEvery { getTrackById(TRACK_ID) } answers { row } }
    private val export = LyricsExport(trackDao, fileMutations, LocalLyrics(fileMutations))

    @Test
    fun `a rename that lands while the export waits for the file is followed`() = runTest {
        val before = File(folder, "old.mp3").apply { writeText("audio") }
        row = entity(before)
        val released = CompletableDeferred<Unit>()
        launch {
            fileMutations.of(before) {
                released.await()
                val after = File(folder, "new.mp3")
                before.renameTo(after)
                row = entity(after)
            }
        }
        runCurrent()

        val written = async { export.write(TRACK_ID, LRC) }
        runCurrent()
        released.complete(Unit)

        assertEquals(File(folder, "new.lrc").absolutePath, written.await())
        assertEquals(listOf("new.lrc", "new.mp3"), folder.list()?.sorted())
    }

    @Test
    fun `a track whose file is gone gets no lrc`() = runTest {
        row = entity(File(folder, "gone.mp3"))

        assertNull(export.write(TRACK_ID, LRC))

        assertEquals(emptyList<String>(), folder.list()?.toList())
    }

    @Test
    fun `a cue track gets no lrc, its file is the whole image`() = runTest {
        val image = File(folder, "image.flac").apply { writeText("audio") }
        row = entity(image).copy(cueTrack = 2, cueSheet = "image.cue")

        assertNull(export.write(TRACK_ID, LRC))

        assertEquals(listOf("image.flac"), folder.list()?.toList())
    }

    private fun entity(file: File) = TrackEntity(
        id = TRACK_ID,
        title = "Song",
        artist = "Artist",
        duration = 200_000,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 5,
    )

    private companion object {
        const val TRACK_ID = 7L
        const val LRC = "[00:05.00]Своё"
    }
}

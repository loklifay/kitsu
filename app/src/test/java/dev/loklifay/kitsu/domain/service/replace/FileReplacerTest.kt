package dev.loklifay.kitsu.domain.service.replace

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * The direct-access path: the copy is staged beside the file and renamed over it. The MediaStore path
 * is [ReplaceJournal]'s, tested there against a [FileAccess] that fails on cue.
 */
class FileReplacerTest {

    private val workDir = Files.createTempDirectory("kitsu-replacer").toFile()
    private val musicDir = File(workDir, "music").apply { mkdirs() }
    private val journal = ReplaceJournal(File(workDir, "journal"))
    private val replacer = FileReplacer(workDir, null, journal)
    private val target = File(musicDir, "track.flac").apply { writeText("old tags") }

    @AfterEach
    fun tearDown() {
        workDir.deleteRecursively()
    }

    @Test
    fun `an edit replaces the file and leaves nothing beside it`() = runTest {
        replacer.edit(target, null) { copy ->
            assertEquals("flac", copy.extension)
            copy.writeText(copy.readText().replace("old", "new"))
        }

        assertEquals("new tags", target.readText())
        assertEquals(listOf("track.flac"), musicDir.list().orEmpty().toList())
    }

    @Test
    fun `an edit that fails leaves the file as it was and nothing beside it`() = runTest {
        val failure = runCatching {
            replacer.edit(target, null) { copy ->
                copy.writeText("half")
                throw IOException("the tag writer gave up")
            }
        }.exceptionOrNull()

        assertInstanceOf(IOException::class.java, failure)

        assertEquals("old tags", target.readText())
        assertEquals(listOf("track.flac"), musicDir.list().orEmpty().toList())
    }

    @Test
    fun `two edits of one file both land, the second on the first one's result`() = runTest {
        val secondStarted = CountDownLatch(1)

        withContext(Dispatchers.IO) {
            launch {
                replacer.edit(target, null) { copy ->
                    secondStarted.await(LATCH_WAIT_MS, TimeUnit.MILLISECONDS)
                    copy.appendText(" +title")
                }
            }
            launch {
                delay(EDIT_START_GAP_MS)
                replacer.edit(target, null) { copy ->
                    secondStarted.countDown()
                    copy.appendText(" +artist")
                }
            }
        }

        assertEquals("old tags +title +artist", target.readText())
    }

    @Test
    fun `a write that could not put the old bytes back is restored before the next edit`() = runTest {
        val damaging = object : FileAccess {
            override fun openRead() = target.inputStream()

            override fun overwrite(content: File) {
                target.writeText("half")
                throw IOException("I/O error")
            }
        }
        val content = File(workDir, "content").apply { writeText("new tags") }
        assertThrows(IOException::class.java) { journal.overwrite(target.path, null, damaging, content) }

        replacer.edit(target, null) { copy -> copy.appendText(" +title") }

        assertEquals("old tags +title", target.readText())
    }

    private companion object {
        const val LATCH_WAIT_MS = 500L
        const val EDIT_START_GAP_MS = 50L
    }
}

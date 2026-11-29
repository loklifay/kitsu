package dev.loklifay.kitsu.domain.service.replace

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A process killed mid-write is played by an [Error] the journal does not catch, and a second
 * journal over the same folder is the next start.
 */
class ReplaceJournalTest {

    private val workDir = Files.createTempDirectory("kitsu-journal").toFile()
    private val journalDir = File(workDir, "journal")
    private val target = File(workDir, "track.flac").apply { writeText(ORIGINAL) }
    private val content = File(workDir, "content").apply { writeText(REPLACEMENT) }

    @AfterEach
    fun tearDown() {
        workDir.deleteRecursively()
    }

    @Test
    fun `an overwrite leaves the new content and nothing in the journal`() {
        ReplaceJournal(journalDir).overwrite(target.path, null, PathAccess(target), content)

        assertEquals(REPLACEMENT, target.readText())
        assertJournalEmpty()
    }

    @Test
    fun `a write that fails halfway puts the old bytes back at once`() {
        val access = FailingAccess(target, halfway = true) { IOException("No space left on device") }

        assertThrows(IOException::class.java) {
            ReplaceJournal(journalDir).overwrite(target.path, null, access, content)
        }

        assertEquals(ORIGINAL, target.readText())
        assertJournalEmpty()
    }

    @Test
    fun `a write refused before it began leaves the file and the journal as they were`() {
        val access = FailingAccess(target, halfway = false, failRestore = true) { SecurityException("No consent") }

        assertThrows(SecurityException::class.java) {
            ReplaceJournal(journalDir).overwrite(target.path, null, access, content)
        }

        assertEquals(ORIGINAL, target.readText())
        assertJournalEmpty()
    }

    @Test
    fun `the next start restores a file the process died writing`() {
        dieWhileWriting(halfway = true)
        assertEquals(REPLACEMENT.take(REPLACEMENT.length / 2), target.readText())

        val recovery = ReplaceJournal(journalDir).recover { path, _ -> PathAccess(File(path)) }

        assertEquals(ORIGINAL, target.readText())
        assertEquals(listOf(target.path), recovery.settled)
        assertJournalEmpty()
    }

    @Test
    fun `the next start keeps a write that finished before the process died`() {
        dieWhileWriting(halfway = false)

        val recovery = ReplaceJournal(journalDir).recover { path, _ -> PathAccess(File(path)) }

        assertEquals(REPLACEMENT, target.readText())
        assertEquals(listOf(target.path), recovery.settled)
        assertJournalEmpty()
    }

    @Test
    fun `a restore the platform refuses waits in the journal for consent`() {
        dieWhileWriting(halfway = true, uri = CONTENT_URI)
        val refusing = FailingAccess(target, halfway = false) { SecurityException("No consent") }

        val refused = ReplaceJournal(journalDir).recover { _, _ -> refusing }

        assertEquals(listOf(Refused(target.path, CONTENT_URI)), refused.refused)
        assertEquals(emptyList<String>(), refused.settled)

        val consented = ReplaceJournal(journalDir).recover { path, _ -> PathAccess(File(path)) }

        assertEquals(ORIGINAL, target.readText())
        assertEquals(listOf(target.path), consented.settled)
        assertJournalEmpty()
    }

    @Test
    fun `a restore that failed right after the write is settled by the same journal`() {
        val journal = ReplaceJournal(journalDir)
        val access = FailingAccess(target, halfway = true, failRestore = true) { IOException("I/O error") }
        assertThrows(IOException::class.java) { journal.overwrite(target.path, null, access, content) }

        val recovery = journal.recover { path, _ -> PathAccess(File(path)) }

        assertEquals(ORIGINAL, target.readText())
        assertEquals(listOf(target.path), recovery.settled)
        assertJournalEmpty()
    }

    @Test
    fun `a sibling staged by a process that died is deleted at the next start`() {
        val staged = File(workDir, ".kitsu-1234abcd.flac")

        ReplaceJournal(journalDir).staging(staged) {
            staged.writeText(REPLACEMENT)
            ReplaceJournal(journalDir).recover { path, _ -> PathAccess(File(path)) }

            assertFalse(staged.exists())
        }

        assertEquals(ORIGINAL, target.readText())
        assertJournalEmpty()
    }

    @Test
    fun `a write still in progress in this process is left to finish`() {
        val journal = ReplaceJournal(journalDir)
        var duringWrite: Recovery? = null
        val access = object : FileAccess by PathAccess(target) {
            override fun overwrite(content: File) {
                FileOutputStream(target).use { it.write(REPLACEMENT.take(1).toByteArray()) }
                duringWrite = journal.recover { path, _ -> PathAccess(File(path)) }
                PathAccess(target).overwrite(content)
            }
        }

        journal.overwrite(target.path, null, access, content)

        assertEquals(Recovery(emptyList(), emptyList()), duringWrite)
        assertEquals(REPLACEMENT, target.readText())
        assertJournalEmpty()
    }

    private fun dieWhileWriting(halfway: Boolean, uri: String? = null) {
        val access = FailingAccess(target, halfway, failRestore = true) { ProcessDeath() }
        assertThrows(ProcessDeath::class.java) {
            ReplaceJournal(journalDir).overwrite(target.path, uri, access, content)
        }
        assertTrue(journalDir.list().orEmpty().isNotEmpty())
    }

    private fun assertJournalEmpty() = assertEquals(emptyList<String>(), journalDir.list().orEmpty().toList())

    /** Writes all or half of the content and fails with [failure]; the restore after it fails only if [failRestore]. */
    private class FailingAccess(
        private val file: File,
        private val halfway: Boolean,
        private val failRestore: Boolean = false,
        private val failure: () -> Throwable,
    ) : FileAccess {
        private var calls = 0

        override fun openRead(): InputStream = file.inputStream()

        override fun overwrite(content: File) {
            if (calls++ > 0 && !failRestore) return PathAccess(file).overwrite(content)
            val error = failure()
            if (error !is SecurityException) {
                val bytes = content.readBytes()
                file.writeBytes(if (halfway) bytes.copyOf(bytes.size / 2) else bytes)
            }
            throw error
        }
    }

    private class ProcessDeath : Error("killed")

    private companion object {
        const val ORIGINAL = "the file as the user had it"
        const val REPLACEMENT = "the file with the new tags written into it"
        const val CONTENT_URI = "content://media/external/audio/media/42"
    }
}

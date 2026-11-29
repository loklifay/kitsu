package dev.loklifay.kitsu.domain.service

import android.content.Context
import dev.loklifay.kitsu.data.local.dao.ErrorLogDao
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The copy in `filesDir/crashes` sits outside the table's rules, so it must age out and be wiped with the rows. */
class CrashFileRetentionTest {

    private val errorLogDao = mockk<ErrorLogDao>(relaxed = true)
    private lateinit var filesDir: File
    private lateinit var crashDir: File
    private lateinit var errorLoggingService: ErrorLoggingService

    @BeforeEach
    fun setUp() {
        filesDir = File.createTempFile("kitsu-crashes", "").also {
            it.delete()
            it.mkdirs()
        }
        crashDir = File(filesDir, "crashes").also { it.mkdirs() }
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns filesDir
        errorLoggingService = ErrorLoggingService(
            context = context,
            errorLogDao = errorLogDao,
            exceptionMapper = mockk(relaxed = true),
        )
    }

    @AfterEach
    fun tearDown() {
        filesDir.deleteRecursively()
    }

    @Test
    fun `clearing the log takes the crash reports with it`() = runTest {
        val report = crashFile("crash_1.txt", daysOld = 0)

        errorLoggingService.clearLogs()

        assertFalse(report.exists())
        coVerify { errorLogDao.deleteAll() }
    }

    @Test
    fun `a report older than the retention window goes when the rows do`() = runTest {
        val stale = crashFile("crash_old.txt", daysOld = 40)
        val recent = crashFile("crash_new.txt", daysOld = 1)

        errorLoggingService.cleanupOldLogs()

        assertFalse(stale.exists())
        assertTrue(recent.exists())
    }

    @Test
    fun `a crash loop cannot grow the directory without bound`() = runTest {
        val reports = (1..60).map { crashFile("crash_$it.txt", daysOld = 0) }

        errorLoggingService.cleanupOldLogs()

        assertEquals(50, reports.count { it.exists() })
    }

    private fun crashFile(name: String, daysOld: Int): File = File(crashDir, name).apply {
        writeText("FATAL CRASH")
        setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(daysOld.toLong()))
    }
}

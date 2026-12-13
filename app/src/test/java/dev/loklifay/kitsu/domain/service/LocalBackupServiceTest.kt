package dev.loklifay.kitsu.domain.service

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dev.loklifay.kitsu.util.WallClock
import dev.loklifay.kitsu.util.hasAllFilesAccess
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalBackupServiceTest {

    private val row = Uri.parse("content://media/external_primary/file/7")
    private val resolver = mockk<ContentResolver> {
        every { insert(any(), any()) } returns row
        every { openOutputStream(row) } returns ByteArrayOutputStream()
        every { update(row, any(), null, null) } returns 1
        every { delete(row, null, null) } returns 1
    }
    private val context = mockk<Context> { every { contentResolver } returns resolver }
    private val settingsExport = mockk<SettingsExportService> {
        coEvery { exportToStream(any()) } returns ExportResult.WRITTEN
    }
    private val service = LocalBackupService(context, settingsExport, mockk<WallClock> { every { nowMs() } returns 0L })

    @Before
    fun setUp() {
        mockkStatic(HAS_ACCESS)
        every { context.hasAllFilesAccess() } returns false
    }

    @After
    fun tearDown() = unmockkStatic(HAS_ACCESS)

    @Test
    fun `a published copy is a success`() = runTest {
        assertTrue(service.writeBackup() is BackupResult.Success)
    }

    @Test
    fun `a copy MediaStore did not publish is a failure`() = runTest {
        every { resolver.update(row, any(), null, null) } returns 0

        assertEquals(BackupResult.Failure, service.writeBackup())
    }

    @Test
    fun `a copy too large to import says so and leaves no row`() = runTest {
        coEvery { settingsExport.exportToStream(any()) } returns ExportResult.TOO_LARGE

        assertEquals(BackupResult.TooLarge, service.writeBackup())
        verify(exactly = 1) { resolver.delete(row, null, null) }
    }

    @Test
    fun `a copy too large for the documents folder is not tried through MediaStore`() = runTest {
        every { context.hasAllFilesAccess() } returns true
        coEvery { settingsExport.exportToStream(any()) } returns ExportResult.TOO_LARGE

        assertEquals(BackupResult.TooLarge, service.writeBackup())
        coVerify(exactly = 1) { settingsExport.exportToStream(any()) }
        verify(exactly = 0) { resolver.insert(any(), any()) }
    }

    @Test
    fun `a copy the documents folder did not take goes through MediaStore`() = runTest {
        every { context.hasAllFilesAccess() } returns true
        coEvery { settingsExport.exportToStream(any()) } returnsMany listOf(ExportResult.FAILED, ExportResult.WRITTEN)

        assertTrue(service.writeBackup() is BackupResult.Success)
    }

    private companion object {
        const val HAS_ACCESS = "dev.loklifay.kitsu.util.StorageAccessKt"
    }
}

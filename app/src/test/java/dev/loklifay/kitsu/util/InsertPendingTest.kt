package dev.loklifay.kitsu.util

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InsertPendingTest {

    private val row = Uri.parse("content://media/external_primary/file/7")
    private val resolver = mockk<ContentResolver> {
        every { insert(any(), any()) } returns row
        every { openOutputStream(row) } returns ByteArrayOutputStream()
        every { delete(row, null, null) } returns 1
    }
    private val context = mockk<Context> { every { contentResolver } returns resolver }

    @Test
    fun `a published row is the result`() {
        every { resolver.update(row, any(), null, null) } returns 1

        assertEquals(row, insert())
        verify(exactly = 0) { resolver.delete(any(), any(), any()) }
    }

    @Test
    fun `a row MediaStore did not publish is deleted`() {
        every { resolver.update(row, any(), null, null) } returns 0

        assertNull(insert())
        verify(exactly = 1) { resolver.delete(row, null, null) }
    }

    @Test
    fun `a row whose publishing throws is deleted`() {
        every { resolver.update(row, any(), null, null) } throws IllegalStateException("rename failed")

        assertNull(insert())
        verify(exactly = 1) { resolver.delete(row, null, null) }
    }

    private fun insert(): Uri? =
        context.insertPending(MediaStore.Files.getContentUri("external_primary"), ContentValues()) { true }
}

package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** An exported log leaves the device, so the storage root identifying it is dropped; the in-app log stays whole. */
class ErrorLogExportRedactionTest {

    @Test
    fun `the storage root is replaced wherever a message names it`() {
        val message = "Failed to process track: /storage/emulated/0/Music/nightcall.mp3"

        assertEquals(
            "Failed to process track: <storage>/Music/nightcall.mp3",
            ErrorLoggingService.redactStoragePaths(message, EXTERNAL_ROOT),
        )
    }

    @Test
    fun `the legacy sdcard spelling is caught too`() {
        assertEquals(
            "<storage>/Music/nightcall.mp3",
            ErrorLoggingService.redactStoragePaths("/sdcard/Music/nightcall.mp3", EXTERNAL_ROOT),
        )
    }

    @Test
    fun `a device that reports no storage root leaves the text as it was`() {
        val line = "at dev.loklifay.kitsu.domain.service.MediaScannerService.scan(MediaScannerService.kt:42)"

        assertEquals(line, ErrorLoggingService.redactStoragePaths(line, ""))
    }

    @Test
    fun `an entry is masked the same whether it is exported or copied`() {
        val log = ErrorLogEntity(
            severity = "ERROR",
            category = "FILE_SYSTEM",
            message = "Cannot delete /storage/emulated/0/Music/nightcall.mp3",
            stackTrace = "java.io.IOException: /storage/emulated/0/Music/nightcall.mp3\n\tat Foo.bar(Foo.kt:1)",
        )

        val entry = ErrorLoggingService.formatEntry(log, EXTERNAL_ROOT)

        assertFalse(EXTERNAL_ROOT in entry)
        assertTrue("  Cannot delete <storage>/Music/nightcall.mp3" in entry)
        assertTrue("    java.io.IOException: <storage>/Music/nightcall.mp3" in entry)
    }

    private companion object {
        const val EXTERNAL_ROOT = "/storage/emulated/0"
    }
}

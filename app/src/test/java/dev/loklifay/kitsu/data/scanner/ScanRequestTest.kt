package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The single place scanner preferences become scan arguments, so the units and the "folders only"
 * rule are pinned here.
 */
class ScanRequestTest {

    @Test
    fun `durations convert from seconds and minutes to milliseconds`() {
        val request = ScannerPreferences(minTrackDuration = 30, maxTrackDuration = 2).toScanRequest()

        assertEquals(30_000L, request.minDurationMs)
        assertEquals(120_000L, request.maxDurationMs)
    }

    @Test
    fun `no maximum stays no maximum`() {
        assertEquals(0L, ScannerPreferences(maxTrackDuration = 0).toScanRequest().maxDurationMs)
    }

    @Test
    fun `folder lists reach the request`() {
        val request = ScannerPreferences(
            scanMode = "folders_only",
            scanFolders = listOf("/music", "/sdcard/Music"),
            excludedFolders = listOf("/music/podcasts"),
            hiddenFolderPatterns = listOf("podcasts?"),
        ).toScanRequest()

        assertEquals(listOf("/music", "/sdcard/Music"), request.customFolderPaths)
        assertEquals(setOf("/music/podcasts"), request.excludedPaths)
        assertEquals(listOf("podcasts?"), request.hiddenFolderPatterns)
    }

    @Test
    fun `the whole-device mode walks no folder list, however stale one is stored`() {
        val request = ScannerPreferences(scanMode = "all", scanFolders = listOf("/music")).toScanRequest()

        assertEquals(emptyList<String>(), request.customFolderPaths)
        assertTrue(request.scanMediaStore)
    }

    @Test
    fun `the app folder mode walks only the app's own folder`() {
        val request = ScannerPreferences(scanMode = "app_folder", scanFolders = listOf("/music"))
            .toScanRequest(appFolder = { "/storage/emulated/0/Music/Kitsu" })

        assertEquals(listOf("/storage/emulated/0/Music/Kitsu"), request.customFolderPaths)
        assertFalse(request.scanMediaStore)
    }

    @Test
    fun `the default mode scans MediaStore`() {
        assertTrue(ScannerPreferences().toScanRequest().scanMediaStore)
    }

    @Test
    fun `folders-only with folders named skips MediaStore`() {
        val request = ScannerPreferences(
            scanMode = "folders_only",
            scanFolders = listOf("/music"),
        ).toScanRequest()

        assertFalse(request.scanMediaStore)
    }

    @Test
    fun `folders-only with nothing named still scans MediaStore, or it would scan nothing`() {
        val request = ScannerPreferences(scanMode = "folders_only", scanFolders = emptyList()).toScanRequest()

        assertTrue(request.scanMediaStore)
    }

    @Test
    fun `a forced rescan is the only thing that rewrites metadata`() {
        assertFalse(ScannerPreferences().toScanRequest().forceUpdateMetadata)
        assertTrue(ScannerPreferences().toScanRequest(forceUpdateMetadata = true).forceUpdateMetadata)
    }

    @Test
    fun `the remaining scanner switches are carried across`() {
        val request = ScannerPreferences(scanHiddenFolders = true, foldersAsAlbums = true).toScanRequest()

        assertTrue(request.scanHiddenFolders)
        assertTrue(request.foldersAsAlbums)
    }
}

package dev.loklifay.kitsu.data.scanner

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.appMusicFolder

/** Everything a scan run needs; [toScanRequest] is the only place that assembles it from [ScannerPreferences]. */
data class ScanRequest(
    val customFolderPaths: List<String> = emptyList(),
    val minDurationMs: Long = Constants.MIN_TRACK_DURATION_MS,
    val maxDurationMs: Long = 0L,
    val excludedPaths: Set<String> = emptySet(),
    val scanHiddenFolders: Boolean = false,
    val hiddenFolderPatterns: List<String> = emptyList(),
    val allowedExtensions: Set<String> = Constants.SUPPORTED_EXTENSIONS,
    val scanMediaStore: Boolean = true,
    val forceUpdateMetadata: Boolean = false,
    val foldersAsAlbums: Boolean = false,
    val readCueSheets: Boolean = true,
) {
    /** A walked folder list is also the library's boundary: what lies outside it is pruned. */
    val scope = LibraryScope(
        roots = customFolderPaths.takeUnless { scanMediaStore },
        excludedPaths = excludedPaths,
        hideDotFolders = !scanHiddenFolders,
        hiddenFolderPatterns = LibraryScope.compilePatterns(hiddenFolderPatterns),
    )

    /** False for limits that exclude each other; pruning by them would empty the library. */
    val admitsSomeLength: Boolean get() = maxDurationMs <= 0 || minDurationMs <= maxDurationMs
}

/**
 * MediaStore is skipped only when a folder list is walked, which happens only in "folders only" mode:
 * "all" hides the list, and a stale one must not add tracks.
 */
fun ScannerPreferences.toScanRequest(
    forceUpdateMetadata: Boolean = false,
    appFolder: () -> String = { appMusicFolder().absolutePath },
): ScanRequest {
    val walked = when (scanMode) {
        ScanMode.APP_FOLDER -> listOf(appFolder())
        ScanMode.FOLDERS_ONLY -> scanFolders
        else -> emptyList()
    }
    return ScanRequest(
        customFolderPaths = walked,
        minDurationMs = minTrackDuration * MILLIS_PER_SECOND,
        maxDurationMs = maxTrackDuration * MILLIS_PER_MINUTE,
        excludedPaths = excludedFolders.toSet(),
        scanHiddenFolders = scanHiddenFolders,
        hiddenFolderPatterns = hiddenFolderPatterns,
        scanMediaStore = walked.isEmpty(),
        forceUpdateMetadata = forceUpdateMetadata,
        foldersAsAlbums = foldersAsAlbums,
        readCueSheets = readCueSheets,
    )
}

/** The stored values of `PreferenceKeys.SCAN_MODE`. */
object ScanMode {
    const val ALL = "all"
    const val FOLDERS_ONLY = "folders_only"
    const val APP_FOLDER = "app_folder"
}

private const val MILLIS_PER_SECOND = 1000L
private const val MILLIS_PER_MINUTE = 60_000L

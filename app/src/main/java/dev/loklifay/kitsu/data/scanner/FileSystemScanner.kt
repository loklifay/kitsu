package dev.loklifay.kitsu.data.scanner

import android.media.MediaMetadataRetriever
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.isInsideFolder
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Walks folders directly: the scanner for the folder-only and app-folder modes, and for single-file adds. */
@Singleton
class FileSystemScanner @Inject constructor() {

    /**
     * Applies the minimum duration only: a cue image is longer than its tracks, so the maximum applies after the
     * cut. Files in [storedModifiedAt] not modified since land in [FolderScan.unchangedPaths] unopened.
     */
    fun scan(
        folderPaths: List<String>,
        minDurationMs: Long = Constants.MIN_TRACK_DURATION_MS,
        scope: LibraryScope = LibraryScope(),
        allowedExtensions: Set<String> = Constants.SUPPORTED_EXTENSIONS,
        existingPaths: Set<String> = emptySet(),
        storedModifiedAt: Map<String, Long> = emptyMap(),
        stop: () -> Boolean = { false },
    ): FolderScan {
        val tracks = mutableListOf<ScannedTrackData>()
        val unchangedPaths = mutableListOf<String>()

        walkAudioFiles(folderPaths, allowedExtensions, scope, stop) { file, besideSheet ->
            val path = file.absolutePath
            val storedAt = storedModifiedAt[path]
            when {
                path in existingPaths -> Unit
                // A sheet beside it may cut a file into tracks without the file itself changing.
                !besideSheet && storedAt != null && !isNewerFileDate(file.lastModified(), storedAt) ->
                    unchangedPaths += path
                else -> extractMetadata(file, minDurationMs)?.let(tracks::add)
            }
        }

        return FolderScan(tracks, unchangedPaths)
    }

    fun estimateFileCount(
        folderPaths: List<String>,
        allowedExtensions: Set<String> = Constants.SUPPORTED_EXTENSIONS,
        scope: LibraryScope = LibraryScope(),
        stop: () -> Boolean = { false },
    ): Int {
        var count = 0
        walkAudioFiles(folderPaths, allowedExtensions, scope, stop) { _, _ -> count++ }
        return count
    }

    /** Extract metadata for a single known audio file (e.g. a fresh Wi-Fi upload), if [request] admits it. */
    fun scanSingleFile(filePath: String, request: ScanRequest): ScannedTrackData? {
        val file = File(filePath)
        if (!file.isFile || file.extension.lowercase() !in request.allowedExtensions) return null
        if (!request.scope.admitsFile(file.absolutePath)) return null
        return extractMetadata(file, request.minDurationMs)
    }

    private fun walkAudioFiles(
        folderPaths: List<String>,
        allowedExtensions: Set<String>,
        scope: LibraryScope,
        stop: () -> Boolean,
        onFile: (file: File, besideSheet: Boolean) -> Unit,
    ) {
        fun walk(folder: File) {
            if (stop() || !scope.admitsFolder(folder.absolutePath)) return
            val files = folder.listFiles() ?: return
            val besideSheet = files.any { it.extension.equals(CUE_EXTENSION, ignoreCase = true) }
            for (file in files) {
                if (stop()) return
                if (file.isDirectory) {
                    walk(file)
                } else if (
                    file.isFile &&
                    file.extension.lowercase() in allowedExtensions &&
                    scope.admitsFile(file.absolutePath)
                ) {
                    onFile(file, besideSheet)
                }
            }
        }

        folderPaths.map(::File).filter { it.isDirectory }.forEach(::walk)
    }

    // MediaMetadataRetriever throws on files it cannot open; such a file is skipped.
    @Suppress("TooGenericExceptionCaught")
    private fun extractMetadata(file: File, minDurationMs: Long): ScannedTrackData? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)

            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val duration = durationStr?.toLongOrNull() ?: return null

            if (duration < minDurationMs) return null

            val fileNameNoExt = file.nameWithoutExtension
            val title = resolveTitle(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                fileNameNoExt,
            )
            val artist = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                default = NO_ARTIST,
            ) ?: NO_ARTIST
            val albumArtist = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                default = null,
            )
            val album = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                default = null,
            )
            val genre = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                default = null,
            )
            val year = parseTagYear(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR))
            val composer = cleanMetadata(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
                default = null,
            )
            val trackNumberStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            val discNumberStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
            // Bits per second, which is what the column holds; see `SmartPlaylistQuery` and `FileFacts`.
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()
            val sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                ?.toIntOrNull()
            val bitsPerSample = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                ?.toIntOrNull()
            val mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)

            val trackNumber = parseTagNumber(trackNumberStr)
            val discNumber = parseTagNumber(discNumberStr)

            ScannedTrackData(
                title = title,
                artist = artist,
                albumArtist = albumArtist,
                album = album,
                genre = genre,
                year = year,
                trackNumber = trackNumber,
                discNumber = discNumber,
                composer = composer,
                duration = duration,
                filePath = file.absolutePath,
                fileName = file.name,
                fileSize = file.length(),
                mimeType = mimeType,
                bitrate = bitrate,
                sampleRate = sampleRate,
                bitsPerSample = bitsPerSample,
                folderPath = file.parent ?: "",
                dateModified = file.lastModified(),
            )
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Could not read metadata: ${file.absolutePath}", e, category = ErrorCategory.SCANNER)
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }
}

/** What a folder walk read, and the files it found unchanged since the library last read them. */
data class FolderScan(val tracks: List<ScannedTrackData>, val unchangedPaths: List<String>)

internal fun isInsideExcluded(folderPath: String, excludedPaths: Set<String>): Boolean =
    excludedPaths.any { isInsideFolder(folderPath, it) }

private const val TAG = "FileSystemScanner"
private const val CUE_EXTENSION = "cue"

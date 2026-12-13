package dev.loklifay.kitsu.data.scanner

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the library from MediaStore in the "all" scan mode. */
@Singleton
class MediaStoreScanner @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val contentResolver: ContentResolver get() = context.contentResolver

    private val collection: Uri
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

    /** Which entry of [audioProjections] the provider on this device has accepted so far. */
    @Volatile
    private var projectionLevel = 0

    /**
     * Applies no duration filter, like the folder walk: the scan reconciles a file's rows to what the filters admit.
     * An empty [allowedExtensions] means no extension filter.
     */
    fun scan(
        scope: LibraryScope = LibraryScope(),
        allowedExtensions: Set<String> = Constants.SUPPORTED_EXTENSIONS,
    ): List<ScannedTrackData> {
        val tracks = mutableListOf<ScannedTrackData>()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} IS NOT NULL"
        val selectionArgs = emptyArray<String>()

        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"
        val filters = Filters(allowedExtensions, scope)

        queryAudio(selection, selectionArgs, sortOrder)?.use { cursor ->
            val columns = AudioColumns(cursor)
            while (cursor.moveToNext()) {
                scannedTrack(cursor, columns, filters)?.let(tracks::add)
            }
        }

        return tracks
    }

    fun estimateTotalCount(minDurationMs: Long = Constants.MIN_TRACK_DURATION_MS): Int {
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(minDurationMs.toString())

        contentResolver.query(
            collection,
            arrayOf(MediaStore.Audio.Media._ID),
            selection,
            selectionArgs,
            null,
        )?.use { cursor ->
            return cursor.count
        }
        return 0
    }

    /**
     * Every `.cue` file MediaStore indexes. Android 11+ shows other apps' non-media files only with all-files
     * access, so without it the list is empty.
     */
    fun cueSheetPaths(): List<String> {
        val files = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri(LEGACY_EXTERNAL_VOLUME)
        }
        val column = MediaStore.Files.FileColumns.DATA
        return try {
            contentResolver.query(files, arrayOf(column), "$column LIKE ?", arrayOf("%$CUE_SUFFIX"), null)
                ?.use { cursor ->
                    List(cursor.count) {
                        cursor.moveToPosition(it)
                        cursor.getString(0)
                    }
                }
                ?.filterNotNull()
                .orEmpty()
        } catch (e: SecurityException) {
            KitsuLog.w(TAG, "MediaStore refused the cue sheet query", e, category = ErrorCategory.SCANNER)
            emptyList()
        } catch (e: SQLiteException) {
            KitsuLog.w(TAG, "MediaStore rejected the cue sheet query", e, category = ErrorCategory.SCANNER)
            emptyList()
        }
    }

    /**
     * Queries with the widest documented projection and narrows on rejection: an API level does not guarantee
     * a column (`samplerate`, `bits_per_sample` sit behind a feature flag), and an unknown column fails the query.
     */
    private fun queryAudio(selection: String, args: Array<String>, sortOrder: String): Cursor? {
        val projections = audioProjections(Build.VERSION.SDK_INT)
        while (projectionLevel < projections.lastIndex) {
            try {
                return contentResolver.query(collection, projections[projectionLevel], selection, args, sortOrder)
            } catch (e: IllegalArgumentException) {
                onProjectionRejected(projections[projectionLevel], e)
            } catch (e: SQLiteException) {
                onProjectionRejected(projections[projectionLevel], e)
            }
        }
        return contentResolver.query(collection, projections.last(), selection, args, sortOrder)
    }

    private fun onProjectionRejected(projection: Array<String>, error: Exception) {
        projectionLevel++
        KitsuLog.w(
            TAG,
            "MediaStore rejected the projection ${projection.joinToString()}; retrying without its newest columns",
            error,
            category = ErrorCategory.SCANNER,
        )
    }

    private fun scannedTrack(cursor: Cursor, columns: AudioColumns, filters: Filters): ScannedTrackData? {
        // MediaStore's own string, not `File`'s normalised one: `file_path` is the row key for scans and the prune.
        val filePath = cursor.getString(columns.data) ?: return null
        val file = File(filePath)
        val folderPath = file.parent ?: return null
        if (!filters.admits(filePath, file.extension.lowercase())) return null

        val trackRaw = cursor.getInt(columns.track)
        val album = cleanMetadata(cursor.getString(columns.album), default = null, ignoreValues = UNKNOWN_VALUES)

        return ScannedTrackData(
            title = resolveTitle(cursor.getString(columns.title), file.nameWithoutExtension),
            artist = cleanMetadata(
                cursor.getString(columns.artist),
                default = NO_ARTIST,
                ignoreValues = UNKNOWN_VALUES,
            ) ?: NO_ARTIST,
            albumArtist = cleanMetadata(
                cursor.optString(columns.albumArtist),
                default = null,
                ignoreValues = UNKNOWN_VALUES,
            ),
            album = album,
            genre = cleanMetadata(cursor.optString(columns.genre), default = null, ignoreValues = UNKNOWN_VALUES),
            year = parseTagYear(cursor.getString(columns.year)),
            composer = cleanMetadata(cursor.getString(columns.composer), default = null, ignoreValues = UNKNOWN_VALUES),
            trackNumber = if (trackRaw > 0) trackRaw % DISC_MULTIPLIER else null,
            discNumber = if (trackRaw >= DISC_MULTIPLIER) trackRaw / DISC_MULTIPLIER else null,
            duration = cursor.getLong(columns.duration),
            filePath = filePath,
            fileName = file.name,
            fileSize = cursor.getLong(columns.size),
            mimeType = cursor.getString(columns.mimeType),
            // Bits per second, as the column holds it; see `SmartPlaylistQuery` and `FileFacts`.
            bitrate = cursor.optInt(columns.bitrate),
            sampleRate = cursor.optInt(columns.sampleRate),
            bitsPerSample = cursor.optInt(columns.bitsPerSample),
            folderPath = folderPath,
            dateModified = cursor.getLong(columns.dateModified) * MILLIS_PER_SECOND,
            albumMayBeFolderName = album != null && album == file.parentFile?.name,
            genreUnread = columns.genre < 0,
            // The track column also holds the disc and is empty for a file with a disc and no track.
            discUnread = trackRaw <= 0,
        )
    }

    /** What a scan admits, resolved once per query. */
    private class Filters(private val allowedExtensions: Set<String>, private val scope: LibraryScope) {
        fun admits(filePath: String, extension: String): Boolean {
            if (allowedExtensions.isNotEmpty() && extension !in allowedExtensions) return false
            return scope.admitsFile(filePath)
        }
    }

    /** Column indices of the open cursor; the optional ones are -1 when the projection dropped them. */
    private class AudioColumns(cursor: Cursor) {
        val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val data = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        val size = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
        val mimeType = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
        val year = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
        val track = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
        val dateModified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
        val composer = cursor.getColumnIndexOrThrow(COMPOSER_COLUMN)
        val albumArtist = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
        val genre = cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
        val bitrate = cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
        val sampleRate = cursor.getColumnIndex(MediaStore.Audio.AudioColumns.SAMPLERATE)
        val bitsPerSample = cursor.getColumnIndex(MediaStore.Audio.AudioColumns.BITS_PER_SAMPLE)
    }
}

private fun Cursor.optString(index: Int): String? = if (index >= 0) getString(index) else null

private fun Cursor.optInt(index: Int): Int? = if (index >= 0 && !isNull(index)) getInt(index) else null

/**
 * Widest to narrowest: `album_artist`/`genre`/`bitrate` are API 30, `samplerate`/`bits_per_sample`
 * API 36.
 */
internal fun audioProjections(sdkInt: Int): List<Array<String>> = buildList {
    if (sdkInt >= AUDIO_SAMPLE_COLUMNS_SDK) {
        add((BASE_COLUMNS + INDEXED_TAG_COLUMNS + AUDIO_SAMPLE_COLUMNS).toTypedArray())
    }
    if (sdkInt >= Build.VERSION_CODES.R) {
        add((BASE_COLUMNS + INDEXED_TAG_COLUMNS).toTypedArray())
    }
    add(BASE_COLUMNS.toTypedArray())
}

/** Columns MediaStore has always had. */
private val BASE_COLUMNS = listOf(
    MediaStore.Audio.Media.TITLE,
    MediaStore.Audio.Media.ARTIST,
    MediaStore.Audio.Media.ALBUM,
    MediaStore.Audio.Media.DURATION,
    MediaStore.Audio.Media.DATA,
    MediaStore.Audio.Media.SIZE,
    MediaStore.Audio.Media.MIME_TYPE,
    MediaStore.Audio.Media.YEAR,
    MediaStore.Audio.Media.TRACK,
    MediaStore.Audio.Media.DATE_MODIFIED,
    COMPOSER_COLUMN,
)

/** The audio table has had it since API 1; the SDK declares the constant on `MediaColumns` only from 30. */
private const val COMPOSER_COLUMN = "composer"

/** Tag columns MediaStore started indexing in API 30. */
private val INDEXED_TAG_COLUMNS = listOf(
    MediaStore.Audio.Media.ALBUM_ARTIST,
    MediaStore.Audio.Media.GENRE,
    MediaStore.Audio.Media.BITRATE,
)

/** Format columns added in API 36, behind `FLAG_AUDIO_SAMPLE_COLUMNS`. */
private val AUDIO_SAMPLE_COLUMNS = listOf(
    MediaStore.Audio.AudioColumns.SAMPLERATE,
    MediaStore.Audio.AudioColumns.BITS_PER_SAMPLE,
)

private const val AUDIO_SAMPLE_COLUMNS_SDK = 36

private val UNKNOWN_VALUES = setOf("<unknown>")

private const val TAG = "MediaStoreScanner"

/** `MediaStore.VOLUME_EXTERNAL` before Android 10 named it. */
private const val LEGACY_EXTERNAL_VOLUME = "external"
private const val CUE_SUFFIX = ".cue"

private const val MILLIS_PER_SECOND = 1000L

/** MediaStore packs disc and track as `disc * 1000 + track`. */
private const val DISC_MULTIPLIER = 1000

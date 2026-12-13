package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.cue.CueBinding
import dev.loklifay.kitsu.data.scanner.cue.CueSheet
import dev.loklifay.kitsu.data.scanner.cue.CueSheetEdit
import dev.loklifay.kitsu.data.scanner.cue.CueSheetIndex
import dev.loklifay.kitsu.data.scanner.cue.CueText
import dev.loklifay.kitsu.data.scanner.cue.CueTrackEdit
import dev.loklifay.kitsu.data.scanner.cue.MAX_SHEET_BYTES
import dev.loklifay.kitsu.data.scanner.cue.applyTo
import dev.loklifay.kitsu.data.scanner.cue.parseCueSheet
import dev.loklifay.kitsu.data.scanner.cue.readCueText
import dev.loklifay.kitsu.data.scanner.cue.readEmbeddedCueSheetText
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.replace.FileReplacer
import dev.loklifay.kitsu.domain.service.tags.ReplayGainTagKeys
import dev.loklifay.kitsu.domain.service.tags.ReplayGainTagKeys.TRACK_PREFIX
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.audioContentUriOf
import dev.loklifay.kitsu.util.readCapped
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Tag edits of cue tracks: their tags live in the sheet, which is rewritten, and the rows are read back from it.
 * The image's own tags describe the whole disc and stay.
 */
@Singleton
class CueTagWriter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val loudnessDao: TrackLoudnessDao,
    private val graphWriter: LibraryGraphWriter,
    private val fileTagWriter: FileTagWriter,
    private val fileReplacer: FileReplacer,
    private val fileMutations: FileMutations,
    private val mediaScannerService: MediaScannerService,
    private val preferences: UserPreferencesRepository,
) {

    /** Writes one sheet at a time; the outcomes come back in sheet order. */
    suspend fun write(tracks: List<TrackEntity>, updates: TrackMetadataUpdate): List<CueTagWrite> =
        writeSheets(tracks) { sheet, numbers, rows ->
            cueSheetEditOf(sheet, numbers, updates, rows.associate { it.cueTrack to it.artist })
        }

    /**
     * Puts [gains] into the sheets as `REM REPLAYGAIN_*`, which is where EAC and foobar2000 keep them per
     * track: a track's under its `TRACK`, the album's at the top of the sheet.
     */
    suspend fun writeReplayGain(tracks: List<TrackEntity>, gains: Map<Long, ReplayGainValues>): List<CueTagWrite> =
        writeSheets(tracks.filter { it.id in gains }) { _, _, rows ->
            // A blank value removes the line, so a gain from another tool does not survive.
            val written = rows.mapNotNull { row ->
                val values = gains[row.id] ?: return@mapNotNull null
                row.cueTrack to ReplayGainTagKeys.textOf(values).mapValues { it.value.orEmpty() }
            }
            CueSheetEdit(
                replayGain = written.firstOrNull()?.second.orEmpty().filterKeys { !it.startsWith(TRACK_PREFIX) },
                tracks = written.toMap().mapValues { (_, text) ->
                    CueTrackEdit(replayGain = text.filterKeys { it.startsWith(TRACK_PREFIX) })
                },
            )
        }

    private suspend fun writeSheets(tracks: List<TrackEntity>, editOf: SheetEditor): List<CueTagWrite> =
        withContext(Dispatchers.IO) {
            tracks.filter { it.cueTrack > 0 }
                .groupBy { requireNotNull(it.cueSheet) { "A cue track names its sheet" } }
                .map { (sheetPath, sheetTracks) -> writeSheet(sheetPath, sheetTracks, editOf) }
        }

    /** Held from reading the sheet to reading its rows back: an edit by number needs the sheet it changes. */
    private suspend fun writeSheet(sheetPath: String, tracks: List<TrackEntity>, editOf: SheetEditor): CueTagWrite =
        fileMutations.of(File(sheetPath)) {
            val rows = trackDao.getByCueSheet(sheetPath)
            // The rows as they are under the hold: a track moved to another sheet meanwhile is not edited here.
            val current = tracks.mapNotNull { track -> rows.firstOrNull { it.id == track.id } }
            if (current.size < tracks.size) return@of CueTagWrite.Stopped(tracks.size, TagEditFailure.CHANGED)
            val image = current.first().filePath
            val embedded = sheetPath == image
            val stored = if (embedded) EmbeddedSheet(image) else SheetFile(File(sheetPath))
            val original = stored.read()
                ?: return@of CueTagWrite.Stopped(tracks.size, TagEditFailure.FILE_NOT_WRITTEN)
            if (!stillCuts(sheetPath, current)) return@of CueTagWrite.Stopped(tracks.size, TagEditFailure.CHANGED)
            val edited = editedText(original, current, rows, editOf)
            val written = when {
                edited == null -> SheetWrite.Failed
                edited == original -> SheetWrite.Done
                else -> stored.write(edited)
            }
            when (written) {
                is SheetWrite.NeedsConsent -> CueTagWrite.NeedsConsent(tracks.size, written.uri)

                SheetWrite.Failed -> CueTagWrite.Stopped(tracks.size, TagEditFailure.FILE_NOT_WRITTEN)

                SheetWrite.Done -> if (readAgain(sheetPath, image, embedded, rows)) {
                    CueTagWrite.Written(tracks.size)
                } else {
                    CueTagWrite.Stopped(tracks.size, TagEditFailure.LIBRARY_NOT_UPDATED)
                }
            }
        }

    /**
     * Whether the sheet still cuts all [tracks] out of its own image at the same place.
     * Edits address tracks by number, so a changed `FILE` or a renumbering would redirect them.
     */
    private fun stillCuts(sheetPath: String, tracks: List<TrackEntity>): Boolean {
        val sheets = CueSheetIndex()
        return tracks.groupBy { it.filePath }.all { (image, ofImage) ->
            val binding = sheets.bindingFor(image)?.takeIf { it.sheetPath == sheetPath }
            binding != null && ofImage.all { binding.addresses(it) }
        }
    }

    /** The edit goes to the first track with the number, which must belong to this image. */
    private fun CueBinding.addresses(track: TrackEntity): Boolean {
        val edited = sheet.files.flatMap { it.tracks }.firstOrNull { it.number == track.cueTrack } ?: return false
        return tracks.any { it === edited } && abs(edited.startUs - track.cueStartUs) < CD_FRAME_US
    }

    private fun editedText(
        original: String,
        tracks: List<TrackEntity>,
        rows: List<TrackEntity>,
        editOf: SheetEditor,
    ): String? {
        val sheet = parseCueSheet(original) ?: return null
        return editOf(sheet, tracks.mapTo(HashSet()) { it.cueTrack }, rows).applyTo(original)
    }

    /**
     * The rows as the next scan would make them; forced, since an edit within one clock tick looks unchanged.
     * A sheet edit leaves the image's audio as it was, so a track that kept its span keeps its measurement.
     */
    private suspend fun readAgain(
        sheetPath: String,
        image: String,
        embedded: Boolean,
        rows: List<TrackEntity>,
    ): Boolean {
        val origin = graphWriter.originOf(rows.map { it.id })
        val request = preferences.scannerPreferences.first().toScanRequest(forceUpdateMetadata = true)
        val read = if (embedded) {
            mediaScannerService.scanSingleFile(image, request)
        } else {
            mediaScannerService.scanCueSheet(sheetPath, request) > 0
        }
        if (!read) return false
        val reread = trackDao.getByCueSheet(sheetPath)
        val before = rows.associateBy { it.id }
        reread.forEach { row ->
            val old = before[row.id] ?: return@forEach
            val moved = old.dateModified != row.dateModified
            if (moved && old.cueStartUs == row.cueStartUs && old.cueEndUs == row.cueEndUs) {
                loudnessDao.carryOver(row.id, old.dateModified, row.dateModified)
            }
        }
        // A renamed album or artist stays behind, empty, until the next scan unless this runs.
        graphWriter.onTracksRetagged(reread.map { it.id }, origin)
        return true
    }

    private fun interface SheetEditor {
        operator fun invoke(sheet: CueSheet, numbers: Set<Int>, rows: List<TrackEntity>): CueSheetEdit
    }

    private sealed interface SheetWrite {
        data object Done : SheetWrite

        data class NeedsConsent(val uri: Uri) : SheetWrite

        data object Failed : SheetWrite
    }

    private sealed interface StoredSheet {
        fun read(): String?

        suspend fun write(text: String): SheetWrite
    }

    /**
     * A `.cue` file, written back in its own encoding. On Android 11+ the app sees one only with all-files
     * access, which also permits the write; a non-media file has no consent dialog.
     */
    private inner class SheetFile(private val file: File) : StoredSheet {
        private var encoding: CueText? = null

        override fun read(): String? = try {
            file.inputStream().use { it.readCapped(MAX_SHEET_BYTES) }.readCueText().also { encoding = it }.text
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Could not read the cue sheet ${file.path}", e, category = ErrorCategory.FILE_SYSTEM)
            null
        }

        override suspend fun write(text: String): SheetWrite {
            val bytes = encoding?.encode(text) ?: return SheetWrite.Failed
            return try {
                fileReplacer.write(file, mediaUri = null) { copy -> copy.writeBytes(bytes) }
                MediaScannerConnection.scanFile(context, arrayOf(file.path), null, null)
                SheetWrite.Done
            } catch (e: IOException) {
                KitsuLog.w(TAG, "Could not write the cue sheet ${file.path}", e, category = ErrorCategory.FILE_SYSTEM)
                SheetWrite.Failed
            } catch (e: SecurityException) {
                KitsuLog.w(TAG, "No access to write ${file.path}", e, category = ErrorCategory.FILE_SYSTEM)
                SheetWrite.Failed
            }
        }
    }

    /** The sheet inside a FLAC image is its `CUESHEET` comment. */
    private inner class EmbeddedSheet(private val image: String) : StoredSheet {
        override fun read(): String? = readEmbeddedCueSheetText(File(image))

        override suspend fun write(text: String): SheetWrite {
            val mediaUri = context.audioContentUriOf(image)
            if (mediaUri != null && !File(image).canWrite() && !canWriteThrough(mediaUri)) {
                return SheetWrite.NeedsConsent(mediaUri)
            }
            val written = fileTagWriter.writeCueSheet(image, mediaUri, text)
            MediaScannerConnection.scanFile(context, arrayOf(image), null, null)
            return if (written is FileTagWriteResult.Written) SheetWrite.Done else SheetWrite.Failed
        }
    }

    /** Android 11+ refuses a write to another app's media until the user consents; opening is the cheap way to ask. */
    private fun canWriteThrough(uri: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return true
        return try {
            context.contentResolver.openFileDescriptor(uri, "rw")?.close()
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IOException) {
            true
        }
    }

    private companion object {
        const val TAG = "CueTagWriter"

        /** The finest `mm:ss:ff` step, 1/75 s. */
        const val CD_FRAME_US = 13_333L
    }
}

/** [tracks] counts the edited tracks the sheet covered. */
sealed interface CueTagWrite {
    val tracks: Int

    data class Written(override val tracks: Int) : CueTagWrite

    data class NeedsConsent(override val tracks: Int, val uri: Uri) : CueTagWrite

    data class Stopped(override val tracks: Int, val failure: TagEditFailure) : CueTagWrite
}

/**
 * The sheet edit that gives tracks [numbers] of [sheet] these tags. A track with no `PERFORMER` takes the
 * sheet's, so a new album artist would rename it; such tracks get theirs from [artists] written first.
 */
internal fun cueSheetEditOf(
    sheet: CueSheet,
    numbers: Set<Int>,
    updates: TrackMetadataUpdate,
    artists: Map<Int, String>,
): CueSheetEdit {
    val albumArtist = updates.albumArtist?.trim()
    val pinned = if (albumArtist == null) {
        emptyMap()
    } else {
        sheet.files.flatMap { it.tracks }
            .filter { it.performer == null }
            .mapNotNull { track -> (artists[track.number] ?: sheet.performer)?.let { track.number to it } }
            .filter { (_, artist) -> artist != albumArtist }
            .toMap()
    }
    val composer = updates.extended[ExtendedTag.COMPOSER]
    val tracks = (pinned.keys + numbers).associateWith { number ->
        val own = number in numbers
        CueTrackEdit(
            title = updates.title.takeIf { own },
            performer = updates.artist.takeIf { own } ?: pinned[number],
            songwriter = composer.takeIf { own },
        )
    }.filterValues { it.title != null || it.performer != null || it.songwriter != null }
    return CueSheetEdit(
        title = updates.album,
        performer = updates.albumArtist,
        genre = updates.genre,
        date = if (updates.clearYear) "" else updates.year?.toString(),
        discNumber = updates.discNumber?.toString(),
        tracks = tracks,
    )
}

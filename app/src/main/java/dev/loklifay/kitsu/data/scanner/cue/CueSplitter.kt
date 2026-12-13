package dev.loklifay.kitsu.data.scanner.cue

import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.parseTagYear
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.util.Constants
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.readCapped
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Replaces each scanned file a cue sheet describes with the tracks it is cut into.
 * A file whose sheet does not fit or is broken ([ScannedTrackData.brokenSheet]) stays one track.
 */
@Singleton
class CueSplitter @Inject constructor() {

    fun split(tracks: List<ScannedTrackData>): List<ScannedTrackData> {
        val sheets = CueSheetIndex()
        return tracks.flatMap { track ->
            val binding = sheets.bindingFor(track.filePath)
            if (binding?.sheet?.isBroken == true) {
                KitsuLog.w(TAG, "Broken track number in ${binding.sheetPath}", category = ErrorCategory.SCANNER)
                listOf(track.copy(brokenSheet = true))
            } else {
                binding?.let(track::splitBy) ?: listOf(track)
            }
        }
    }
}

/** The sheet that cuts one audio file: [tracks] are those of its `FILE` entry, or all of an embedded one. */
data class CueBinding(val sheetPath: String, val sheetModified: Long, val sheet: CueSheet, val tracks: List<CueTrack>)

/**
 * The tracks [binding] cuts this file into, or null when it does not fit. A track ends where the next `INDEX 01`
 * starts, so a pregap plays at the end of the previous track and no sample repeats or is skipped.
 */
fun ScannedTrackData.splitBy(binding: CueBinding): List<ScannedTrackData>? {
    val tracks = binding.tracksWithin(duration)
    if (tracks.size < MIN_SPLIT_TRACKS) return null
    val sheet = binding.sheet
    val remarks = sheet.remarks
    return tracks.mapIndexed { index, track ->
        val endUs = tracks.getOrNull(index + 1)?.startUs
        copy(
            title = track.title ?: UNTITLED_FORMAT.format(fileName.substringBeforeLast('.'), track.number),
            artist = track.performer ?: sheet.performer ?: artist,
            albumArtist = sheet.performer ?: albumArtist,
            album = sheet.title ?: album,
            genre = remarks[REM_GENRE] ?: genre,
            year = remarks[REM_DATE]?.let(::parseTagYear) ?: year,
            trackNumber = track.number,
            discNumber = remarks[REM_DISC_NUMBER]?.substringBefore('/')?.trim()?.toIntOrNull() ?: discNumber,
            composer = track.composerIn(sheet) ?: composer,
            duration = (endUs?.let { it / MICROS_PER_MILLI } ?: duration) - track.startUs / MICROS_PER_MILLI,
            dateModified = maxOf(dateModified, binding.sheetModified),
            albumMayBeFolderName = albumMayBeFolderName && sheet.title == null,
            cue = TrackCue(track.number, track.startUs, endUs, binding.sheetPath),
        )
    }
}

/** The track's own `SONGWRITER`, else the sheet's. */
private fun CueTrack.composerIn(sheet: CueSheet): String? = songwriter ?: sheet.songwriter

/** Whether this sheet cuts a file [durationMs] long into tracks, as [splitBy] would. */
fun CueBinding.cuts(durationMs: Long): Boolean = tracksWithin(durationMs).size >= MIN_SPLIT_TRACKS

private fun CueBinding.tracksWithin(durationMs: Long): List<CueTrack> = tracks
    .takeUnless { sheet.isBroken }.orEmpty()
    .filter { it.startUs < durationMs * MICROS_PER_MILLI }
    .distinctBy { it.number }
    .sortedBy { it.startUs }

/**
 * The sheets of the folders one scan passes through, each read once. A `FILE` entry matches by name, by name with
 * another audio extension (WAV ripped, FLAC kept), by the sheet's own name, then to the folder's only audio file.
 */
class CueSheetIndex {
    private val folders = HashMap<File, Map<String, CueBinding>>()

    fun bindingFor(audioPath: String): CueBinding? {
        val file = File(audioPath)
        val folder = file.parentFile ?: return null
        return folders.getOrPut(folder) { sheetsIn(folder) }[file.name] ?: embeddedBinding(audioPath, file)
    }

    private fun embeddedBinding(audioPath: String, file: File): CueBinding? {
        if (!file.extension.equals(FLAC_EXTENSION, ignoreCase = true)) return null
        val sheet = readEmbeddedCueSheet(file) ?: return null
        return CueBinding(audioPath, file.lastModified(), sheet, sheet.files.flatMap { it.tracks })
    }

    private fun sheetsIn(folder: File): Map<String, CueBinding> {
        val files = folder.listFiles()?.filter { it.isFile }.orEmpty()
        val sheetFiles = files.filter { it.extension.equals(CUE_EXTENSION, ignoreCase = true) }
        if (sheetFiles.isEmpty()) return emptyMap()
        val audio = files.map { it.name }
            .filter { it.substringAfterLast('.', "").lowercase() in Constants.SUPPORTED_EXTENSIONS }
        val bindings = HashMap<String, CueBinding>()
        // A sheet named after its image is the better of two that claim it ("album.cue" over "album (utf8).cue").
        for (sheetFile in sheetFiles.sortedBy { it.name }) {
            val sheet = readCueSheetFile(sheetFile) ?: continue
            for (entry in sheet.files) {
                val target = matchAudio(entry.name, sheetFile, sheet.files.size, audio) ?: continue
                val binding = CueBinding(sheetFile.path, sheetFile.lastModified(), sheet, entry.tracks)
                val claimed = bindings[target]
                if (claimed == null || binding.isBetterThan(claimed, target)) {
                    bindings[target] = binding
                }
            }
        }
        return bindings
    }

    private fun CueBinding.isBetterThan(other: CueBinding, target: String): Boolean =
        if (sheet.isBroken == other.sheet.isBroken) {
            namedAfter(File(sheetPath), target) && !namedAfter(File(other.sheetPath), target)
        } else {
            other.sheet.isBroken
        }

    private fun matchAudio(referenced: String, sheetFile: File, entries: Int, audio: List<String>): String? {
        val name = referenced.substringAfterLast('/').substringAfterLast('\\')
        val base = name.substringBeforeLast('.')
        return audio.firstOrNull { it == name }
            ?: audio.firstOrNull { it.equals(name, ignoreCase = true) }
            ?: audio.firstOrNull { it.substringBeforeLast('.').equals(base, ignoreCase = true) }
            ?: audio.takeIf { entries == 1 }?.let { candidates ->
                candidates.firstOrNull { namedAfter(sheetFile, it) } ?: candidates.singleOrNull()
            }
    }

    private fun namedAfter(sheetFile: File, audioName: String): Boolean =
        sheetFile.nameWithoutExtension.equals(audioName.substringBeforeLast('.'), ignoreCase = true)

    private companion object {
        const val CUE_EXTENSION = "cue"
        const val FLAC_EXTENSION = "flac"
    }
}

/** A parsed `.cue` file in any charset, broken sheets included; null when unreadable or not a sheet. */
fun readCueSheetFile(file: File): CueSheet? = readCueText(file)?.let { parseCueSheetAsWritten(it.text) }

/** How a `.cue` file is stored, as the reader decided it; null when unreadable. */
fun readCueSheetEncoding(file: File): CueEncoding? = readCueText(file)?.encoding

private fun readCueText(file: File): CueText? {
    if (file.length() > MAX_SHEET_BYTES) return null
    return try {
        file.inputStream().use { it.readCapped(MAX_SHEET_BYTES) }.readCueText()
    } catch (e: IOException) {
        KitsuLog.w(TAG, "Could not read the cue sheet ${file.path}", e, category = ErrorCategory.SCANNER)
        null
    }
}

private const val TAG = "CueSheet"

/** A 99-track sheet with every field filled is a few kilobytes; anything this large is not one. */
internal const val MAX_SHEET_BYTES = 512 * 1024L

private const val MIN_SPLIT_TRACKS = 2
private const val MICROS_PER_MILLI = 1_000L

/** A sheet without titles names its tracks after the image, which reads in any language. */
private const val UNTITLED_FORMAT = "%s #%02d"

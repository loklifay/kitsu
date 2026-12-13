package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.ExtendedTagsCandidate
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackMusicBrainzEntity
import dev.loklifay.kitsu.data.scanner.cue.CueSheet
import dev.loklifay.kitsu.data.scanner.cue.readCueSheetFile
import dev.loklifay.kitsu.data.scanner.cue.readEmbeddedCueSheet
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys
import dev.loklifay.kitsu.domain.service.tags.FileExtendedTags
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Reads the extended tags a scan cannot. A row is stamped with the `date_modified` it was read at;
 * rows with a different stamp are read in the background.
 * In-process, not a worker: the I/O is cheap and may restart.
 */
@Singleton
class ExtendedTagsSync @Inject constructor(
    private val trackDao: TrackDao,
    private val musicBrainzDao: TrackMusicBrainzDao,
    private val graphWriter: LibraryGraphWriter,
    private val transactions: TransactionRunner,
    private val progress: LibraryPassProgress,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val started = AtomicBoolean(false)

    /**
     * Reads every row left pending. A change during a pass folds into one more pass, which also
     * retries missing files (an unmounted card) and stops when nothing moved.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch(ioDispatcher) {
            for (signal in wake) readPending()
        }
        scope.launch(ioDispatcher) {
            trackDao.observeExtendedTagsPending().filter { it > 0 }.collect { wake.trySend(Unit) }
        }
    }

    /** Every file is read again, as after a change to how tags are read; the values stay until then. */
    suspend fun readAgain() {
        trackDao.forgetExtendedTags()
        start()
    }

    /** The tags of [rows] as their files hold them; blocking file reads, so off the main thread. */
    suspend fun read(rows: List<ExtendedTagsCandidate>): List<ExtendedRead> = withContext(ioDispatcher) {
        val sheets = HashMap<String, CueSheet?>()
        rows.groupBy { it.filePath }.flatMap { (path, fileRows) ->
            val file = File(path)
            if (!file.isFile) return@flatMap emptyList()
            val found = readFile(file)
            fileRows.map { row ->
                val sheetPath = row.cueSheet
                val tags = if (row.cueTrack > 0 && sheetPath != null) {
                    // The sheet's songwriter stands even when the image itself cannot be parsed.
                    val sheet = sheets.getOrPut(sheetPath) { readSheet(sheetPath, file) }
                    (found ?: NO_TAGS).forCueTrack(sheet, row.cueTrack)
                } else {
                    found
                }
                ExtendedRead(row.id, path, row.dateModified, tags)
            }
        }
    }

    /**
     * Stores each of [reads], with its sort names, only while its row still holds the file and version it was read
     * from.
     */
    suspend fun store(reads: List<ExtendedRead>) {
        if (reads.isEmpty()) return
        val byId = reads.associateBy { it.trackId }
        transactions.inTransaction {
            val rows = trackDao.getTracksIn(byId.keys)
                .filter { byId.getValue(it.id).isOf(it) }
            if (rows.isEmpty()) return@inTransaction
            writeRows(rows, byId)
            graphWriter.refreshSortNamesOf(rows)
            graphWriter.fillMissingAlbumYears(rows.mapNotNull { it.albumId })
        }
    }

    /**
     * Writes [rows] once each, with what [reads] found for the file version each now holds, for a caller's
     * transaction that changes the rows too. The caller refreshes the sort names afterwards.
     */
    suspend fun writeRows(rows: List<TrackEntity>, reads: Map<Long, ExtendedRead>) {
        val current = rows.associateWith { row -> reads[row.id]?.takeIf { it.isOf(row) } }
        trackDao.updateAll(
            current.map { (row, read) ->
                when {
                    read == null -> row
                    read.found == null -> row.copy(extendedTagsModified = row.dateModified)
                    else -> row.withExtendedTags(read.found.tags, row.dateModified, read.found.year)
                }
            },
        )
        val found = current.mapNotNull { (row, read) -> read?.found?.let { row.id to it.musicBrainz } }
        found.map { it.first }.chunked(SQL_BIND_CHUNK).forEach { musicBrainzDao.delete(it) }
        musicBrainzDao.upsert(
            found.filterNot { it.second.isEmpty }.map { (id, ids) -> TrackMusicBrainzEntity.of(id, ids) },
        )
    }

    // One pass must survive any single bad file or failed batch; the rows stay pending for the next.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun readPending() {
        val total = trackDao.countExtendedTagsPending()
        if (total == 0) return
        progress.start(KIND, total)
        var after = ""
        var done = 0
        try {
            while (true) {
                val batch = trackDao.getExtendedTagsPending(after, BATCH_ROWS)
                if (batch.isEmpty()) break
                // A batch cut by the limit may hold only part of the last file's cue tracks.
                val whole = if (batch.size < BATCH_ROWS) {
                    batch
                } else {
                    batch.dropLastWhile { it.filePath == batch.last().filePath }.ifEmpty { batch }
                }
                after = whole.last().filePath
                store(read(whole))
                done += whole.size
                progress.update(KIND, done.coerceAtMost(total), done)
            }
            progress.complete(KIND, done)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Extended tag pass stopped", e, category = ErrorCategory.SCANNER)
        } finally {
            progress.finish(KIND)
        }
    }

    // jaudiotagger answers a container it cannot parse with any of six checked exceptions.
    @Suppress("TooGenericExceptionCaught")
    private fun readFile(file: File): FileExtendedTags? = try {
        AudioTags.read(file)?.let(ExtendedTagKeys::read) ?: NO_TAGS
    } catch (e: Exception) {
        KitsuLog.d(TAG, "No extended tags read from ${file.name}: ${e.message}")
        null
    }

    private fun readSheet(sheetPath: String, image: File): CueSheet? =
        if (sheetPath == image.path) readEmbeddedCueSheet(image) else readCueSheetFile(File(sheetPath))

    private companion object {
        const val TAG = "ExtendedTagsSync"
        val KIND = LibraryPassProgress.Kind.EXTENDED_TAGS
        val NO_TAGS = FileExtendedTags(ExtendedTags(), MusicBrainzIds())

        /** Rows per read-and-store round: one transaction, so one refresh of the open lists, per round. */
        const val BATCH_ROWS = 200
    }
}

/** The tags [ExtendedTagsSync.read] found at [path] for the file version [readFor]; null [found] means unreadable. */
data class ExtendedRead(val trackId: Long, val path: String, val readFor: Long, val found: FileExtendedTags?) {
    /** A path freed by a move may hold another file with the same date. */
    fun isOf(row: TrackEntity): Boolean = path == row.filePath && readFor == row.dateModified
}

/**
 * The extended tags of track [number] cut out of an image: the composer from `SONGWRITER` (track, sheet, then
 * image), and of the image's tags only whole-disc ones: its recording id, work or tempo is one track's or none.
 */
internal fun FileExtendedTags.forCueTrack(sheet: CueSheet?, number: Int): FileExtendedTags {
    val track = sheet?.files?.flatMap { it.tracks }?.firstOrNull { it.number == number }
    val songwriter = track?.songwriter ?: sheet?.songwriter
    return FileExtendedTags(
        tags = ExtendedTags(
            composer = songwriter ?: tags.composer,
            composerSort = tags.composerSort.takeIf { songwriter == null },
            conductor = tags.conductor,
            orchestra = tags.orchestra,
            albumSort = tags.albumSort,
            albumArtistSort = tags.albumArtistSort,
        ),
        musicBrainz = MusicBrainzIds(
            releaseId = musicBrainz.releaseId,
            releaseGroupId = musicBrainz.releaseGroupId,
            albumArtistIds = musicBrainz.albumArtistIds,
        ),
        year = year,
    )
}

package dev.loklifay.kitsu.domain.service.loudness

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.LoudnessWriteTarget
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.scanner.isNewerFileDate
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.model.sameGain
import dev.loklifay.kitsu.domain.service.CueTagWrite
import dev.loklifay.kitsu.domain.service.CueTagWriter
import dev.loklifay.kitsu.domain.service.FileTagWriteResult
import dev.loklifay.kitsu.domain.service.FileTagWriter
import dev.loklifay.kitsu.domain.service.ReplayGainState
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.util.audioContentUriOf
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A track and the gains Kitsu would write into its tags. */
data class LoudnessTagWrite(val target: LoudnessWriteTarget, val values: ReplayGainValues) {
    /** The file carries a track gain that is not this measurement: another tool's, which the write replaces. */
    val replacesForeignTags: Boolean
        get() = target.tagTrackGainDb != null && !sameGain(target.tagTrackGainDb, values.trackGainDb)
}

/**
 * Puts Kitsu's measurement into the files as ReplayGain tags. The audio is untouched, so the measurement and the
 * row follow the file to its new `date_modified` instead of being decoded again.
 */
@Singleton
class LoudnessTagWriter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val loudnessDao: TrackLoudnessDao,
    private val trackDao: TrackDao,
    private val transactions: TransactionRunner,
    private val replayGainState: ReplayGainState,
    private val fileTagWriter: FileTagWriter,
    private val cueTagWriter: CueTagWriter,
    private val fileMutations: FileMutations,
) {

    /** What writing [trackIds] (the whole library when null) would change, album by album. */
    suspend fun plan(trackIds: Collection<Long>?, source: LoudnessSource): List<LoudnessTagWrite> =
        withContext(Dispatchers.IO) {
            val targets = trackIds?.chunked(SQL_BIND_CHUNK)?.flatMap { loudnessDao.writeTargets(it) }
                ?: loudnessDao.allWriteTargets()
            val albums = HashMap<Long, MeasuredLoudness?>()
            targets.filter { it.cueTrack > 0 || AudioTags.isWritable(File(it.filePath).extension) }
                .mapNotNull { target ->
                    val album = target.albumId?.let { albumId -> albums.getOrPut(albumId) { wholeAlbum(albumId) } }
                    loudnessTagsFor(target, album, source)?.let { LoudnessTagWrite(target, it) }
                }
        }

    /**
     * The files Android 11+ lets Kitsu rewrite only once the user agrees. A cue sheet beside its image is
     * not media: reaching it at all takes all-files access, which also covers writing it.
     */
    suspend fun urisNeedingConsent(writes: List<LoudnessTagWrite>): List<Uri> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        writes.map { it.target }
            .filter { it.cueTrack == 0 || it.cueSheet == it.filePath }
            .map { it.filePath }
            .distinct()
            .filterNot { File(it).canWrite() }
            .mapNotNull { context.audioContentUriOf(it) }
    }

    /** Writes file by file, then sheet by sheet; [onTrack] hears each track done. Returns the tracks written. */
    suspend fun write(
        writes: List<LoudnessTagWrite>,
        isStopped: () -> Boolean,
        onTrack: suspend (written: Boolean) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val (cueWrites, fileWrites) = writes.partition { it.target.cueTrack > 0 }
        val rewritten = mutableListOf<String>()
        for (write in fileWrites) {
            if (isStopped()) break
            val written = writeFile(write)
            if (written) rewritten += write.target.filePath
            onTrack(written)
        }
        var written = rewritten.size
        for (sheet in cueWrites.groupBy { it.target.cueSheet }.values) {
            if (isStopped()) break
            val gains = sheet.associate { it.target.trackId to it.values }
            val tracks = gains.keys.chunked(SQL_BIND_CHUNK).flatMap { trackDao.getTracksByIds(it) }
            val sheetWritten = cueTagWriter.writeReplayGain(tracks, gains).filterIsInstance<CueTagWrite.Written>()
                .sumOf { it.tracks }
            written += sheetWritten
            repeat(sheet.size) { onTrack(it < sheetWritten) }
        }
        if (rewritten.isNotEmpty()) MediaScannerConnection.scanFile(context, rewritten.toTypedArray(), null, null)
        if (written > 0) replayGainState.onMeasured()
        written
    }

    /** Writes the gains, then moves the row and measurement to the new version; skips a file changed since the plan. */
    private suspend fun writeFile(write: LoudnessTagWrite): Boolean = fileMutations.of(File(write.target.filePath)) {
        val target = write.target
        val file = File(target.filePath)
        val unchanged = loudnessDao.writeTargets(listOf(target.trackId)).singleOrNull() == target &&
            !isNewerFileDate(file.lastModified(), target.dateModified)
        if (!unchanged) return@of false
        val mediaUri = context.audioContentUriOf(target.filePath)
        val result = fileTagWriter.writeReplayGain(target.filePath, mediaUri, write.values)
        if (result !is FileTagWriteResult.Written) return@of false
        val modified = file.lastModified()
        val moved = transactions.inTransaction {
            val restamped = trackDao.restamp(target.trackId, target.dateModified, modified) > 0
            if (restamped) loudnessDao.carryOver(target.trackId, target.dateModified, modified)
            restamped
        }
        if (moved) replayGainState.tags(target.trackId)
        true
    }

    /** The album's measurement, only once every track of it is measured: a gain from half an album would be wrong. */
    private fun wholeAlbum(albumId: Long): MeasuredLoudness? =
        if (loudnessDao.albumTracks(albumId).all { it.measured }) replayGainState.albumOf(albumId) else null
}

/**
 * The gains to write into [target]: its measurement, and [album]'s when there is one. Null when the file already
 * carries them, or when its tags win and are another tool's.
 */
internal fun loudnessTagsFor(
    target: LoudnessWriteTarget,
    album: MeasuredLoudness?,
    source: LoudnessSource,
): ReplayGainValues? {
    val track = MeasuredLoudness(target.integratedLufs, target.peak)
    val values = ReplayGainValues(track.replayGainDb, track.peak, album?.replayGainDb, album?.peak)
    val ownTags = sameGain(target.tagTrackGainDb, values.trackGainDb)
    return when {
        target.tagged && source == LoudnessSource.TAGS && !ownTags -> null
        ownTags && sameGain(target.tagAlbumGainDb, values.albumGainDb) -> null
        else -> values
    }
}

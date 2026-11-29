package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.trim.AudioTrimmer
import dev.loklifay.kitsu.domain.service.trim.TrimFailure
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.domain.service.trim.TrimPlan
import dev.loklifay.kitsu.domain.service.trim.TrimResult
import dev.loklifay.kitsu.domain.service.trim.TrimWorker
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tag edits and trims for the Wi-Fi client. A browser cannot answer the write-consent dialog, so such a file is
 * refused with [WebEdit.NeedsConsent]; a cue track is not found for a trim, since its file is the whole image.
 */
@Singleton
class WifiEditing @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val tagEditorService: TagEditorService,
    private val audioTrimmer: AudioTrimmer,
    private val waveformCacheService: WaveformCacheService,
) {

    /** The file's own tags where it can be read, the library row where it cannot. */
    suspend fun tagsOf(trackId: Long): WebTags? = withContext(Dispatchers.IO) {
        val track = trackDao.getTrackById(trackId) ?: return@withContext null
        // A cue track's file is the whole image; its name says nothing about the track.
        val fromName = track.takeIf { it.cue == null }?.let { tagEditorService.parseFromFilename(it.fileName) }
            ?: TrackMetadataUpdate()
        WebTags(
            fields = tagEditorService.currentTags(track).fields,
            fileName = track.fileName,
            fromFileName = fromName,
        )
    }

    /** [cover] is the picked image's bytes, handed to the editor as the file it expects. */
    suspend fun saveTags(trackId: Long, updates: TrackMetadataUpdate, cover: ByteArray?): WebEdit =
        withContext(Dispatchers.IO) {
            val track = trackDao.getTrackById(trackId) ?: return@withContext WebEdit.Failed(WebEditError.NOT_FOUND)
            // One file per request: two editors saving at once must not hand each other their pictures.
            val coverFile = cover?.let { bytes ->
                File.createTempFile(COVER_UPLOAD_PREFIX, null, context.cacheDir).apply { writeBytes(bytes) }
            }
            try {
                val coverUri = coverFile?.let(Uri::fromFile)
                // The page sends every field; into a sheet goes only what differs from the track as it is.
                val changes = if (track.cue == null) updates else updates.changedFrom(track)
                // The page sends no version of its own: the edit goes to wherever the track's file is now.
                val result = tagEditorService.updateMetadata(trackId, opened = null, changes, coverUri)
                when (result) {
                    TagEditResult.Success -> WebEdit.Done()
                    is TagEditResult.NeedsPermission -> WebEdit.NeedsConsent
                    is TagEditResult.Error -> WebEdit.Failed(result.failure.toWebError())
                }
            } finally {
                coverFile?.delete()
            }
        }

    /** The editor reads the tracks itself, a chunk of ids at a time; ids no longer in the library drop out there. */
    suspend fun saveBatchTags(trackIds: List<Long>, updates: TrackMetadataUpdate): WebEdit =
        when (val result = trackIds.takeIf { it.isNotEmpty() }?.let { tagEditorService.batchUpdate(it, updates) }) {
            null -> WebEdit.Failed(WebEditError.NOT_FOUND)
            is BatchTagEditResult.Applied -> if (result.total == 0) {
                WebEdit.Failed(WebEditError.NOT_FOUND)
            } else {
                WebEdit.Done(result.succeeded, result.total)
            }
            is BatchTagEditResult.NeedsPermission -> WebEdit.NeedsConsent
        }

    /** The fields to fill, or the options to choose between, as in the app's auto-tag. */
    suspend fun lookupTags(title: String, artist: String, album: String): WebLookup? =
        when (val found = tagEditorService.autoTagFromMusicBrainz(title, artist, album)) {
            is MusicBrainzLookup.Matched -> WebLookup(found = found.metadata.asUpdate())
            is MusicBrainzLookup.Choices -> WebLookup(choices = found.options.map { it.asUpdate() })
            null -> null
        }

    private fun TrackMetadata.asUpdate() = TrackMetadataUpdate(
        title = title,
        artist = artist,
        album = album,
        year = year,
        trackNumber = trackNumber,
        musicBrainz = musicBrainz,
    )

    /** The editor's waveform at the app editor's resolution: about one bar per 25 ms. */
    suspend fun trimSourceOf(trackId: Long): WebTrimSource? {
        val track = withContext(Dispatchers.IO) { fileTrack(trackId) } ?: return null
        val bars = (track.duration / DETAIL_MS_PER_BAR).toInt().coerceIn(MIN_DETAIL_BARS, MAX_DETAIL_BARS)
        return WebTrimSource(
            durationMs = track.duration,
            lossless = audioTrimmer.supportFor(track.filePath).lossless,
            peaks = waveformCacheService.getDetailedWaveform(track.filePath, bars),
        )
    }

    suspend fun trim(trackId: Long, spec: WebTrimSpec): WebEdit {
        val track = withContext(Dispatchers.IO) { fileTrack(trackId) }
            ?: return WebEdit.Failed(WebEditError.NOT_FOUND)
        val result = audioTrimmer.trim(track.id, track.filePath, spec.planFor(track.duration), spec.mode)
        return when (result) {
            is TrimResult.Done ->
                WebEdit.Done(result.files, result.files, File(result.outputPath).name, result.tagsLost)
            is TrimResult.NeedsPermission -> WebEdit.NeedsConsent
            is TrimResult.Failed -> WebEdit.Failed(result.reason.toWebError())
        }
    }

    /** The trimmed audio as a cache file for the browser to download; the library is left alone. */
    suspend fun renderTrim(trackId: Long, spec: WebTrimSpec): Result<File> {
        val track = withContext(Dispatchers.IO) { fileTrack(trackId) }
            ?: return Result.failure(NoSuchElementException("track $trackId"))
        return when (val result = audioTrimmer.renderForSharing(track.filePath, spec.planFor(track.duration))) {
            is TrimResult.Done -> Result.success(File(result.outputPath))
            is TrimResult.NeedsPermission, is TrimResult.Failed ->
                Result.failure(IllegalStateException("render of track $trackId failed"))
        }
    }

    fun discardRender(file: File) = audioTrimmer.discardShared(file.path)

    /**
     * The batch trim runs in the app's worker, as it does from the library; a replace is refused up
     * front when any file would need consent, which only the phone can give.
     */
    suspend fun trimBatch(trackIds: List<Long>, headMs: Long, tailMs: Long, mode: TrimMode): WebEdit {
        val tracks = withContext(Dispatchers.IO) {
            val found = trackIds.chunked(SQL_BIND_CHUNK).flatMap { trackDao.getTracksByIds(it) }.associateBy { it.id }
            trackIds.mapNotNull { id -> found[id]?.takeIf { it.cue == null } }
        }
        if (tracks.isEmpty() || mode == TrimMode.SPLIT) return WebEdit.Failed(WebEditError.BAD_REQUEST)
        val needsConsent = mode == TrimMode.REPLACE &&
            withContext(Dispatchers.IO) { tracks.any { !File(it.filePath).canWrite() } }
        if (needsConsent) return WebEdit.NeedsConsent
        if (!TrimWorker.enqueue(context, tracks.map { it.id }, headMs, tailMs, mode)) {
            return WebEdit.Failed(WebEditError.WRITE_FAILED)
        }
        return WebEdit.Done(0, tracks.size)
    }

    private fun TrackMetadataUpdate.changedFrom(track: TrackEntity) = TrackMetadataUpdate(
        title = title.takeIf { it != track.title },
        artist = artist.takeIf { it != track.artist },
        album = album.takeIf { it != track.album },
        albumArtist = albumArtist.takeIf { it != track.albumArtist },
        year = year.takeIf { it != track.year },
        genre = genre.takeIf { it != track.genre },
        trackNumber = trackNumber.takeIf { it != track.trackNumber },
        discNumber = discNumber.takeIf { it != track.discNumber },
        extended = extended,
    )

    private suspend fun fileTrack(trackId: Long) = trackDao.getTrackById(trackId)?.takeIf { it.cue == null }

    private fun TagEditFailure.toWebError(): WebEditError = when (this) {
        TagEditFailure.INVALID_IMAGE -> WebEditError.INVALID_IMAGE
        TagEditFailure.NOT_INDEXED,
        TagEditFailure.FILE_NOT_WRITTEN,
        TagEditFailure.LIBRARY_NOT_UPDATED,
        TagEditFailure.CHANGED,
        -> WebEditError.WRITE_FAILED
    }

    private fun TrimFailure.toWebError(): WebEditError = when (this) {
        TrimFailure.NOT_FOUND -> WebEditError.NOT_FOUND
        TrimFailure.NOTHING_LEFT -> WebEditError.NOTHING_LEFT
        TrimFailure.UNSUPPORTED, TrimFailure.REPLACE_NEEDS_LOSSLESS -> WebEditError.UNSUPPORTED
        TrimFailure.WRITE_FAILED, TrimFailure.SOURCE_CHANGED -> WebEditError.WRITE_FAILED
        TrimFailure.TAGS_NOT_COPIED -> WebEditError.TAGS_NOT_COPIED
    }

    private companion object {
        const val COVER_UPLOAD_PREFIX = "wifi-cover-"
        const val DETAIL_MS_PER_BAR = 25L
        const val MIN_DETAIL_BARS = 1_000
        const val MAX_DETAIL_BARS = 20_000
    }
}

data class WebTags(val fields: TrackMetadataUpdate, val fileName: String, val fromFileName: TrackMetadataUpdate)

/** One of the two: [found] when a recording matched the fields, [choices] when none did. */
data class WebLookup(val found: TrackMetadataUpdate? = null, val choices: List<TrackMetadataUpdate> = emptyList())

data class WebTrimSource(val durationMs: Long, val lossless: Boolean, val peaks: FloatArray?)

/** What the editor chose, in milliseconds of the source; [cuts] are pairs of start and end. */
data class WebTrimSpec(val startMs: Long, val endMs: Long, val cuts: List<LongRange>, val mode: TrimMode) {
    fun planFor(durationMs: Long): TrimPlan = TrimPlan.of(
        sourceDurationUs = durationMs * MICROS_PER_MILLI,
        startUs = startMs * MICROS_PER_MILLI,
        endUs = endMs * MICROS_PER_MILLI,
        cuts = cuts.map { it.first * MICROS_PER_MILLI..it.last * MICROS_PER_MILLI },
    )

    private companion object {
        const val MICROS_PER_MILLI = 1_000L
    }
}

sealed interface WebEdit {
    /** [succeeded] of [total] files took the edit; [output] names the file a trim wrote, when it wrote one. */
    data class Done(
        val succeeded: Int = 1,
        val total: Int = 1,
        val output: String? = null,
        val tagsLost: Boolean = false,
    ) : WebEdit

    data object NeedsConsent : WebEdit

    data class Failed(val error: WebEditError) : WebEdit
}

enum class WebEditError(val code: String) {
    NOT_FOUND("not_found"),
    BAD_REQUEST("bad_request"),
    INVALID_IMAGE("invalid_image"),
    WRITE_FAILED("write_failed"),
    NOTHING_LEFT("trim_nothing_left"),
    UNSUPPORTED("trim_unsupported"),
    TAGS_NOT_COPIED("trim_tags_not_copied"),
}

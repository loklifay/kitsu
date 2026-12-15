package dev.loklifay.kitsu.domain.service

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteException
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.RetagOrigin
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.ExtendedTagsCandidate
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackLoudnessDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecording
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecordingApi
import dev.loklifay.kitsu.data.remote.api.MusicBrainzRecordingRelease
import dev.loklifay.kitsu.data.scanner.parseTagNumber
import dev.loklifay.kitsu.data.scanner.parseTagYear
import dev.loklifay.kitsu.data.scanner.repairEncoding
import dev.loklifay.kitsu.data.search.nameContains
import dev.loklifay.kitsu.data.search.sameName
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.domain.service.tags.ExtendedTagKeys
import dev.loklifay.kitsu.domain.service.tags.FileExtendedTags
import dev.loklifay.kitsu.util.DecodePolicy
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.MusicBrainzThrottle
import dev.loklifay.kitsu.util.audioContentUriOf
import dev.loklifay.kitsu.util.decodeSampledBitmap
import dev.loklifay.kitsu.util.encodeScaled
import dev.loklifay.kitsu.util.musicBrainzQuery
import dev.loklifay.kitsu.util.needsWriteConsent
import dev.loklifay.kitsu.util.withMetadataRetriever
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tag edits: the file first, then the MediaStore index and the library row. */
@Singleton
class TagEditorService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: KitsuDatabase,
    private val trackDao: TrackDao,
    private val loudnessDao: TrackLoudnessDao,
    private val graphWriter: LibraryGraphWriter,
    private val musicBrainzApi: MusicBrainzRecordingApi,
    private val musicBrainzThrottle: MusicBrainzThrottle,
    private val fileTagWriter: FileTagWriter,
    private val artworkStore: ArtworkCacheService,
    private val cueTagWriter: CueTagWriter,
    private val extendedTagsSync: ExtendedTagsSync,
    private val fileMutations: FileMutations,
) {
    // MediaMetadataRetriever throws unchecked on any malformed file.
    @Suppress("TooGenericExceptionCaught")
    fun readMetadata(filePath: String): TrackMetadata? = try {
        withMetadataRetriever(filePath) { retriever ->
            // Repaired here too, so the editor shows readable text and a save writes the fixed value back.
            TrackMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.repairEncoding(),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.repairEncoding(),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.repairEncoding(),
                albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.repairEncoding(),
                year = parseTagYear(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)),
                genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.repairEncoding(),
                trackNumber = parseTagNumber(
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                ),
                discNumber = parseTagNumber(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
                duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull(),
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE),
                embeddedArtwork = retriever.embeddedPicture,
            )
        }.withHiddenTags(File(filePath))
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Failed to read metadata", e, category = ErrorCategory.FILE_SYSTEM)
        null
    }

    /** The extended tags as the file holds them, which the retriever does not read; null when unreadable. */
    // jaudiotagger answers a container it cannot parse with any of six checked exceptions.
    @Suppress("TooGenericExceptionCaught")
    fun readExtended(filePath: String): FileExtendedTags? = try {
        AudioTags.read(File(filePath))?.let(ExtendedTagKeys::read)
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Failed to read the extended tags", e, category = ErrorCategory.FILE_SYSTEM)
        null
    }

    /** The tags an editor starts from: the file's where readable, else the row's; a cue track always uses the row's. */
    fun currentTags(track: TrackEntity): CurrentTags {
        val version = track.takeIf { it.cue == null }?.let { FileVersion.of(File(it.filePath)) }
        val file = readMetadata(track.filePath)
        val tags = file.takeIf { track.cue == null }
        val extended = track.takeIf { it.cue == null }?.let { readExtended(it.filePath)?.tags } ?: track.extendedTags
        return CurrentTags(
            fields = TrackMetadataUpdate(
                title = tags?.title ?: track.title,
                artist = tags?.artist ?: track.artist,
                album = tags?.album ?: track.album,
                albumArtist = tags?.albumArtist ?: track.albumArtist,
                year = tags?.year ?: track.year,
                genre = tags?.genre ?: track.genre,
                trackNumber = tags?.trackNumber ?: track.trackNumber,
                discNumber = tags?.discNumber ?: track.discNumber,
                extended = extended.toMap(),
            ),
            file = file,
            version = version,
        )
    }

    /** Raw AAC's ID3 tag, which the retriever skips, is what its editor has to show. */
    private fun TrackMetadata.withHiddenTags(file: File): TrackMetadata {
        val tags = AudioTags.readHiddenFromPlatform(file) ?: return this
        return copy(
            title = tags.title ?: title,
            artist = tags.artist ?: artist,
            album = tags.album ?: album,
            albumArtist = tags.albumArtist ?: albumArtist,
            year = parseTagYear(tags.year) ?: year,
            genre = tags.genre ?: genre,
            trackNumber = tags.trackNumber ?: trackNumber,
            discNumber = tags.discNumber ?: discNumber,
            embeddedArtwork = tags.picture ?: embeddedArtwork,
        )
    }

    /**
     * Writes the tags into the file, then MediaStore and the row (only if the file took them); a cue track uses its
     * sheet. The path is reread under the file's hold, so a moved file is followed while it is still [opened].
     */
    suspend fun updateMetadata(
        trackId: Long,
        opened: FileVersion?,
        updates: TrackMetadataUpdate,
        newArtwork: Uri? = null,
        removeArtwork: Boolean = false,
    ): TagEditResult = withContext(Dispatchers.IO) {
        repeat(MAX_ATTEMPTS) {
            val track = trackDao.getTrackById(trackId) ?: return@withContext TagEditResult.Error(TagEditFailure.CHANGED)
            if (track.cueTrack > 0) return@withContext editInSheet(track, updates)
            val file = File(track.filePath)
            val result = fileMutations.of(file) {
                when {
                    // Moved while this waited for the file: the next attempt goes after its new path.
                    trackDao.getTrackById(trackId)?.filePath != track.filePath -> null

                    opened != null && FileVersion.of(file) != opened -> TagEditResult.Error(TagEditFailure.CHANGED)

                    else -> editFile(trackId, track.filePath, updates, newArtwork, removeArtwork)
                }
            }
            if (result != null) return@withContext result
        }
        TagEditResult.Error(TagEditFailure.CHANGED)
    }

    private suspend fun editInSheet(track: TrackEntity, updates: TrackMetadataUpdate): TagEditResult =
        when (val written = cueTagWriter.write(listOf(track), updates).single()) {
            is CueTagWrite.Written -> TagEditResult.Success
            is CueTagWrite.NeedsConsent -> TagEditResult.NeedsConsent(written.uri)
            is CueTagWrite.Stopped -> TagEditResult.Error(written.failure)
        }

    private suspend fun editFile(
        trackId: Long,
        filePath: String,
        updates: TrackMetadataUpdate,
        newArtwork: Uri?,
        removeArtwork: Boolean,
    ): TagEditResult {
        // One save, one consent request: on Android 11+ a separate cover write is refused before the tag
        // write's consent dialog is shown.
        val artwork = newArtwork?.let {
            asJpeg(it) ?: return TagEditResult.Error(TagEditFailure.INVALID_IMAGE)
        }
        val origin = graphWriter.originOf(listOf(trackId))
        val write = writeTags(trackId, filePath, updates, artwork, removeArtwork && artwork == null)
        reindex(listOf(filePath))
        when (write) {
            is TagWrite.NeedsConsent -> return TagEditResult.NeedsConsent(write.uri)
            is TagWrite.Stopped -> return TagEditResult.Error(write.failure)
            is TagWrite.Written -> Unit
        }
        val artworkUri = artwork?.let { artworkStore.storeEncoded(it, JPEG_EXTENSION) }
        return if (applyToLibrary(listOf(write.row.copy(artworkUri = artworkUri)), origin)) {
            if (removeArtwork && artwork == null) trackDao.clearArtwork(trackId)
            TagEditResult.Success
        } else {
            TagEditResult.Error(TagEditFailure.LIBRARY_NOT_UPDATED)
        }
    }

    /**
     * Writes one track's tags to the index, then the container; the row is left to [applyToLibrary].
     * Consent is probed first, as a cover edit makes no index write that could be refused.
     */
    // MediaMetadataRetriever and the resolver throw unchecked; the edit reports failure instead.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun writeTags(
        trackId: Long,
        filePath: String,
        updates: TrackMetadataUpdate,
        artwork: ByteArray? = null,
        removeArtwork: Boolean = false,
    ): TagWrite = try {
        val mediaUri = findMediaStoreUri(filePath)
        val values = updates.toIndexValues()
        when {
            mediaUri == null -> TagWrite.Stopped(TagEditFailure.NOT_INDEXED)
            context.needsWriteConsent(File(filePath), mediaUri) -> TagWrite.NeedsConsent(mediaUri)
            values.size() > 0 && !writeIndexValues(mediaUri, values) -> TagWrite.NeedsConsent(mediaUri)
            else -> writeFile(trackId, filePath, mediaUri, updates, artwork, removeArtwork)
        }
    } catch (e: Exception) {
        KitsuLog.w(TAG, "Failed to write the tags of $filePath", e, category = ErrorCategory.FILE_SYSTEM)
        TagWrite.Stopped(TagEditFailure.FILE_NOT_WRITTEN)
    }

    /**
     * A failed container write leaves the local row alone: it would claim a tag the file lacks,
     * and the next full scan would revert it.
     */
    private suspend fun writeFile(
        trackId: Long,
        filePath: String,
        mediaUri: Uri,
        updates: TrackMetadataUpdate,
        artwork: ByteArray?,
        removeArtwork: Boolean,
    ): TagWrite {
        val written = fileTagWriter.write(filePath, mediaUri, updates, artwork, removeArtwork)
        if (written is FileTagWriteResult.Failed) return TagWrite.Stopped(TagEditFailure.FILE_NOT_WRITTEN)
        // The local row is what every screen reads, and below Android 11 it holds fields the index
        // has no column for, so it is written even when nothing went to MediaStore.
        val dateModified = (written as? FileTagWriteResult.Written)?.let { File(filePath).lastModified() }
        return TagWrite.Written(RowEdit(trackId, filePath, updates, dateModified))
    }

    /**
     * Rows and graph repair in one transaction, so library lists re-run once; extended tags are read back from the
     * file.
     */
    private suspend fun applyToLibrary(rows: List<RowEdit>, origin: RetagOrigin): Boolean {
        if (rows.isEmpty()) return true
        val reads = extendedTagsSync.read(
            rows.mapNotNull { row ->
                row.dateModified?.let { modified ->
                    ExtendedTagsCandidate(row.trackId, row.filePath, modified, cueTrack = 0, cueSheet = null)
                }
            },
        ).associateBy { it.trackId }
        val edits = rows.associateBy { it.trackId }
        // A track stays in the album of its folder when folders count as albums, as the scan puts it.
        return try {
            database.withTransaction {
                val before = tracksOf(edits.keys)
                val edited = before.map { track ->
                    edits.getValue(track.id).let { track.edited(it.updates, it.dateModified, it.artworkUri) }
                }
                // A tag edit leaves the audio as it was, so its measurement still holds for the new version.
                before.zip(edited).filter { (old, new) -> old.dateModified != new.dateModified }
                    .forEach { (old, new) -> loudnessDao.carryOver(old.id, old.dateModified, new.dateModified) }
                extendedTagsSync.writeRows(edited, reads)
                graphWriter.onTracksRetagged(edits.keys, origin)
                graphWriter.refreshSortNamesOf(tracksOf(edits.keys))
            }
            true
        } catch (e: SQLiteException) {
            KitsuLog.e(TAG, "Failed to store edited tags", e, category = ErrorCategory.DATABASE)
            false
        }
    }

    private suspend fun tracksOf(ids: Collection<Long>) = trackDao.getTracksIn(ids)

    /** Asks the platform to index a file it does not know yet, which a tag edit needs first. */
    fun requestIndexing(filePath: String) = reindex(listOf(filePath))

    /**
     * Re-reads the files the edit touched; the index must follow the container even after a half-failed write.
     */
    private fun reindex(filePaths: List<String>) =
        MediaScannerConnection.scanFile(context, filePaths.toTypedArray(), null, null)

    /** The columns MediaStore indexes for an audio file; the rest lives only in the local row. */
    private fun TrackMetadataUpdate.toIndexValues() = ContentValues().apply {
        title?.let { put(MediaStore.Audio.Media.TITLE, it) }
        artist?.let { put(MediaStore.Audio.Media.ARTIST, it) }
        album?.let { put(MediaStore.Audio.Media.ALBUM, it) }
        if (clearYear) putNull(MediaStore.Audio.Media.YEAR) else year?.let { put(MediaStore.Audio.Media.YEAR, it) }
        trackNumber?.let { put(MediaStore.Audio.Media.TRACK, it) }
        extended[ExtendedTag.COMPOSER]?.let { put(MediaStore.Audio.Media.COMPOSER, it.trim()) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            genre?.let { put(MediaStore.Audio.Media.GENRE, it) }
            albumArtist?.let { put(MediaStore.Audio.Media.ALBUM_ARTIST, it) }
            // Text in the index, because a disc number may read "1/2".
            discNumber?.let { put(MediaStore.Audio.Media.DISC_NUMBER, it.toString()) }
        }
    }

    /** False when the platform refused the write to ask the user first, as Android 11+ does. */
    private fun writeIndexValues(mediaUri: Uri, values: ContentValues): Boolean = try {
        context.contentResolver.update(mediaUri, values, null, null)
        true
    } catch (e: SecurityException) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) throw e
        false
    }

    /**
     * Writes nothing while any file needs consent; [BatchTagEditResult.NeedsConsent] names them all.
     * Cue tracks are edited in their sheets, one write per sheet.
     */
    suspend fun batchUpdate(trackIds: List<Long>, updates: TrackMetadataUpdate): BatchTagEditResult =
        withContext(Dispatchers.IO) {
            val (cueTracks, fileTracks) = tracksOf(trackIds).partition { it.cueTrack > 0 }
            val unconsented = urisNeedingConsent(cueTracks, fileTracks)
            if (unconsented.isNotEmpty()) return@withContext BatchTagEditResult.NeedsConsent(unconsented)
            val held = ArrayList<HeldWrites>()
            var pending = fileTracks
            var attempts = 0
            while (pending.isNotEmpty() && attempts++ < MAX_ATTEMPTS) {
                val round = pending.chunked(BATCH_FILES_HELD).map { writeHeld(it, updates) }
                held += round
                pending = round.flatMap { it.moved }
            }
            val cueWrites = cueTagWriter.write(cueTracks, updates)
            val refused = held.flatMap { it.writes }.filterIsInstance<TagWrite.NeedsConsent>().map { it.uri } +
                cueWrites.filterIsInstance<CueTagWrite.NeedsConsent>().map { it.uri }
            if (refused.isNotEmpty()) return@withContext BatchTagEditResult.NeedsConsent(refused)
            reindex(held.flatMap { it.paths })
            BatchTagEditResult.Applied(
                succeeded = held.sumOf { it.appliedRows } +
                    cueWrites.filterIsInstance<CueTagWrite.Written>().sumOf { it.tracks },
                total = fileTracks.size + cueTracks.size,
            )
        }

    /** A sheet beside its image needs no consent; one embedded in the image takes the image's. */
    private fun urisNeedingConsent(cueTracks: List<TrackEntity>, fileTracks: List<TrackEntity>): List<Uri> =
        (fileTracks + cueTracks.filter { it.cueSheet == it.filePath }).map { it.filePath }.distinct()
            .filterNot { File(it).canWrite() }
            .mapNotNull { path -> findMediaStoreUri(path)?.takeIf { context.needsWriteConsent(File(path), it) } }

    /**
     * A file is held from its write until its row is stored, as a single edit holds it, a few at a time.
     * A track whose row names another path under the hold has moved and comes back in [HeldWrites.moved].
     */
    private suspend fun writeHeld(chunk: List<TrackEntity>, updates: TrackMetadataUpdate): HeldWrites =
        fileMutations.ofAll(chunk.map { File(it.filePath) }) {
            val current = tracksOf(chunk.map { it.id }).associateBy { it.id }
            val (unmoved, moved) = chunk.partition { current[it.id]?.filePath == it.filePath }
            val origin = graphWriter.originOf(unmoved.map { it.id })
            val writes = unmoved.map { writeTags(it.id, it.filePath, updates) }
            val rows = writes.filterIsInstance<TagWrite.Written>().map { it.row }
            HeldWrites(
                writes = writes,
                appliedRows = if (applyToLibrary(rows, origin)) rows.size else 0,
                paths = unmoved.map { it.filePath },
                moved = moved.mapNotNull { track -> current[track.id]?.takeIf { it.cueTrack == 0 } },
            )
        }

    /** Recognises "Artist - Title", "01 - Title", "01. Artist - Title" and "01. Title". */
    fun parseFromFilename(fileName: String): TrackMetadataUpdate {
        val name = fileName.substringBeforeLast('.')

        val dashSplit = name.split(" - ", limit = 2)
        if (dashSplit.size == 2) {
            val first = dashSplit[0].trim()
            val second = dashSplit[1].trim()

            val trackNum = first.toIntOrNull()
            if (trackNum != null) {
                return TrackMetadataUpdate(title = second, trackNumber = trackNum)
            }

            val numPrefix = first.replace(Regex("""^\d+\.?\s*"""), "")
            val trackNumber = Regex("^(\\d+)").find(first)?.value?.toIntOrNull()

            return TrackMetadataUpdate(
                artist = numPrefix.ifEmpty { null },
                title = second,
                trackNumber = trackNumber,
            )
        }

        val dotSplit = name.split(". ", limit = 2)
        if (dotSplit.size == 2 && dotSplit[0].toIntOrNull() != null) {
            return TrackMetadataUpdate(
                title = dotSplit[1].trim(),
                trackNumber = dotSplit[0].toIntOrNull(),
            )
        }

        return TrackMetadataUpdate(title = name)
    }

    private fun asJpeg(imageUri: Uri): ByteArray? = try {
        decodeSampledBitmap(context, imageUri, MAX_EMBEDDED_ARTWORK_SIZE, DecodePolicy.FIT)
            ?.encodeScaled(MAX_EMBEDDED_ARTWORK_SIZE, Bitmap.CompressFormat.JPEG, ARTWORK_JPEG_QUALITY)
    } catch (e: IOException) {
        KitsuLog.w(TAG, "Failed to read the picked cover", e, category = ErrorCategory.FILE_SYSTEM)
        null
    } catch (e: SecurityException) {
        KitsuLog.w(TAG, "Failed to read the picked cover", e, category = ErrorCategory.FILE_SYSTEM)
        null
    }

    /** What MusicBrainz knows of the track being edited, or null when nothing; see [musicBrainzLookup]. */
    // Retrofit and Moshi both throw unchecked; either way there is simply no suggestion.
    @Suppress("TooGenericExceptionCaught")
    suspend fun autoTagFromMusicBrainz(title: String, artist: String, album: String? = null): MusicBrainzLookup? {
        val query = musicBrainzQuery("recording" to title, "artist" to artist)
        if (query.isBlank()) return null
        return try {
            val recordings = musicBrainzThrottle.throttled {
                musicBrainzApi.searchRecordings(query, limit = AUTO_TAG_CANDIDATES)
            }.recordings
            musicBrainzLookup(recordings, title, artist, album)
        } catch (e: Exception) {
            KitsuLog.w(TAG, "MusicBrainz lookup failed", e, category = ErrorCategory.NETWORK)
            null
        }
    }

    private fun findMediaStoreUri(filePath: String): Uri? = context.audioContentUriOf(filePath)
}

/** How far one track's edit got; a written file's row waits for the rest of the batch. */
private sealed interface TagWrite {
    data class Written(val row: RowEdit) : TagWrite

    data class NeedsConsent(val uri: Uri) : TagWrite

    data class Stopped(val failure: TagEditFailure) : TagWrite
}

private class HeldWrites(
    val writes: List<TagWrite>,
    val appliedRows: Int,
    val paths: List<String>,
    val moved: List<TrackEntity>,
)

/** The local row of a track whose file already holds the new tags; null fields stay as they are. */
private data class RowEdit(
    val trackId: Long,
    val filePath: String,
    val updates: TrackMetadataUpdate,
    val dateModified: Long?,
    val artworkUri: String? = null,
)

/**
 * The row with [updates] applied as a scan would store them; `date_modified` follows the file or the next scan rereads
 * it.
 */
internal fun TrackEntity.edited(updates: TrackMetadataUpdate, dateModified: Long?, artworkUri: String?) = copy(
    title = updates.title ?: title,
    artist = updates.artist ?: artist,
    album = updates.album.clearedOr(album),
    albumArtist = updates.albumArtist.clearedOr(albumArtist),
    year = if (updates.clearYear) null else updates.year ?: year,
    genre = updates.genre.clearedOr(genre),
    trackNumber = updates.trackNumber ?: trackNumber,
    discNumber = updates.discNumber ?: discNumber,
    dateModified = dateModified ?: this.dateModified,
    artworkUri = artworkUri ?: this.artworkUri,
)

private fun String?.clearedOr(current: String?): String? = when {
    this == null -> current
    isEmpty() -> null
    else -> this
}

private const val TAG = "TagEditorService"

/** Enough answers for the right recording to be among them when the first is a cover or a live take. */
private const val AUTO_TAG_CANDIDATES = 5
private const val BATCH_FILES_HELD = 32

/** A file moved more often than this while an edit waited for it is left alone. */
private const val MAX_ATTEMPTS = 3

/** What auto-tag found: the recording the fields name, or the answers for the user to choose between. */
sealed interface MusicBrainzLookup {
    data class Matched(val metadata: TrackMetadata) : MusicBrainzLookup

    /** One recording on one release per option, each with every id: picking one names the edition. */
    data class Choices(val options: List<TrackMetadata>) : MusicBrainzLookup
}

/** Releases of one recording offered as separate options; past these the list stops helping. */
private const val RELEASES_PER_RECORDING = 3
private const val MAX_CHOICES = 12

/**
 * What auto-tag makes of [recordings]: a recording matching title and artist is taken, with ids only as far as
 * that evidence goes; otherwise every recording-and-release pair is offered.
 */
internal fun musicBrainzLookup(
    recordings: List<MusicBrainzRecording>,
    title: String,
    artist: String,
    album: String?,
): MusicBrainzLookup? {
    val matched = recordings.firstOrNull { recording ->
        sameName(recording.title, title) &&
            (artist.isBlank() || nameContains(recording.artistCredit.joinToString(" ") { it.name.orEmpty() }, artist))
    }
    if (matched == null) {
        val options = recordings.flatMap { recording ->
            recording.releases.take(RELEASES_PER_RECORDING).ifEmpty { listOf(null) }
                .map { release -> recording.metadataOn(release, releaseIds = true) }
        }.take(MAX_CHOICES)
        return options.takeIf { it.isNotEmpty() }?.let(MusicBrainzLookup::Choices)
    }
    val albumRelease = album?.takeIf { it.isNotBlank() }
        ?.let { wanted -> matched.releases.firstOrNull { sameName(it.title, wanted) } }
    val metadata = if (albumRelease != null) {
        matched.metadataOn(albumRelease, releaseIds = true)
    } else {
        matched.metadataOn(matched.releases.firstOrNull(), releaseIds = false)
    }
    return MusicBrainzLookup.Matched(metadata)
}

private fun MusicBrainzRecording.metadataOn(release: MusicBrainzRecordingRelease?, releaseIds: Boolean): TrackMetadata {
    val releaseTrack = release?.media?.firstOrNull()?.tracks?.firstOrNull()
    return TrackMetadata(
        title = title?.ifBlank { null },
        artist = artistCredit.firstOrNull()?.name?.ifBlank { null },
        album = release?.title?.ifBlank { null },
        year = parseTagYear(release?.date),
        trackNumber = releaseTrack?.number?.toIntOrNull(),
        musicBrainz = MusicBrainzIds(
            recordingId = id,
            artistIds = artistCredit.mapNotNull { it.artist?.id },
            releaseId = release?.id?.takeIf { releaseIds },
            releaseGroupId = release?.releaseGroup?.id?.takeIf { releaseIds },
            releaseTrackId = releaseTrack?.id?.takeIf { releaseIds },
        ).takeUnless { it.isEmpty },
    )
}
private const val ARTWORK_JPEG_QUALITY = 90
private const val JPEG_EXTENSION = "jpg"

/** What goes into the file: bigger than the 512 px display cache, small enough not to bloat it. */
private const val MAX_EMBEDDED_ARTWORK_SIZE = 1000

data class TrackMetadata(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val duration: Long? = null,
    val bitrate: Int? = null,
    val mimeType: String? = null,
    val embeddedArtwork: ByteArray? = null,
    /** Set by a confident MusicBrainz match or an option the user picked; see [musicBrainzLookup]. */
    val musicBrainz: MusicBrainzIds? = null,
)

/** What [TagEditorService.currentTags] found: every field filled, the file's own read and its version, if any. */
data class CurrentTags(val fields: TrackMetadataUpdate, val file: TrackMetadata?, val version: FileVersion? = null)

data class TrackMetadataUpdate(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    /** Removes the year; a null [year] alone leaves it, since a number has no blank to clear with. */
    val clearYear: Boolean = false,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** Only the tags to change; a blank value removes the tag. */
    val extended: Map<ExtendedTag, String> = emptyMap(),
    /** Ids to write; a null id leaves the file's own. */
    val musicBrainz: MusicBrainzIds? = null,
)

sealed class TagEditResult {
    data object Success : TagEditResult()
    data class Error(val failure: TagEditFailure) : TagEditResult()

    /** Android 11+ only: the file is written once the user agrees to it; save again then. */
    data class NeedsConsent(val uri: Uri) : TagEditResult()
}

/** [CHANGED]: the track's file moved too often, was removed, or is no longer the version the editor read. */
enum class TagEditFailure { INVALID_IMAGE, NOT_INDEXED, FILE_NOT_WRITTEN, LIBRARY_NOT_UPDATED, CHANGED }

sealed interface BatchTagEditResult {
    data class Applied(val succeeded: Int, val total: Int) : BatchTagEditResult

    /** The files of the selection that need the user's consent first, on Android 11+ only. */
    data class NeedsConsent(val uris: List<Uri>) : BatchTagEditResult
}

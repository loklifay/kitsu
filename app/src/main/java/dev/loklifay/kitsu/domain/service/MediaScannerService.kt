package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.AlbumIdentity
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.CueRowState
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.ScanFingerprint
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackKey
import dev.loklifay.kitsu.data.local.dao.TrackSilenceDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import dev.loklifay.kitsu.data.scanner.FileSystemScanner
import dev.loklifay.kitsu.data.scanner.FolderScan
import dev.loklifay.kitsu.data.scanner.MediaStoreScanner
import dev.loklifay.kitsu.data.scanner.ScanRequest
import dev.loklifay.kitsu.data.scanner.ScannedTrackData
import dev.loklifay.kitsu.data.scanner.cue.CueBinding
import dev.loklifay.kitsu.data.scanner.cue.CueSheetIndex
import dev.loklifay.kitsu.data.scanner.cue.CueSplitter
import dev.loklifay.kitsu.data.scanner.cue.cuts
import dev.loklifay.kitsu.data.scanner.cue.readEmbeddedCueSheet
import dev.loklifay.kitsu.data.scanner.isNewerFileDate
import dev.loklifay.kitsu.data.scanner.rereadFileDate
import dev.loklifay.kitsu.data.scanner.withHiddenTags
import dev.loklifay.kitsu.data.scanner.withVerifiedAlbum
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.ScanProgress
import dev.loklifay.kitsu.domain.model.ScanResult
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.KitsuLog
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

@Singleton
class MediaScannerService @Inject constructor(
    private val mediaStoreScanner: MediaStoreScanner,
    private val fileSystemScanner: FileSystemScanner,
    private val artworkCacheService: ArtworkCacheService,
    private val trackDao: TrackDao,
    private val trackSilenceDao: TrackSilenceDao,
    private val albumDao: AlbumDao,
    private val folderDao: FolderDao,
    private val graphWriter: LibraryGraphWriter,
    private val playlistRepository: PlaylistRepository,
    private val albumTagProbe: AlbumTagProbe,
    private val cueSplitter: CueSplitter,
    private val transactions: TransactionRunner,
    private val fileMutations: FileMutations,
) {

    private val _scanProgress = MutableStateFlow<ScanProgress>(ScanProgress.Idle)
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    /** The running full or quick scan; a single-file add has none and cannot be cancelled. */
    @Volatile
    private var activeScan: ScanToken? = null

    // Like quickRescan, but rethrows the failure.
    @Suppress("TooGenericExceptionCaught")
    suspend fun scanLibrary(request: ScanRequest = ScanRequest()): ScanResult = withContext(Dispatchers.IO) {
        val customFolderPaths = request.customFolderPaths
        val minDurationMs = request.minDurationMs
        val allowedExtensions = request.allowedExtensions
        val scanMediaStore = request.scanMediaStore
        val forceUpdateMetadata = request.forceUpdateMetadata
        val foldersAsAlbums = request.foldersAsAlbums
        val startTime = System.currentTimeMillis()
        val token = ScanToken().also { activeScan = it }

        try {
            _scanProgress.value = ScanProgress.Preparing("Estimating library size...")

            val mediaStoreEstimate = if (scanMediaStore) mediaStoreScanner.estimateTotalCount(minDurationMs) else 0
            val fsEstimate = if (customFolderPaths.isNotEmpty()) {
                fileSystemScanner.estimateFileCount(customFolderPaths, allowedExtensions, request.scope, stopOf(token))
            } else {
                0
            }
            val totalEstimate = mediaStoreEstimate + fsEstimate

            _scanProgress.value = ScanProgress.Preparing("Found ~$totalEstimate audio files")
            if (token.cancelled) return@withContext ScanResult()

            // Taken before any file is read: a row edited after this is newer than what the scan reads.
            val fingerprints = trackDao.getScanFingerprints().associateBy { it.key }
            val mediaStoreTracks = if (scanMediaStore) {
                _scanProgress.value = ScanProgress.Scanning(0, totalEstimate, "Scanning MediaStore...")
                mediaStoreScanner.scan(scope = request.scope, allowedExtensions = allowedExtensions)
            } else {
                emptyList()
            }
            if (token.cancelled) return@withContext ScanResult()

            val existingPaths = mediaStoreTracks.map { it.filePath }.toSet()
            val folderScan = if (customFolderPaths.isNotEmpty()) {
                _scanProgress.value = ScanProgress.Scanning(
                    mediaStoreTracks.size,
                    totalEstimate,
                    "Scanning custom folders...",
                )
                scanCustomFolders(request, existingPaths, fingerprints, stopOf(token))
            } else {
                FolderScan(tracks = emptyList(), unchangedPaths = emptyList())
            }
            if (token.cancelled) return@withContext ScanResult()

            val read = libraryTracksOf(mergeAndDeduplicate(mediaStoreTracks, folderScan.tracks), request)

            val result = persistToDatabase(read, fingerprints, token, forceUpdateMetadata, foldersAsAlbums)
            retryArtworkOfUnopened(folderScan.unchangedPaths.mapNotNull { fingerprints[TrackKey(it, 0)] }, token)

            val tracksRemoved = pruneLibrary(request).removed + result.tracksRemoved

            // Smart playlists' stored rows are what Android Auto, the track counts and the queue read.
            playlistRepository.refreshAllSmartPlaylists()

            val durationMs = System.currentTimeMillis() - startTime
            val finalResult = result.copy(tracksRemoved = tracksRemoved, durationMs = durationMs)

            _scanProgress.value = ScanProgress.Completed(finalResult)
            finalResult
        } catch (e: CancellationException) {
            // Must not reach the generic catch below, which reports an error.
            _scanProgress.value = ScanProgress.Idle
            throw e
        } catch (e: Exception) {
            KitsuLog.e(TAG, "Scan failed", e, category = ErrorCategory.SCANNER)
            _scanProgress.value = ScanProgress.Error(e.message ?: "Unknown scan error", e)
            throw e
        }
    }

    /**
     * A forced scan opens every file; any other skips files unchanged since the library read them.
     * A cue image is always opened: its sheet may have changed while the image did not.
     */
    private fun scanCustomFolders(
        request: ScanRequest,
        existingPaths: Set<String>,
        fingerprints: Map<TrackKey, ScanFingerprint>,
        stop: () -> Boolean,
    ): FolderScan = fileSystemScanner.scan(
        stop = stop,
        folderPaths = request.customFolderPaths,
        scope = request.scope,
        allowedExtensions = request.allowedExtensions,
        existingPaths = existingPaths,
        storedModifiedAt = if (request.forceUpdateMetadata) {
            emptyMap()
        } else {
            fingerprints.values.groupBy { it.filePath }
                .filterValues { rows -> rows.all { it.cueTrack == 0 } }
                .mapValues { (_, rows) -> rows.first().dateModified }
        },
    )

    /**
     * Duration filters apply per cut track, so scan and prune agree row by row. A file read with a known length
     * counts as read even when no track of it passes: its rows are reconciled to none.
     */
    private fun libraryTracksOf(scanned: List<ScannedTrackData>, request: ScanRequest): LibraryRead {
        val tagged = scanned.map(ScannedTrackData::withHiddenTags)
        val admitted = (if (request.readCueSheets) cueSplitter.split(tagged) else tagged).filter { track ->
            track.duration >= request.minDurationMs &&
                (request.maxDurationMs <= 0 || track.duration <= request.maxDurationMs)
        }
        // A zero length says nothing about the file, so its rows are not reconciled against it.
        val measured = scanned.filter { it.duration > 0 }
        return LibraryRead(admitted, (measured + admitted).mapTo(HashSet()) { it.filePath })
    }

    fun cancelScan() {
        activeScan?.cancelled = true
        _scanProgress.value = ScanProgress.Idle
    }

    /**
     * Adds what the library lacks and drops dead rows; known files are not re-read, except a cue image
     * whose sheet changed beside it ([refreshCueSheets]).
     */
    // A scan touches the file system and MediaStore; every failure ends as a Scan error state.
    @Suppress("TooGenericExceptionCaught")
    suspend fun quickRescan(request: ScanRequest = ScanRequest()): ScanResult = withContext(Dispatchers.IO) {
        val allowedExtensions = request.allowedExtensions
        val startTime = System.currentTimeMillis()
        val token = ScanToken().also { activeScan = it }

        try {
            _scanProgress.value = ScanProgress.Preparing("Quick rescan...")

            val currentTracks = if (request.scanMediaStore) {
                mediaStoreScanner.scan(scope = request.scope, allowedExtensions = allowedExtensions)
            } else {
                emptyList()
            }
            if (token.cancelled) return@withContext ScanResult()

            // Paths held before the prune: MediaStore lags behind a deletion and would re-add a dropped row.
            val prune = pruneLibrary(request)
            val tracksRemoved = prune.removed
            val fromMediaStore = currentTracks.filter { it.filePath !in prune.knownPaths }
            val fromFolders = if (request.customFolderPaths.isNotEmpty()) {
                scanCustomFolders(
                    request,
                    prune.knownPaths + fromMediaStore.map { it.filePath },
                    emptyMap(),
                    stopOf(token),
                ).tracks
            } else {
                emptyList()
            }
            if (token.cancelled) return@withContext ScanResult()
            val read = libraryTracksOf(mergeAndDeduplicate(fromMediaStore, fromFolders), request)

            val result = if (read.tracks.isNotEmpty()) {
                persistToDatabase(
                    read,
                    loadFingerprints(read.tracks.map { it.filePath }),
                    token,
                    foldersAsAlbums = request.foldersAsAlbums,
                )
            } else {
                ScanResult()
            }
            val resplit = refreshCueSheets(request)
            if (resplit > 0) KitsuLog.i(TAG, "Images read again for a changed cue sheet: $resplit")

            // Smart playlists' stored rows are what Android Auto, the track counts and the queue read.
            playlistRepository.refreshAllSmartPlaylists()

            val durationMs = System.currentTimeMillis() - startTime
            val finalResult = result.copy(tracksRemoved = tracksRemoved + result.tracksRemoved, durationMs = durationMs)

            _scanProgress.value = ScanProgress.Completed(finalResult)
            finalResult
        } catch (e: CancellationException) {
            _scanProgress.value = ScanProgress.Idle
            throw e
        } catch (e: Exception) {
            KitsuLog.e(TAG, "Quick rescan failed", e, category = ErrorCategory.SCANNER)
            _scanProgress.value = ScanProgress.Error(e.message ?: "Rescan error", e)
            throw e
        }
    }

    /** The walk is handed MediaStore's paths and skips them unopened, so a file comes from one source. */
    private fun mergeAndDeduplicate(
        mediaStoreTracks: List<ScannedTrackData>,
        fsTracks: List<ScannedTrackData>,
    ): List<ScannedTrackData> = (mediaStoreTracks + fsTracks).distinctBy { it.filePath }

    /**
     * Adds one file (a Wi-Fi upload, a trim) unless the scope would prune it; rows the filters no longer admit go.
     * Reports no progress and ignores [cancelScan]: a full scan may be running beside it.
     */
    suspend fun scanSingleFile(filePath: String, request: ScanRequest): Boolean {
        val fingerprints = loadFingerprints(listOf(File(filePath).absolutePath))
        val data = fileSystemScanner.scanSingleFile(filePath, request) ?: return false
        val read = libraryTracksOf(listOf(data), request)
        if (read.tracks.isEmpty() && fingerprints.isEmpty()) return false
        persistToDatabase(
            read,
            fingerprints,
            token = null,
            forceUpdateMetadata = request.forceUpdateMetadata,
            foldersAsAlbums = request.foldersAsAlbums,
        )
        return read.tracks.isNotEmpty()
    }

    /**
     * Rereads every image whose sheet no longer matches its rows (added, edited, renamed or gone).
     * The image itself is unchanged, so no other check notices. Returns how many were read.
     */
    suspend fun refreshCueSheets(request: ScanRequest): Int = withContext(Dispatchers.IO) {
        if (!request.readCueSheets) return@withContext 0
        val sheetPaths = mediaStoreScanner.cueSheetPaths() + trackDao.getCueSheetFiles()
        val folders = sheetPaths.mapNotNullTo(HashSet()) { File(it).parent }.toList()
        if (folders.isEmpty()) return@withContext 0
        val sheets = CueSheetIndex()
        val read = folders.chunked(QUERY_CHUNK_SIZE)
            .flatMap { trackDao.getCueStatesIn(it) }
            .groupBy { it.filePath }
            .filter { (path, rows) -> File(path).isFile && rows.disagreeWith(sheets.bindingFor(path)) }
            .keys
            .count { scanSingleFile(it, request) }
        // A re-cut image can leave its old album and artists without a track.
        if (read > 0) graphWriter.onTracksRemoved()
        read
    }

    /** An image a sheet does not fit stays whole without being read again on every check. */
    private fun List<CueRowState>.disagreeWith(binding: CueBinding?): Boolean {
        val cutBy = firstOrNull { it.cueTrack > 0 }?.cueSheet
        return when {
            binding == null -> cutBy != null
            cutBy == null -> binding.cuts(first().duration)
            else -> cutBy != binding.sheetPath || isNewerFileDate(binding.sheetModified, maxOf { it.dateModified })
        }
    }

    /** Returns how many images were reread. */
    suspend fun scanCueSheet(sheetPath: String, request: ScanRequest): Int = withContext(Dispatchers.IO) {
        val sheet = File(sheetPath)
        val folder = sheet.parentFile ?: return@withContext 0
        if (!request.readCueSheets) return@withContext 0
        val sheets = CueSheetIndex()
        folder.listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() in request.allowedExtensions }
            .filter { sheets.bindingFor(it.path)?.sheetPath == sheet.path }
            .count { scanSingleFile(it.absolutePath, request) }
    }

    /**
     * Cuts whole FLAC files that carry an embedded cue sheet; a folder scan does not reopen unchanged files.
     * Returns how many were read.
     */
    suspend fun splitEmbeddedCueImages(request: ScanRequest): Int = withContext(Dispatchers.IO) {
        if (!request.readCueSheets) return@withContext 0
        trackDao.getWholeFilePaths()
            .filter { it.endsWith(FLAC_SUFFIX, ignoreCase = true) && readEmbeddedCueSheet(File(it)) != null }
            .count { scanSingleFile(it, request) }
    }

    // One unreadable file must not abort the whole scan.
    @Suppress("TooGenericExceptionCaught")
    private suspend fun persistToDatabase(
        read: LibraryRead,
        fingerprints: Map<TrackKey, ScanFingerprint>,
        token: ScanToken?,
        forceUpdateMetadata: Boolean = false,
        foldersAsAlbums: Boolean = false,
    ): ScanResult {
        val tracks = read.tracks
        var tracksAdded = 0
        var tracksUpdated = 0

        val folderIdCache = mutableMapOf<String, Long>()
        val albumIdCache = mutableMapOf<String, Long>()
        // Albums rewritten tracks may have left, so their counts are refreshed along with the new ones.
        val previousAlbumIds = mutableSetOf<Long>()
        val artistIdCache = mutableMapOf<String, Long>()
        // The artists each pending new row credits, in the order of the rows, linked once their ids are known.
        val pendingInsertArtists = mutableListOf<List<Long>>()

        // Albums whose cover this run has already written, so a 40-track album costs one UPDATE.
        val albumsWithArtwork = mutableSetOf<Long>()
        // The cover of each file read so far: a cue image is one file but many tracks.
        val coversByPath = mutableMapOf<String, String?>()

        val pendingInserts = mutableListOf<TrackEntity>()
        val pendingUpdates = mutableListOf<PendingUpdate>()
        // Files whose silence boundaries were found in the audio they held before they changed on disk.
        val staleSilence = mutableListOf<String>()

        suspend fun flushPending() {
            if (pendingInserts.isNotEmpty()) {
                // -1: another writer (a Wi-Fi upload) claimed this path since the snapshot; its row is fresher.
                val ids = trackDao.insertAll(pendingInserts)
                tracksAdded += ids.count { it != -1L }
                graphWriter.linkArtists(
                    ids.zip(pendingInsertArtists).filter { (id, _) -> id != -1L }.toMap(),
                )
                pendingInserts.clear()
                pendingInsertArtists.clear()
            }
            if (pendingUpdates.isNotEmpty()) {
                tracksUpdated += writeUpdates(pendingUpdates, previousAlbumIds)
                pendingUpdates.clear()
            }
            if (staleSilence.isNotEmpty()) {
                trackSilenceDao.deleteByFilePaths(staleSilence.toList())
                staleSilence.clear()
            }
        }

        suspend fun write(
            trackData: ScannedTrackData,
            existing: ScanFingerprint?,
            folderId: Long?,
            artistIds: List<Long>,
        ) {
            val verified = trackData.withVerifiedAlbum(albumTagProbe)
            val albumId = verified.toAlbumIdentity()?.let {
                graphWriter.getOrCreateAlbum(it, foldersAsAlbums, albumIdCache)
            }
            val artworkUri = cacheArtwork(verified.filePath, albumId, albumsWithArtwork, coversByPath)
            if (existing == null) {
                pendingInserts += newTrack(verified, albumId, folderId, artworkUri)
                pendingInsertArtists += artistIds
            } else {
                pendingUpdates += PendingUpdate(existing, verified, albumId, folderId, artworkUri, artistIds)
            }
        }

        var finished = true
        for ((index, trackData) in tracks.withIndex()) {
            if (token != null) {
                if (token.cancelled) {
                    finished = false
                    break
                }
                _scanProgress.value = ScanProgress.Scanning(
                    scannedCount = index,
                    totalEstimate = tracks.size,
                    currentFile = trackData.fileName,
                )
            }

            try {
                val folderId = graphWriter.getOrCreateFolder(trackData.folderPath, folderIdCache)

                val artistIds = graphWriter.getOrCreateArtists(trackData.artist, artistIdCache)

                if (folderId != null) folderIdCache[trackData.folderPath] = folderId

                // An unchanged track is never opened: its album is already on the row.
                val fingerprint = fingerprints[TrackKey(trackData.filePath, trackData.cueTrack)]

                val fileChanged = fingerprint != null &&
                    isNewerFileDate(trackData.dateModified, fingerprint.dateModified)
                if (fileChanged) staleSilence += trackData.filePath
                if (fingerprint == null || forceUpdateMetadata || fileChanged) {
                    write(trackData, fingerprint, folderId, artistIds)
                } else if (fingerprint.artworkMissing) {
                    retryArtwork(trackData.filePath, fingerprint.albumId, albumsWithArtwork)
                }

                if (pendingInserts.size >= WRITE_CHUNK_SIZE || pendingUpdates.size >= WRITE_CHUNK_SIZE) {
                    flushPending()
                }
            } catch (e: CancellationException) {
                // Must not reach the per-track catch below, which would log it and continue with the next track.
                throw e
            } catch (e: Exception) {
                KitsuLog.w(TAG, "Failed to process track: ${trackData.filePath}", e, category = ErrorCategory.SCANNER)
            }
        }

        // Cancelling stops the walk, not the write: what was already read belongs in the library.
        flushPending()
        // Only a finished run has seen every track each file now makes.
        val superseded = if (finished) dropSupersededRows(read, fingerprints) else 0

        graphWriter.refreshCounts(albumIdCache.values + previousAlbumIds, artistIdCache.values, folderIdCache.values)
        if (superseded > 0) graphWriter.onTracksRemoved()

        return ScanResult(
            tracksAdded = tracksAdded,
            tracksUpdated = tracksUpdated,
            tracksRemoved = superseded,
        )
    }

    /**
     * Rows of the files just read that those files no longer make: the whole image once a sheet cuts
     * it, the sheet's tracks once it is gone, a track the sheet dropped, a file the filters now refuse.
     */
    private suspend fun dropSupersededRows(read: LibraryRead, fingerprints: Map<TrackKey, ScanFingerprint>): Int {
        val made = read.tracks.mapTo(HashSet()) { TrackKey(it.filePath, it.cueTrack) }
        val superseded = fingerprints.values.filter { it.filePath in read.paths && it.key !in made }.map { it.id }
        superseded.chunked(DELETE_CHUNK_SIZE).forEach { trackDao.deleteByIds(it) }
        return superseded.size
    }

    /** Per-file lookups for a handful of files, one table projection otherwise. */
    private suspend fun loadFingerprints(filePaths: List<String>): Map<TrackKey, ScanFingerprint> {
        val paths = filePaths.distinct()
        if (paths.size > SINGLE_LOOKUP_LIMIT) return trackDao.getScanFingerprints().associateBy { it.key }
        return paths.flatMap { trackDao.getAllByFilePath(it) }
            .map {
                ScanFingerprint(
                    filePath = it.filePath,
                    dateModified = it.dateModified,
                    artworkMissing = it.artworkUri.isNullOrEmpty(),
                    albumId = it.albumId,
                    id = it.id,
                    cueTrack = it.cueTrack,
                )
            }
            .associateBy { it.key }
    }

    /**
     * Extracts the embedded cover and lifts it onto the album, at most once per album per run and, given
     * [coversByPath], once per file, which a cue image shares between its tracks.
     */
    private suspend fun cacheArtwork(
        filePath: String,
        albumId: Long?,
        albumsWithArtwork: MutableSet<Long>,
        coversByPath: MutableMap<String, String?> = mutableMapOf(),
    ): String? {
        val artworkUri = coversByPath.getOrPut(filePath) { artworkCacheService.extractAndCache(filePath) }
            ?: return null
        if (albumId != null && albumsWithArtwork.add(albumId)) {
            albumDao.updateArtworkIfMissing(albumId, artworkUri)
        }
        return artworkUri
    }

    /** A coverless row may date from a scan while covers were not being stored, so a full scan retries it. */
    private suspend fun retryArtwork(filePath: String, albumId: Long?, albumsWithArtwork: MutableSet<Long>) {
        val artworkUri = cacheArtwork(filePath, albumId, albumsWithArtwork) ?: return
        trackDao.updateArtworkUriByPath(filePath, artworkUri)
    }

    /**
     * The same check for files the folder walk left unopened as unchanged:
     * the album is already on the row, so no tags are read.
     */
    private suspend fun retryArtworkOfUnopened(unchanged: List<ScanFingerprint>, token: ScanToken) {
        val albumsWithArtwork = mutableSetOf<Long>()
        for (fingerprint in unchanged) {
            if (token.cancelled) break
            if (fingerprint.artworkMissing) retryArtwork(fingerprint.filePath, fingerprint.albumId, albumsWithArtwork)
        }
    }

    private fun newTrack(data: ScannedTrackData, albumId: Long?, folderId: Long?, artworkUri: String?): TrackEntity =
        TrackEntity(
            title = data.title,
            artist = data.artist,
            albumArtist = data.albumArtist,
            album = data.album,
            albumId = albumId,
            genre = data.genre,
            year = data.year,
            trackNumber = data.trackNumber,
            discNumber = data.discNumber,
            composer = data.composer,
            duration = data.duration,
            filePath = data.filePath,
            fileName = data.fileName,
            fileSize = data.fileSize,
            mimeType = data.mimeType,
            bitrate = data.bitrate,
            sampleRate = data.sampleRate,
            bitsPerSample = data.bitsPerSample,
            artworkUri = artworkUri,
            folderId = folderId,
            dateAdded = System.currentTimeMillis(),
            dateModified = data.dateModified,
            cueTrack = data.cueTrack,
            cueStartUs = data.cue?.startUs ?: 0,
            cueEndUs = data.cue?.endUs,
            cueSheet = data.cue?.sheetPath,
        )

    /**
     * Puts the rescanned tags onto each row as it is now, so a flag set during the scan stays. A row that
     * moved, was rewritten or went away since the scan began is left to the next scan.
     */
    private suspend fun writeUpdates(pending: List<PendingUpdate>, previousAlbumIds: MutableSet<Long>): Int =
        transactions.inTransaction {
            val current = trackDao.getTracksByIds(pending.map { it.id }).associateBy { it.id }
            val applied = pending.mapNotNull { update ->
                current[update.id]
                    ?.takeIf { it.filePath == update.data.filePath && it.cueTrack == update.data.cueTrack }
                    ?.takeIf { it.dateModified == update.expectedDateModified }
                    ?.let { row -> update to row }
            }
            if (applied.isEmpty()) return@inTransaction 0
            applied.forEach { (_, row) -> row.albumId?.let(previousAlbumIds::add) }
            trackDao.updateAll(
                applied.map { (update, row) ->
                    updatedTrack(row, update.data, update.albumId, update.folderId, update.artworkUri)
                },
            )
            graphWriter.linkArtists(applied.associate { (update, _) -> update.id to update.artistIds })
            applied.size
        }

    /** The rescanned tags over the existing row, which keeps its play count and resume point. */
    private fun updatedTrack(
        existing: TrackEntity,
        data: ScannedTrackData,
        albumId: Long?,
        folderId: Long?,
        artworkUri: String?,
    ): TrackEntity = existing.copy(
        title = data.title,
        artist = data.artist,
        albumArtist = data.albumArtist,
        album = data.album,
        albumId = albumId,
        genre = data.genre ?: existing.genre,
        year = data.year ?: existing.year,
        trackNumber = data.trackNumber ?: existing.trackNumber,
        discNumber = data.discNumber ?: existing.discNumber,
        composer = data.composer ?: existing.composer,
        duration = data.duration,
        fileSize = data.fileSize,
        mimeType = data.mimeType ?: existing.mimeType,
        bitrate = data.bitrate ?: existing.bitrate,
        sampleRate = data.sampleRate ?: existing.sampleRate,
        bitsPerSample = data.bitsPerSample ?: existing.bitsPerSample,
        artworkUri = artworkUri ?: existing.artworkUri,
        folderId = folderId ?: existing.folderId,
        dateModified = rereadFileDate(data.dateModified, existing.dateModified),
        cueStartUs = data.cue?.startUs ?: 0,
        cueEndUs = data.cue?.endUs,
        cueSheet = data.cue?.sheetPath,
        // Read again from the file in the background, even when its modification time did not move.
        extendedTagsModified = null,
    )

    /**
     * Drops rows out of scope, missing on disk, or outside the duration filters, never "not in MediaStore":
     * it lags uploads and drops unmounted volumes, and CASCADE would take their playlist entries and history.
     */
    private suspend fun pruneLibrary(request: ScanRequest): PruneResult {
        val knownPaths = trackDao.getAllFilePaths().toSet()

        // A library holds far more files than folders, so each folder is checked on disk once.
        val folderExists = mutableMapOf<String, Boolean>()
        val (outOfScope, inScope) = knownPaths.partition { !request.scope.admitsFile(it) }
        val missing = inScope.filter { fileIsMissing(it, folderExists) }
        val dropped = outOfScope.chunked(DELETE_CHUNK_SIZE).sumOf { trackDao.deleteByFilePaths(it) } +
            deleteMissing(missing)
        val outsideFilters = trackDao.getIdsOutsideDurationRange(request.minDurationMs, request.maxDurationMs)
        val filteredOut = outsideFilters.chunked(DELETE_CHUNK_SIZE).sumOf { trackDao.deleteByIds(it) }
        val removed = dropped + filteredOut

        graphWriter.addFolderAncestors()
        syncFolderScope(request)
        if (removed > 0) graphWriter.onTracksRemoved() else albumDao.deleteOrphans()
        artworkCacheService.deleteUnreferenced()
        return PruneResult(removed = removed, knownPaths = knownPaths)
    }

    /**
     * A move holds both paths from the rename to the row update, so a file is confirmed gone under its hold, and a row
     * that followed its file meanwhile no longer matches the path.
     */
    private suspend fun deleteMissing(paths: List<String>): Int = paths.chunked(HELD_CHUNK_SIZE).sumOf { chunk ->
        fileMutations.ofAll(chunk.map(::File)) {
            val gone = chunk.filter { fileIsMissing(it, mutableMapOf()) }
            if (gone.isEmpty()) 0 else trackDao.deleteByFilePaths(gone)
        }
    }

    /** Only when the parent exists: a missing folder or volume (an unmounted SD card) is usually transient. */
    private fun fileIsMissing(filePath: String, folderExists: MutableMap<String, Boolean>): Boolean {
        val file = File(filePath)
        if (file.exists()) return false
        val parent = file.parentFile ?: return false
        return folderExists.getOrPut(parent.path) { parent.exists() }
    }

    /**
     * `is_excluded` marks a folder row outside the library's scope (excluded, hidden, or outside the
     * scanned folders), so the folder lists drop it; it follows the settings both ways.
     */
    private suspend fun syncFolderScope(request: ScanRequest) {
        for (folder in folderDao.getAllOnce()) {
            val outside = !request.scope.admitsFolder(folder.path)
            if (folder.isExcluded != outside) folderDao.setExcluded(folder.id, outside)
        }
    }

    /** [expectedDateModified] is the row's date before the file was read; an edit since then moved it. */
    private class PendingUpdate(
        existing: ScanFingerprint,
        val data: ScannedTrackData,
        val albumId: Long?,
        val folderId: Long?,
        val artworkUri: String?,
        val artistIds: List<Long>,
    ) {
        val id = existing.id
        val expectedDateModified = existing.dateModified
    }

    /** What a run admits, and every file it read whole, admitted or not. */
    private class LibraryRead(val tracks: List<ScannedTrackData>, val paths: Set<String>)

    /** What [pruneLibrary] took away, plus every path the library held before it ran. */
    private data class PruneResult(val removed: Int, val knownPaths: Set<String>)

    /** Whether the folder walk should give up: the scan was cancelled, or its coroutine was. */
    private suspend fun stopOf(token: ScanToken): () -> Boolean {
        val job = currentCoroutineContext().job
        return { token.cancelled || !job.isActive }
    }

    private class ScanToken {
        @Volatile
        var cancelled = false
    }

    internal companion object {
        private const val TAG = "MediaScannerService"
        private const val DELETE_CHUNK_SIZE = 500
        private const val QUERY_CHUNK_SIZE = 500

        /** Files held at once; thousands of nested holds would stall every other writer. */
        private const val HELD_CHUNK_SIZE = 32

        /**
         * Tracks written per transaction; limits commits and FTS trigger passes while the library fills visibly.
         */
        private const val WRITE_CHUNK_SIZE = 200

        /** Up to this many files a scan reads its own rows rather than the whole path index. */
        private const val SINGLE_LOOKUP_LIMIT = 8

        private const val FLAC_SUFFIX = ".flac"

        private val ScannedTrackData.cueTrack: Int get() = cue?.number ?: 0

        fun ScannedTrackData.toAlbumIdentity(): AlbumIdentity? = album?.let { name ->
            AlbumIdentity(
                name = name,
                artist = artist,
                albumArtist = albumArtist,
                year = year,
                artworkUri = artworkUri,
                folderPath = folderPath,
            )
        }
    }
}

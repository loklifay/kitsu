package dev.loklifay.kitsu.domain.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.TypedPreferenceKey
import dev.loklifay.kitsu.data.datastore.scannerPreferencesOf
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.playlist.ImportedEntry
import dev.loklifay.kitsu.data.playlist.MatchConfidence
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.domain.model.ErrorCategory
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.util.CappedInputStream
import dev.loklifay.kitsu.util.CappedOutputStream
import dev.loklifay.kitsu.util.KitsuLog
import dev.loklifay.kitsu.util.OutputTooLargeException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/** The `.ks` backup: a `#` header, then JSON with preferences (no secrets), playlists and [LibraryStateExport]. */
@Singleton
class SettingsExportService @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val playlistDao: PlaylistDao,
    private val trackRepository: TrackRepository,
    private val playlistRepository: PlaylistRepository,
    private val libraryStateBackup: LibraryStateBackup,
    private val transactions: TransactionRunner,
    private val playbackManager: PlaybackManager,
    private val playlistCovers: PlaylistCoverService,
    private val userLyrics: UserLyrics,
    private val operations: AppDataOperations,
    private val scopeImpact: LibraryScopeImpact,
) {
    // Not pretty-printed: the listening history runs to tens of thousands of entries.
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Runs as an [AppDataOperation.Export], so the file holds one state of the data.
     * [maxBytes] is the most an import reads.
     */
    suspend fun exportToStream(outputStream: OutputStream, maxBytes: Long = MAX_BACKUP_BYTES): ExportResult =
        operations.run(AppDataOperation.Export) { export(CappedOutputStream(outputStream, maxBytes)) }

    @OptIn(ExperimentalSerializationApi::class)
    @Suppress("TooGenericExceptionCaught") // any IO/serialisation failure is reported as "export failed"
    private suspend fun export(outputStream: OutputStream): ExportResult = withContext(Dispatchers.IO) {
        try {
            val prefs = dataStore.data.first()
            val prefsMap = mutableMapOf<String, String>()
            val prefTypes = mutableMapOf<String, String>()
            prefs.asMap().forEach { (key, value) ->
                // Secrets are not exported: the file leaves the device, and Keystore ciphertext is device-bound.
                if (PreferenceKeys.isSecret(key.name) || PreferenceKeys.isRowKeyed(key.name)) return@forEach
                prefsMap[key.name] = value.toString()
                // Type tag: a string setting reading "true" would otherwise restore as a boolean and break
                // every preference flow.
                typeTagOf(value)?.let { prefTypes[key.name] = it }
            }

            // Row ids do not survive another device or a reinstall, so entries are exported as file paths
            // with metadata for finding them when the paths moved.
            val allTracks = trackRepository.getTrackList(includeHidden = true)
            val library = allTracks.associateBy { it.id }
            val playlists = playlistDao.getAllPlaylistsList()
            val playlistExports = playlists.map { playlist ->
                val tracks = playlistDao.getAllEntries(playlist.id).mapNotNull { entry ->
                    library[entry.trackId]?.toPlaylistTrackExport()?.copy(addedAt = entry.addedAt)
                }
                PlaylistExport(
                    name = playlist.name,
                    description = playlist.description,
                    isSmart = playlist.isSmart,
                    smartRules = playlist.smartRules,
                    tracks = tracks,
                    icon = playlist.icon,
                    pinned = playlist.isPinned,
                    sortOrder = playlist.sortOrder,
                    sortMode = playlist.sortMode,
                    // The picked photo is not in the music: a reset deletes it, and only the file can bring it back.
                    cover = playlistCovers.coverBytes(playlist.coverUri)?.let(Base64.getEncoder()::encodeToString),
                )
            }

            val export = SettingsExport(
                version = EXPORT_VERSION,
                appId = APP_ID,
                preferences = prefsMap,
                playlists = playlistExports,
                exportTimestamp = System.currentTimeMillis(),
                preferenceTypes = prefTypes,
                libraryState = libraryStateBackup.collect(allTracks),
            )

            val header = "# Kitsu Settings Export v$EXPORT_VERSION\n"
            outputStream.write(header.toByteArray())
            // Encoded straight into the stream so the history is not also held as text and as bytes.
            json.encodeToStream(SettingsExport.serializer(), export, outputStream)
            outputStream.flush()
            ExportResult.WRITTEN
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutputTooLargeException) {
            KitsuLog.w(TAG, "Settings export refused", e, category = ErrorCategory.FILE_SYSTEM)
            ExportResult.TOO_LARGE
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Settings export failed", e, category = ErrorCategory.FILE_SYSTEM)
            ExportResult.FAILED
        }
    }

    /**
     * Reads and checks everything first, then writes the library in one transaction and the settings after it.
     * Runs as an [AppDataOperation.Import], so no reset falls between the two.
     */
    suspend fun importFromStream(inputStream: InputStream, maxBytes: Long = MAX_BACKUP_BYTES): ImportResult =
        operations.run(AppDataOperation.Import) { import(CappedInputStream(inputStream, maxBytes)) }

    @Suppress("TooGenericExceptionCaught") // a malformed backup must surface as an error, not a crash
    private suspend fun import(inputStream: InputStream): ImportResult = withContext(Dispatchers.IO) {
        try {
            val export = readExport(inputStream)

            if (export.appId != APP_ID) {
                KitsuLog.w(TAG, "Not a Kitsu backup: appId ${export.appId}", category = ErrorCategory.DATABASE)
                return@withContext ImportResult.Error
            }
            val preferences = export.preferences.mapNotNull { (name, value) ->
                restoredPreference(name, value, export.preferenceTypes[name])
            }

            val needsMatcher =
                export.libraryState.tracks.isNotEmpty() || export.playlists.any { it.tracks.isNotEmpty() }
            // Hidden tracks included: their state and playlist places come back with them.
            val library = if (needsMatcher) trackRepository.getTrackList(includeHidden = true) else emptyList()
            val matcher = TrackMatcher(library)
            val (restored, state) = transactions.inTransaction {
                restorePlaylists(export.playlists, matcher) to libraryStateBackup.restore(export.libraryState, matcher)
            }
            // Cover files are written after the transaction, not inside it.
            val coversFailed = restored.covers.count { (playlistId, cover) -> !restoreCover(playlistId, cover) }
            userLyrics.announce(state.lyricsTrackIds)
            val applied = storeSettings(preferences, state)
            if (restored.smart > 0) refreshSmartPlaylists()
            state.activeQueueId?.let { withContext(Dispatchers.Main) { playbackManager.queue.switchQueue(it) } }

            ImportResult.Success(
                prefsRestored = applied.orEmpty().size,
                settingsFailed = applied == null,
                scanScopeKept = applied != null && applied.size < preferences.size,
                playlistsRestored = restored.playlists,
                tracksRestored = restored.tracks,
                tracksMissing = restored.missing + state.missing,
                libraryState = state,
                coversFailed = coversFailed,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Settings import failed", e, category = ErrorCategory.DATABASE)
            ImportResult.Error
        }
    }

    /** Returns what was stored: [preferences], with or without the library's scope; null when the write failed. */
    private suspend fun storeSettings(
        preferences: List<RestoredPreference<*>>,
        state: LibraryStateRestoreCounts,
    ): List<RestoredPreference<*>>? {
        val scope = preferences.filter { PreferenceKeys.isLibraryScope(it.key.key.name) }
        var applied = preferences
        return try {
            dataStore.updateData { prefs ->
                // Checked inside the edit, as a folder rename writes its new path here.
                applied = if (losesTracks(prefs, scope)) preferences - scope.toSet() else preferences
                prefs.toMutablePreferences().apply {
                    applied.forEach { it.writeTo(this) }
                    withTrackParameters(state.trackParameters)
                }
            }
            applied
        } catch (e: IOException) {
            KitsuLog.w(TAG, "Settings not stored after the library was imported", e, ErrorCategory.DATABASE)
            null
        }
    }

    /** Whether the next scan would delete any track of this library with [scope] stored. */
    private suspend fun losesTracks(prefs: Preferences, scope: List<RestoredPreference<*>>): Boolean {
        val current = scannerPreferencesOf(prefs)
        val next = scannerPreferencesOf(prefs.toMutablePreferences().apply { scope.forEach { it.writeTo(this) } })
        if (next == current) return false
        return !next.toScanRequest().admitsSomeLength || scopeImpact.leaving(current, next).isNotEmpty()
    }

    /** The `#` header line, then the JSON, decoded as a stream. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun readExport(inputStream: InputStream): SettingsExport {
        val input = inputStream.buffered()
        input.mark(1)
        if (input.read() == HEADER_MARK) {
            while (true) {
                val next = input.read()
                if (next == -1 || next == LINE_FEED) break
            }
        } else {
            input.reset()
        }
        return json.decodeFromStream(SettingsExport.serializer(), input)
    }

    /** Derived rows: a refresh that fails is redone by the next scan, and the import itself went through. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun refreshSmartPlaylists() {
        try {
            playlistRepository.refreshAllSmartPlaylists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            KitsuLog.w(TAG, "Smart playlists not refreshed after the import", e, category = ErrorCategory.DATABASE)
        }
    }

    /** Recreates missing playlists through the playlist-file matcher; only certain matches are accepted. */
    private suspend fun restorePlaylists(playlists: List<PlaylistExport>, matcher: TrackMatcher): RestoreCounts {
        var playlistsRestored = 0
        var smartRestored = 0
        var tracksRestored = 0
        var tracksMissing = 0
        val (known, missing) = playlists.partition { playlistDao.getByName(it.name) != null }
        val covers = missingCovers(known).toMutableList()
        val now = System.currentTimeMillis()
        for (playlist in missing) {
            val playlistId = playlistDao.insert(
                PlaylistEntity(
                    name = playlist.name,
                    description = playlist.description,
                    isSmart = playlist.isSmart,
                    smartRules = playlist.smartRules,
                    icon = playlist.icon,
                    isPinned = playlist.pinned,
                    sortOrder = playlist.sortOrder,
                    sortMode = playlist.sortMode,
                ),
            )
            playlist.cover?.let { covers += playlistId to it }
            playlistsRestored++
            if (playlist.isSmart) smartRestored++

            val found = playlist.tracks.mapNotNull { exported ->
                matcher.match(exported.toImportedEntry())
                    .takeIf { it.confidence == MatchConfidence.HIGH }
                    ?.track?.let { it.id to (exported.addedAt ?: now) }
            }
            tracksRestored += found.size
            tracksMissing += playlist.tracks.size - found.size

            if (found.isNotEmpty()) {
                playlistDao.addTracksToPlaylist(
                    found.mapIndexed { position, (trackId, addedAt) ->
                        PlaylistTrackEntity(
                            playlistId = playlistId,
                            trackId = trackId,
                            position = position,
                            addedAt = addedAt,
                        )
                    },
                )
                playlistDao.refreshCounts(playlistId)
            }
        }
        return RestoreCounts(playlistsRestored, tracksRestored, tracksMissing, smartRestored, covers)
    }

    /** Covers of [known] playlists that have none here. Names shared by several playlists are skipped as ambiguous. */
    private suspend fun missingCovers(known: List<PlaylistExport>): List<Pair<Long, String>> {
        if (known.none { it.cover != null }) return emptyList()
        val stored = playlistDao.getAllPlaylistsList().groupBy { it.name }
        return known.groupBy { it.name }.mapNotNull { (name, exported) ->
            val cover = exported.singleOrNull()?.cover ?: return@mapNotNull null
            stored[name]?.singleOrNull()?.takeIf { it.coverUri == null }?.let { it.id to cover }
        }
    }

    /** False when the cover could not be decoded or written; the playlist keeps its generated one. */
    private suspend fun restoreCover(playlistId: Long, cover: String): Boolean {
        val bytes = try {
            Base64.getDecoder().decode(cover)
        } catch (e: IllegalArgumentException) {
            KitsuLog.w(TAG, "A playlist cover in the backup is not readable", e, category = ErrorCategory.DATABASE)
            return false
        }
        return playlistCovers.restoreCover(bytes, playlistId) != null
    }

    /**
     * [missing] is what the backup listed and the library does not have.
     * [covers] are pictures by playlist id, not yet written as files.
     */
    private data class RestoreCounts(
        val playlists: Int,
        val tracks: Int,
        val missing: Int,
        val smart: Int,
        val covers: List<Pair<Long, String>>,
    )

    /** One exported value as the key this build stores it under, or null; the key's own type wins over the file's. */
    private fun restoredPreference(name: String, value: String, typeTag: String?): RestoredPreference<*>? {
        if (PreferenceKeys.isSecret(name) || PreferenceKeys.isRowKeyed(name)) return null
        val key = PreferenceKeys.BY_NAME[name] ?: return null
        val restored = key.takeIf { typeTag == null || typeTag == tagOf(it.type) }?.let { restoredValue(it, value) }
        if (restored == null) {
            KitsuLog.w(TAG, "Skipping preference $name: '$value' as $typeTag", category = ErrorCategory.GENERAL)
        }
        return restored
    }

    private fun <T : Any> restoredValue(key: TypedPreferenceKey<T>, value: String): RestoredPreference<T>? =
        key.parse(value)?.let { RestoredPreference(key, it) }

    private class RestoredPreference<T : Any>(val key: TypedPreferenceKey<T>, val value: T) {
        fun writeTo(prefs: MutablePreferences) = key.write(prefs, value)
    }

    private fun typeTagOf(value: Any): String? = when (value) {
        is Boolean -> BOOLEAN_TAG
        is Int -> INT_TAG
        is Long -> LONG_TAG
        is Float -> FLOAT_TAG
        is String -> STRING_TAG
        else -> null
    }

    private fun tagOf(type: Class<*>): String? = when (type) {
        Boolean::class.javaObjectType -> BOOLEAN_TAG
        Int::class.javaObjectType -> INT_TAG
        Long::class.javaObjectType -> LONG_TAG
        Float::class.javaObjectType -> FLOAT_TAG
        String::class.javaObjectType -> STRING_TAG
        else -> null
    }

    companion object {
        private const val TAG = "SettingsExportService"

        /** v3 adds library state and preference types; v2 had playlist entries as paths; v1 wrote row ids. */
        private const val EXPORT_VERSION = 3
        private const val APP_ID = "dev.loklifay.kitsu"
        const val FILE_EXTENSION = "ks"
        const val MIME_TYPE = "application/octet-stream"

        private const val BOOLEAN_TAG = "b"
        private const val INT_TAG = "i"
        private const val LONG_TAG = "l"
        private const val FLOAT_TAG = "f"
        private const val STRING_TAG = "s"

        /** Far past any real library's backup, short of what the heap could hold decoded. */
        const val MAX_BACKUP_MEGABYTES = 128
        private const val MAX_BACKUP_BYTES = MAX_BACKUP_MEGABYTES * 1024L * 1024
        private const val HEADER_MARK = '#'.code
        private const val LINE_FEED = '\n'.code
    }
}

@Serializable
data class SettingsExport(
    val version: Int,
    val appId: String,
    val preferences: Map<String, String>,
    val playlists: List<PlaylistExport>,
    val exportTimestamp: Long,
    /** Empty in a file older than v3, where the type is guessed from the text. */
    val preferenceTypes: Map<String, String> = emptyMap(),
    /** Empty in a file older than v3, which carried playlists and nothing else about the library. */
    val libraryState: LibraryStateExport = LibraryStateExport(),
)

@Serializable
data class PlaylistExport(
    val name: String,
    val description: String? = null,
    val isSmart: Boolean = false,
    val smartRules: String? = null,
    val tracks: List<PlaylistTrackExport> = emptyList(),
    val icon: String = "",
    val pinned: Boolean = false,
    val sortOrder: Int = 0,
    /** The order the playlist screen shows; blank is the playlist's own. */
    val sortMode: String = "",
    /** The picture the user gave it, as Base64; null for a generated one or none. */
    val cover: String? = null,
)

/** One playlist entry as exported: looked up by path, with metadata for when the file moved. */
@Serializable
data class PlaylistTrackExport(
    val filePath: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
    /** The track's number in its cue image, which shares [filePath] with the image's other tracks. */
    val cueTrack: Int? = null,
    /** Null in an older file and for a track outside a playlist. */
    val addedAt: Long? = null,
)

internal fun Track.toPlaylistTrackExport() = PlaylistTrackExport(filePath, title, artist, album, duration, cue?.number)

internal fun PlaylistTrackExport.toImportedEntry() = ImportedEntry(
    filePath = filePath,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    cueTrack = cueTrack,
)

enum class ExportResult {
    WRITTEN,

    /** An import would refuse the file for its size. */
    TOO_LARGE,
    FAILED,
}

sealed class ImportResult {
    data class Success(
        val prefsRestored: Int,
        val playlistsRestored: Int,
        val tracksRestored: Int,
        val tracksMissing: Int,
        val libraryState: LibraryStateRestoreCounts = LibraryStateRestoreCounts(),
        /** The library went in and the settings did not: they are as they were before the import. */
        val settingsFailed: Boolean = false,
        /** The file's scan folders and filters did not suit this library and were not applied. */
        val scanScopeKept: Boolean = false,
        /** Playlist covers that could not be written; a repeated import fills them in. */
        val coversFailed: Int = 0,
    ) : ImportResult()
    data object Error : ImportResult()
}

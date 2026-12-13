package dev.loklifay.kitsu.domain.service

import androidx.datastore.preferences.core.MutablePreferences
import androidx.media3.common.PlaybackParameters
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.TransactionRunner
import dev.loklifay.kitsu.data.local.dao.BookmarkDao
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.dao.EqPresetDao
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.QueueDao
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.RadioStationDao
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.data.local.entity.LyricsOffsetEntity
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.local.entity.RadioStationEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.data.playlist.MatchConfidence
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.playback.countsAsHeard
import dev.loklifay.kitsu.service.playback.decodeTrackParameters
import dev.loklifay.kitsu.service.playback.encodeTrackParameters
import dev.loklifay.kitsu.util.KitsuLog
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import kotlinx.serialization.Serializable

/**
 * The library half of a `.ks`. Tracks travel by path and tags; a restore merges and never lowers a counter
 * or clears a flag.
 */
@Singleton
class LibraryStateBackup @Inject constructor(
    private val transactions: TransactionRunner,
    private val trackDao: TrackDao,
    private val trackStatsDao: TrackStatsDao,
    private val historyDao: PlaybackHistoryDao,
    private val bookmarkDao: BookmarkDao,
    private val lyricsOffsetDao: LyricsOffsetDao,
    private val userLyricsDao: UserLyricsDao,
    private val deviceProfileDao: DeviceProfileDao,
    private val eqPresetDao: EqPresetDao,
    private val queueDao: QueueDao,
    private val queues: QueueRepository,
    private val queueSources: QueueSourceRepository,
    private val portableSources: PortableSources,
    private val graphWriter: LibraryGraphWriter,
    private val preferences: UserPreferencesRepository,
    private val radioStationDao: RadioStationDao,
    private val folderDao: FolderDao,
) {

    /** [library] must include hidden tracks, or everything known about them stays behind. */
    suspend fun collect(library: List<Track>): LibraryStateExport {
        val stats = trackStatsDao.getAll().associateBy { it.trackId }
        val bookmarks = bookmarkDao.getAll().groupBy { it.trackId }
        val lyricsOffsets = lyricsOffsetDao.getAll().associate { it.trackId to it.offsetMs }
        val ownLyrics = userLyricsDao.getAll().associateBy { it.trackId }
        val listens = historyDao.getAllForBackup()
        val storedQueues = queueDao.getAll().map {
            StoredQueue(it, queueDao.rowsOf(it.id), queueSources.storedSourceListsOf(it.id))
        }
        val trackParameters =
            decodeTrackParameters(preferences.readPreference(PreferenceKeys.TRACK_PLAYBACK_PARAMS, ""))
        val activeQueueId = preferences.readPreference(PreferenceKeys.ACTIVE_QUEUE_ID, 0L)

        // Untouched tracks are skipped: they would add thousands of all-default rows.
        val carried = buildSet {
            library.filter { it.isFavorite || it.isHidden || it.hiddenFromLibrary }.forEach { add(it.id) }
            addAll(stats.keys)
            addAll(bookmarks.keys)
            addAll(lyricsOffsets.keys)
            addAll(ownLyrics.keys)
            addAll(trackParameters.keys)
            listens.forEach { add(it.trackId) }
            storedQueues.forEach { queue ->
                queue.rows.forEach { add(it.trackId) }
                queue.lists.forEach { list -> list.trackIds.forEach(::add) }
            }
        }
        val byId = library.associateBy { it.id }
        val ordered = carried.mapNotNull { byId[it] }.sortedBy { it.filePath }
        val position = ordered.withIndex().associate { (index, track) -> track.id to index }

        return LibraryStateExport(
            tracks = ordered.map { track ->
                val trackStats = stats[track.id]
                TrackStateExport(
                    track = track.toExport(),
                    favorite = track.isFavorite,
                    hidden = track.isHidden,
                    hiddenFromLibrary = track.hiddenFromLibrary,
                    playCount = trackStats?.playCount ?: 0,
                    lastPlayedAt = trackStats?.lastPlayedAt,
                    savedPosition = trackStats?.savedPosition ?: 0,
                    bookmarks = bookmarks[track.id].orEmpty().map(AudioBookmarkEntity::toExport),
                    lyricsOffsetMs = lyricsOffsets[track.id] ?: 0,
                    speed = trackParameters[track.id]?.speed,
                    pitch = trackParameters[track.id]?.pitch,
                ).withOwnLyrics(ownLyrics[track.id])
            },
            history = listens.mapNotNull { listen ->
                position[listen.trackId]?.let {
                    ListenExport(
                        track = it,
                        at = listen.playedAt,
                        durationMs = listen.durationPlayed,
                        completed = listen.completedPlayback,
                        heard = listen.heard,
                        inHistory = listen.inHistory,
                        inStatistics = listen.inStatistics,
                    )
                }
            },
            audioProfiles = deviceProfileDao.getAllProfilesList().map(DeviceProfileEntity::toExport),
            eqPresets = eqPresetDao.getAll().map(EqPresetEntity::toExport),
            queues = storedQueues.map { exportQueue(it, position) },
            activeQueue = storedQueues.indexOfFirst { it.entity.id == activeQueueId }.takeIf { it >= 0 },
            radioStations = radioStationDao.getAllOnce().map { RadioStationExport(it.name, it.url) },
            hiddenFolders = folderDao.getAllOnce().filter { it.isHidden }.map { it.path },
        )
    }

    /**
     * The player's window, where each of its rows sits in the queue's source lists, and those lists
     * whole: a long queue is mostly what the window has not reached yet.
     */
    private suspend fun exportQueue(queue: StoredQueue, position: Map<Long, Int>): QueueExport {
        val state = queueDao.stateOf(queue.entity.id)
        val listIndex = queue.lists.withIndex().associate { (index, list) -> list.generation to index }
        val rows = queue.rows.map { row ->
            position[row.trackId]?.let { track -> track to placeOf(row, listIndex) }
        }
        val current = CarriedQueue.of(rows, state?.currentIndex ?: 0)
        return QueueExport(
            name = queue.entity.name,
            icon = queue.entity.icon,
            tracks = current.entries.map { it.first },
            places = current.entries.map { it.second }.takeIf { places -> places.any { it != null } }.orEmpty(),
            currentIndex = current.index,
            positionMs = if (current.keptCurrent) state?.positionMs ?: 0 else 0,
            source = state?.playbackSource?.let { portableSources.export(it) },
            sourceLists = queue.lists.map { list ->
                SourceListExport(
                    tracks = list.trackIds.map { position[it] ?: SourceListExport.MISSING },
                    seed = list.seed,
                    remaining = list.window.remaining,
                    earlier = list.window.earlier,
                    source = portableSources.export(list.source),
                )
            },
        )
    }

    private fun placeOf(row: QueueRow, listIndex: Map<Long, Int>): QueuePlaceExport? {
        val list = row.sourceGeneration?.let(listIndex::get) ?: return null
        return row.sourcePosition?.let { QueuePlaceExport(list, it) }
    }

    private class StoredQueue(val entity: QueueEntity, val rows: List<QueueRow>, val lists: List<StoredSourceList>)

    /** What makes two queues the same one: the window alone can match while the lists behind it differ. */
    private data class QueueIdentity(val name: String, val tracks: List<Long>, val lists: Set<Pair<List<Long>, Long?>>)

    private class RestoredQueue(val id: Long, val created: Boolean)

    /** [matcher] must know hidden tracks too, or their state has nowhere to land. */
    suspend fun restore(state: LibraryStateExport, matcher: TrackMatcher): LibraryStateRestoreCounts =
        transactions.inTransaction {
            val profiles = restoreProfiles(state.audioProfiles)
            restorePresets(state.eqPresets)
            restoreStations(state.radioStations)
            restoreHiddenFolders(state.hiddenFolders)
            // Index-aligned with state.tracks, so a listen finds its track without a second match.
            val localIds = state.tracks.map { exported ->
                matcher.match(exported.track.toImportedEntry())
                    .takeIf { it.confidence == MatchConfidence.HIGH }
                    ?.track?.id
            }

            val existingStats = trackStatsDao.getAll().associateBy { it.trackId }
            // Keyed by local id: two copies exported from one library can land on the same track here.
            val mergedStats = LinkedHashMap<Long, TrackStatsEntity>()
            val favouriteIds = LinkedHashSet<Long>()
            val hiddenIds = LinkedHashSet<Long>()
            val outOfLibraryIds = LinkedHashSet<Long>()
            state.tracks.forEachIndexed { index, exported ->
                val trackId = localIds[index] ?: return@forEachIndexed
                if (exported.favorite) favouriteIds += trackId
                if (exported.hidden) hiddenIds += trackId
                if (exported.hiddenFromLibrary) outOfLibraryIds += trackId
                val merged = mergedStats[trackId] ?: existingStats[trackId]
                // A queue track carries no counters; an all-zero row would only fill `track_stats`.
                if (exported.hasCounters || merged != null) {
                    mergedStats[trackId] = exported.mergedWith(merged, trackId)
                }
            }
            trackDao.setFavorites(favouriteIds, isFavorite = true)
            trackStatsDao.upsertAll(mergedStats.values.toList())
            val lyricsTrackIds = restoreLyrics(state.tracks, localIds)
            graphWriter.setHidden(hiddenIds, hidden = true)
            outOfLibraryIds.chunked(SQL_BIND_CHUNK).forEach { trackDao.setHiddenFromLibrary(it, true) }
            val queueIds = restoreQueues(state.queues, localIds)

            LibraryStateRestoreCounts(
                tracks = localIds.filterNotNull().distinct().size,
                missing = localIds.count { it == null },
                favourites = favouriteIds.size,
                hidden = hiddenIds.size,
                bookmarks = restoreBookmarks(state.tracks, localIds),
                listens = restoreHistory(state.history, state.tracks, localIds),
                profiles = profiles,
                queues = queueIds.count { it.created },
                activeQueueId = state.activeQueue?.let(queueIds::getOrNull)?.id,
                trackParameters = carriedTrackParameters(state.tracks, localIds),
                lyricsTrackIds = lyricsTrackIds,
            )
        }

    /** Own lyrics and offsets for tracks that have none here; the tracks that got either. */
    private suspend fun restoreLyrics(tracks: List<TrackStateExport>, localIds: List<Long?>): Set<Long> {
        val offsets = tracks.mapIndexedNotNull { index, exported ->
            val trackId = localIds[index] ?: return@mapIndexedNotNull null
            LyricsOffsetEntity(trackId, exported.lyricsOffsetMs).takeIf { exported.lyricsOffsetMs != 0L }
        }
        val ownLyrics = tracks.mapIndexedNotNull { index, exported ->
            val trackId = localIds[index] ?: return@mapIndexedNotNull null
            exported.lyrics?.let { UserLyricsEntity(trackId, it, exported.lyricsTimed, exported.lyricsSavedAt) }
        }
        val inserted = LinkedHashSet<Long>()
        lyricsOffsetDao.insertMissing(offsets).forEachIndexed { index, rowId ->
            if (rowId != IGNORED_ROW) inserted += offsets[index].trackId
        }
        userLyricsDao.insertMissing(ownLyrics).forEachIndexed { index, rowId ->
            if (rowId != IGNORED_ROW) inserted += ownLyrics[index].trackId
        }
        return inserted
    }

    /**
     * Per-track speed and pitch, only gathered here: they live in DataStore, which a rolled-back transaction
     * would not undo, so they are stored once the library is in; see [withTrackParameters].
     */
    private fun carriedTrackParameters(tracks: List<TrackStateExport>, localIds: List<Long?>) =
        tracks.mapIndexedNotNull { index, exported ->
            val trackId = localIds[index] ?: return@mapIndexedNotNull null
            val speed = exported.speed?.takeIf { it > 0f } ?: return@mapIndexedNotNull null
            trackId to PlaybackParameters(speed, exported.pitch?.takeIf { it > 0f } ?: 1f)
        }.toMap()

    /**
     * A queue is taken only when this device has none like it (same name, tracks and source lists), so importing
     * twice does not double them. Answers, by exported queue, the queue that holds it here.
     */
    private suspend fun restoreQueues(exported: List<QueueExport>, localIds: List<Long?>): List<RestoredQueue> {
        if (exported.isEmpty()) return emptyList()
        val existing = queueDao.getAll().associate { queue ->
            queue.id to QueueIdentity(
                name = queue.name,
                tracks = queueDao.trackIdsOf(queue.id),
                lists = queueSources.storedSourceListsOf(queue.id).mapTo(HashSet()) { it.trackIds.asList() to it.seed },
            )
        }
        return exported.map { queue -> restoreQueue(queue, localIds, existing) }
    }

    private suspend fun restoreQueue(
        queue: QueueExport,
        localIds: List<Long?>,
        existing: Map<Long, QueueIdentity>,
    ): RestoredQueue {
        val rows = queue.tracks.mapIndexed { index, track ->
            localIds.getOrNull(track)?.let { it to queue.places.getOrNull(index) }
        }
        val lists = queue.sourceLists.map { it.localIds(localIds) }
        val anchors = queue.lostListAnchors(kept = rows.map { it != null }, lists = lists).associateBy { it.rowIndex }
        val current = CarriedQueue.of(
            rows.mapIndexed { index, row -> anchors[index]?.let { it.trackId to it.place } ?: row },
            queue.currentIndex,
        )
        val windows = anchors.values.associate { it.place.list to it.window }
        val identity = QueueIdentity(
            name = queue.name,
            tracks = current.entries.map { it.first },
            lists = queue.sourceLists.zip(lists).mapTo(HashSet()) { (list, ids) -> ids.asList() to list.seed },
        )
        existing.entries.firstOrNull { it.value == identity }?.let { return RestoredQueue(it.key, created = false) }
        val queueId = queues.create(queue.name, queue.icon)
        val generations = queue.sourceLists.map { Random.nextLong() }
        queue.sourceLists.forEachIndexed { index, list ->
            val window = windows[index] ?: SourceWindow(list.remaining, list.earlier)
            restoreSourceList(queueId, generations[index], list, lists[index], window)
        }
        queues.saveRows(
            queueId,
            current.entries.map { (trackId, place) ->
                val generation = place?.list?.let(generations::getOrNull)
                QueueRow(trackId, place?.position?.takeIf { generation != null }, generation)
            },
        )
        val sameTrack = current.keptCurrent && queue.currentIndex !in anchors
        queues.saveState(queueId, current.index, if (sameTrack) queue.positionMs else 0)
        val source = queue.source?.let { portableSources.resolve(it) }
            ?: portableSources.fromLegacy(queue.playbackSource)
        queues.saveSource(queueId, source)
        return RestoredQueue(queueId, created = true)
    }

    /** [trackIds] as [SourceListExport.localIds] gives them; the service passes over an id with no row. */
    private suspend fun restoreSourceList(
        queueId: Long,
        generation: Long,
        list: SourceListExport,
        trackIds: LongArray,
        window: SourceWindow,
    ) = queueSources.putStoredSourceList(
        queueId,
        StoredSourceList(
            generation = generation,
            trackIds = trackIds,
            seed = list.seed,
            window = window,
            source = portableSources.resolve(list.source),
        ),
    )

    private suspend fun restoreBookmarks(tracks: List<TrackStateExport>, localIds: List<Long?>): Int {
        val existing = bookmarkDao.getAll().mapTo(mutableSetOf()) {
            Triple(it.trackId, it.positionMs, it.endPositionMs)
        }
        val fresh = tracks.flatMapIndexed { index, exported ->
            val trackId = localIds[index] ?: return@flatMapIndexed emptyList()
            exported.bookmarks
                .filter { Triple(trackId, it.positionMs, it.endPositionMs) !in existing }
                .map { it.toEntity(trackId) }
        }
        if (fresh.isNotEmpty()) bookmarkDao.insertAll(fresh)
        return fresh.size
    }

    private suspend fun restoreHistory(
        history: List<ListenExport>,
        tracks: List<TrackStateExport>,
        localIds: List<Long?>,
    ): Int {
        val existing = historyDao.getPlayKeys().mapTo(mutableSetOf()) { it.trackId to it.playedAt }
        val fresh = history.mapNotNull { listen ->
            val trackId = localIds.getOrNull(listen.track) ?: return@mapNotNull null
            if ((trackId to listen.at) in existing) return@mapNotNull null
            // An older file carries no mark: it is decided by the rule the player applies.
            val heard = listen.heard
                ?: countsAsHeard(listen.durationMs, tracks.getOrNull(listen.track)?.track?.durationMs ?: 0L)
            PlaybackHistoryEntity(
                trackId = trackId,
                playedAt = listen.at,
                durationPlayed = listen.durationMs,
                completedPlayback = listen.completed,
                heard = heard,
                inHistory = listen.inHistory,
                inStatistics = listen.inStatistics,
            )
        }
        fresh.chunked(WRITE_CHUNK).forEach { historyDao.insertAll(it) }
        return fresh.size
    }

    /** By address: a station this device already has keeps its own name and place. */
    private suspend fun restoreStations(stations: List<RadioStationExport>) {
        for (station in stations) {
            if (radioStationDao.idOf(station.url) != null) continue
            radioStationDao.insert(
                RadioStationEntity(name = station.name, url = station.url, sortOrder = radioStationDao.nextSortOrder()),
            )
        }
    }

    /** Folders travel by path, and only those this library holds: a scan that finds one later shows it again. */
    private suspend fun restoreHiddenFolders(paths: List<String>) {
        for (path in paths) folderDao.getByPath(path)?.let { folderDao.setHidden(it.id, true) }
    }

    /** A profile already configured on this device wins: it is the one that matches its hardware. */
    private suspend fun restoreProfiles(profiles: List<AudioProfileExport>): Int {
        var restored = 0
        var adjusted = 0
        for (profile in profiles) {
            if (deviceProfileDao.getProfileByAddress(profile.deviceAddress) != null) continue
            val entity = profile.toEntity()
            val normalized = entity.normalized()
            if (normalized != entity) adjusted++
            deviceProfileDao.insert(normalized)
            restored++
        }
        if (adjusted > 0) KitsuLog.w(TAG, "Brought $adjusted imported audio profiles into range")
        return restored
    }

    /** A preset already on this device wins: it is the one the user has been listening to. */
    private suspend fun restorePresets(presets: List<EqPresetExport>) {
        var adjusted = 0
        for (preset in presets) {
            if (eqPresetDao.getByName(preset.name) != null) continue
            val restored = EqPresetEntity(
                name = preset.name,
                bandLevels = normalizedBandLevels(preset.bandLevels),
                parametricBands = normalizedParametricBands(preset.parametricBands),
                source = preset.source,
            )
            if (restored.bandLevels != preset.bandLevels || restored.parametricBands != preset.parametricBands) {
                adjusted++
            }
            eqPresetDao.upsert(restored)
        }
        if (adjusted > 0) KitsuLog.w(TAG, "Brought $adjusted imported equalizer presets into range")
    }

    private companion object {
        const val TAG = "LibraryStateBackup"

        /** SQLite takes a bounded number of bound variables per statement. */
        const val WRITE_CHUNK = 200

        /** The row id Room returns for a row `OnConflictStrategy.IGNORE` kept out. */
        const val IGNORED_ROW = -1L
    }
}

/**
 * A queue carried across a list that may have lost some of its entries: [index] stays on the same
 * track, or on the one that followed it when that track itself is gone.
 */
internal data class CarriedQueue<T : Any>(val entries: List<T>, val index: Int, val keptCurrent: Boolean) {
    companion object {
        fun <T : Any> of(mapped: List<T?>, currentIndex: Int): CarriedQueue<T> {
            val entries = mapped.filterNotNull()
            val before = mapped.take(currentIndex.coerceAtLeast(0)).count { it != null }
            return CarriedQueue(
                entries = entries,
                index = before.coerceAtMost((entries.size - 1).coerceAtLeast(0)),
                keptCurrent = mapped.getOrNull(currentIndex) != null,
            )
        }
    }
}

/**
 * Counters the import screen reports; [missing] is what the backup named and this library lacks.
 * [activeQueueId] is the queue the backup was playing, as it is here, for the caller to switch to.
 */
data class LibraryStateRestoreCounts(
    val tracks: Int = 0,
    val missing: Int = 0,
    val favourites: Int = 0,
    val hidden: Int = 0,
    val bookmarks: Int = 0,
    val listens: Int = 0,
    val profiles: Int = 0,
    val queues: Int = 0,
    val activeQueueId: Long? = null,
    /** Speed and pitch carried for tracks found here, still to be stored with the settings. */
    val trackParameters: Map<Long, PlaybackParameters> = emptyMap(),
    /** Tracks that got their own lyrics or a lyrics offset here, to announce once the transaction commits. */
    val lyricsTrackIds: Set<Long> = emptySet(),
)

/** Adds the [carried] track parameters; one already set on this device wins. */
fun MutablePreferences.withTrackParameters(carried: Map<Long, PlaybackParameters>) {
    if (carried.isEmpty()) return
    val kept = decodeTrackParameters(this[PreferenceKeys.TRACK_PLAYBACK_PARAMS].orEmpty())
    this[PreferenceKeys.TRACK_PLAYBACK_PARAMS] = encodeTrackParameters(carried + kept)
}

@Serializable
data class LibraryStateExport(
    val tracks: List<TrackStateExport> = emptyList(),
    val history: List<ListenExport> = emptyList(),
    val audioProfiles: List<AudioProfileExport> = emptyList(),
    val queues: List<QueueExport> = emptyList(),
    val eqPresets: List<EqPresetExport> = emptyList(),
    /** Index into [queues] of the one that was playing. */
    val activeQueue: Int? = null,
    val radioStations: List<RadioStationExport> = emptyList(),
    val hiddenFolders: List<String> = emptyList(),
)

@Serializable
data class RadioStationExport(val name: String, val url: String)

/** A curve the user named. Both shapes travel, the same way a profile carries both. */
@Serializable
data class EqPresetExport(
    val name: String,
    val bandLevels: String,
    val parametricBands: String,
    val source: String = EqPresetEntity.SOURCE_USER,
)

/**
 * One stored queue; its tracks point into [LibraryStateExport.tracks]. [places] says where each of the
 * window's rows stands in [sourceLists]; [playbackSource] is only read, from files written before [source].
 */
@Serializable
data class QueueExport(
    val name: String,
    val tracks: List<Int> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0,
    val playbackSource: String = "",
    val icon: String = "",
    val places: List<QueuePlaceExport?> = emptyList(),
    val sourceLists: List<SourceListExport> = emptyList(),
    val source: SourceExport? = null,
)

/** A row's [position] in the queue's source list number [list]. */
@Serializable
data class QueuePlaceExport(val list: Int, val position: Int)

/** A queue's long list whole, its tracks pointing into [LibraryStateExport.tracks]. */
@Serializable
data class SourceListExport(
    val tracks: List<Int> = emptyList(),
    val seed: Long? = null,
    val remaining: Int = 0,
    val earlier: Int = 0,
    val source: SourceExport? = null,
) {
    /** Every position stays, 0 for a track this library lacks: a shuffled walk is drawn over positions. */
    fun localIds(localIds: List<Long?>): LongArray = LongArray(tracks.size) { localIds.getOrNull(tracks[it]) ?: 0L }

    companion object {
        /** A position whose track was deleted while the list held it. */
        const val MISSING = -1
    }
}

@Serializable
data class TrackStateExport(
    val track: PlaylistTrackExport,
    val favorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val savedPosition: Long = 0,
    val bookmarks: List<BookmarkExport> = emptyList(),
    val hidden: Boolean = false,
    val hiddenFromLibrary: Boolean = false,
    val lyricsOffsetMs: Long = 0,
    /** The user's own version, stored as `track_lyrics` holds it. */
    val lyrics: String? = null,
    val lyricsTimed: Boolean = false,
    val lyricsSavedAt: Long = 0,
    /** Speed and pitch kept for this track alone; null when it plays at the global setting. */
    val speed: Float? = null,
    val pitch: Float? = null,
) {
    /** False for a track carried only because a queue holds it or it is hidden. */
    val hasCounters: Boolean get() = playCount > 0 || lastPlayedAt != null || savedPosition > 0
}

@Serializable
data class BookmarkExport(
    val positionMs: Long,
    val endPositionMs: Long? = null,
    val label: String = "",
    val color: Int = AudioBookmarkEntity.DEFAULT_COLOR,
)

/** One listen, pointing at its track by index into [LibraryStateExport.tracks]. */
@Serializable
data class ListenExport(
    val track: Int,
    val at: Long,
    val durationMs: Long = 0,
    val completed: Boolean = false,
    /** Null in a file written before plays and skips were told apart. */
    val heard: Boolean? = null,
    val inHistory: Boolean = true,
    val inStatistics: Boolean = true,
)

/** Everything a profile is; fields added later default, so an older `.ks` still restores. */
@Serializable
data class AudioProfileExport(
    val name: String,
    val deviceAddress: String,
    val deviceType: String,
    val eqPreset: String,
    val customBandLevels: String,
    val bassBoost: Int,
    val virtualizer: Int,
    val dynamicsEnabled: Boolean,
    val dynamicsPreset: String,
    val isActive: Boolean,
    val eqMode: String = DEFAULT_EQ_MODE,
    val parametricBands: String = EMPTY_BANDS,
    val monoOutput: Boolean = false,
    val balance: Int = 0,
    val outputGain: Int = FULL_GAIN_PERCENT,
    val crossfeed: String = CROSSFEED_OFF,
    val playbackSpeed: Int = NORMAL_SPEED_PERCENT,
    val bluetoothDelayMs: Int = 0,
    val outputMode: String = DEFAULT_OUTPUT_MODE,
    val replayGainMode: String = "",
    val allowsCrossfade: Boolean = true,
    val processingOutput: String = "",
)

private fun Track.toExport() = toPlaylistTrackExport()

private fun TrackStateExport.withOwnLyrics(own: UserLyricsEntity?) =
    if (own == null) this else copy(lyrics = own.lyrics, lyricsTimed = own.timed, lyricsSavedAt = own.savedAt)

private fun EqPresetEntity.toExport() = EqPresetExport(name, bandLevels, parametricBands, source)

private fun AudioBookmarkEntity.toExport() = BookmarkExport(positionMs, endPositionMs, label, color)

private fun BookmarkExport.toEntity(trackId: Long) = AudioBookmarkEntity(
    trackId = trackId,
    positionMs = positionMs,
    label = label,
    color = color,
    endPositionMs = endPositionMs,
)

private fun DeviceProfileEntity.toExport() = AudioProfileExport(
    name = name,
    deviceAddress = deviceAddress,
    deviceType = deviceType,
    eqPreset = eqPreset,
    customBandLevels = customBandLevels,
    bassBoost = bassBoost,
    virtualizer = virtualizer,
    dynamicsEnabled = dynamicsEnabled,
    dynamicsPreset = dynamicsPreset,
    isActive = isActive,
    eqMode = eqMode,
    parametricBands = parametricBands,
    monoOutput = monoOutput,
    balance = balance,
    outputGain = outputGain,
    crossfeed = crossfeed,
    playbackSpeed = playbackSpeed,
    bluetoothDelayMs = bluetoothDelayMs,
    outputMode = outputMode,
    replayGainMode = replayGainMode,
    allowsCrossfade = allowsCrossfade,
    processingOutput = processingOutput,
)

private fun AudioProfileExport.toEntity() = DeviceProfileEntity(
    name = name,
    deviceAddress = deviceAddress,
    deviceType = deviceType,
    eqPreset = eqPreset,
    customBandLevels = customBandLevels,
    bassBoost = bassBoost,
    virtualizer = virtualizer,
    dynamicsEnabled = dynamicsEnabled,
    dynamicsPreset = dynamicsPreset,
    isActive = isActive,
    eqMode = eqMode,
    parametricBands = parametricBands,
    monoOutput = monoOutput,
    balance = balance,
    outputGain = outputGain,
    crossfeed = crossfeed,
    playbackSpeed = playbackSpeed,
    bluetoothDelayMs = bluetoothDelayMs,
    outputMode = outputMode,
    replayGainMode = replayGainMode,
    allowsCrossfade = allowsCrossfade,
    processingOutput = processingOutput,
)

/** Nothing a restore does may lose a play the device already recorded. */
private fun TrackStateExport.mergedWith(existing: TrackStatsEntity?, trackId: Long) = TrackStatsEntity(
    trackId = trackId,
    playCount = maxOf(playCount, existing?.playCount ?: 0),
    lastPlayedAt = maxOf(lastPlayedAt ?: 0L, existing?.lastPlayedAt ?: 0L).takeIf { it > 0L },
    savedPosition = existing?.savedPosition?.takeIf { it > 0L } ?: savedPosition,
)

/** Defaults for the profile fields a `.ks` written before them does not carry. */
private const val DEFAULT_EQ_MODE = "graphic"
private const val EMPTY_BANDS = "[]"
private const val FULL_GAIN_PERCENT = 100
private const val CROSSFEED_OFF = "off"
private const val NORMAL_SPEED_PERCENT = 100
private const val DEFAULT_OUTPUT_MODE = "processing"

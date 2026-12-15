package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.HomePreferences
import dev.loklifay.kitsu.data.datastore.PlaylistPreferences
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.repository.mapListToDomain
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.StatsPeriod
import dev.loklifay.kitsu.domain.service.window
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.ui.screens.home.HomeSection
import dev.loklifay.kitsu.ui.screens.home.movedHomeSection
import dev.loklifay.kitsu.util.CalendarDays
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val playbackManager: PlaybackManager,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val calendarDays: CalendarDays,
    @param:ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    val homePreferences: StateFlow<HomePreferences> =
        preferencesRepository.homePreferences
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomePreferences())

    private val playlistPrefs: StateFlow<PlaylistPreferences> =
        preferencesRepository.playlistPreferences
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlaylistPreferences())

    val playbackState: StateFlow<PlaybackState> = playbackManager.playbackState

    // Only the playing track id, so the carousels do not recompose on every position tick.
    val currentTrackId: StateFlow<Long?> = playbackManager.playbackState
        .map { it.currentTrack?.id }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    // Continue playback: tracks with a resume point, except the one in the player. Dismissing playback drops its point.
    val continuePlayback: StateFlow<List<Track>> = section({ it.continuePlayback }, emptyList()) {
        currentTrackId.flatMapLatest { playingId ->
            trackRepository.getResumable(playingId, RESUMABLE_MAX_PROGRESS, CONTINUE_PLAYBACK_LIMIT)
        }
    }

    val recentlyPlayed: StateFlow<List<Track>> = section({ it.recentlyPlayed }, emptyList()) {
        playlistPrefs.flatMapLatest { prefs ->
            trackRepository.getRecentlyPlayed(prefs.recentlyPlayedLimit.coerceAtMost(ROW_SIZE))
        }
    }

    val mostPlayed: StateFlow<List<Track>> = section({ it.mostPlayed }, emptyList()) {
        playlistPrefs.flatMapLatest { prefs ->
            trackRepository.getMostPlayed(prefs.mostPlayedLimit.coerceAtMost(ROW_SIZE))
        }
    }

    val recentlyAdded: StateFlow<List<Track>> = section({ it.recentlyAdded }, emptyList()) {
        playlistPrefs.flatMapLatest { prefs ->
            val since = prefs.recentlyAddedSince()
            if (since == null) flowOf(emptyList()) else trackRepository.getRecentlyAdded(since, ROW_SIZE)
        }
    }

    val favorites: StateFlow<List<Track>> = section({ it.favorites }, emptyList()) {
        trackRepository.getFavorites(ROW_SIZE)
    }

    // Daily mix: the day-seeded shuffle applied to ids alone, so scan inserts do not map the full track list.
    // Room re-emits the ids on any write to `tracks`; an unchanged list is skipped.
    val dailyMix: StateFlow<List<Track>> = section({ it.dailyMix }, emptyList()) {
        combine(trackRepository.getLibraryTrackIds().distinctUntilChanged(), calendarDays.observe()) { ids, now ->
            ids.shuffled(Random(daySeed(now.toLocalDate()))).take(ROW_SIZE)
        }
            .distinctUntilChanged()
            .flatMapLatest(trackRepository::observeByIds)
            .flowOn(Dispatchers.Default)
    }

    data class ListeningStats(
        val totalListeningTimeMs: Long = 0L,
        val tracksPlayedToday: Int = 0,
        val totalTracks: Int = 0,
    )

    // The ranges stay open at the top so plays after the view model's creation are counted.
    val listeningStats: StateFlow<ListeningStats> = section({ it.stats }, ListeningStats()) {
        calendarDays.observe().flatMapLatest { now ->
            val todayStart = StatsPeriod.TODAY.window(now).startMs
            val weekStart = StatsPeriod.WEEK.window(now).startMs
            combine(
                playbackHistoryDao.getListeningTimeInRange(weekStart, Long.MAX_VALUE),
                playbackHistoryDao.getUniqueTrackCountInRange(todayStart, Long.MAX_VALUE),
                trackRepository.getTrackCount(),
            ) { weeklyTime, todayTracks, totalTracks ->
                ListeningStats(
                    totalListeningTimeMs = weeklyTime,
                    tracksPlayedToday = todayTracks,
                    totalTracks = totalTracks,
                )
            }
        }
    }

    /**
     * Plays per local day over the last 30 days, keyed by midnight.
     * Today is always present, so the map changes and the grid moves on with a new day.
     */
    val activityCalendar: StateFlow<Map<Long, Int>> = section({ it.activityCalendar }, emptyMap()) {
        calendarDays.observe().flatMapLatest { now ->
            val today = now.toLocalDate()
            fun startOf(day: LocalDate) = day.atStartOfDay(now.zone).toInstant().toEpochMilli()
            playbackHistoryDao.observePlayTimesSince(startOf(today.minusDays(CALENDAR_DAYS))).map { playedAt ->
                mapOf(startOf(today) to 0) +
                    playedAt.groupingBy { startOf(Instant.ofEpochMilli(it).atZone(now.zone).toLocalDate()) }.eachCount()
            }
        }.flowOn(Dispatchers.Default)
    }

    val onThisDay: StateFlow<List<Track>> = section({ it.onThisDay }, emptyList()) {
        calendarDays.observe().flatMapLatest { now ->
            playbackHistoryDao.getOnThisDay(
                month = now.monthValue,
                day = now.dayOfMonth,
                todayStartMs = StatsPeriod.TODAY.window(now).startMs,
                limit = ON_THIS_DAY_LIMIT,
            )
        }.mapListToDomain { it.toDomain() }
    }

    private val randomPicks = MutableStateFlow(0)

    /** Picked only while its section is shown, again on each [refreshRandomTrack]. */
    val randomTrack: StateFlow<Track?> = section({ it.randomTrack }, null) {
        randomTrackPicks(randomPicks, trackRepository.getLibraryTrackCount()).flatMapLatest {
            keptRandomTrack(trackRepository::getRandomTrack, trackRepository::getById)
        }
    }

    fun refreshRandomTrack() = randomPicks.update { it + 1 }

    // Queue ids are read on Main (MediaController requires it) and resolved on IO.
    // Both dedups keep position ticks from re-reading the queue or Room.
    private val upcomingTracks: Flow<List<UpcomingTrack>> =
        playbackManager.playbackState
            .distinctUntilChangedBy { Triple(it.currentIndex, it.queueVersion, it.shuffleEnabled) }
            .map { _ -> playbackManager.queue.upcomingEntries(QUEUE_PREVIEW_SIZE) }
            .flowOn(Dispatchers.Main.immediate) // upstream MediaController access stays on Main
            .distinctUntilChanged()
            .flatMapLatest { entries ->
                trackRepository.observeByIds(entries.map { it.trackId }.distinct()).map { rows ->
                    val byId = rows.associateBy { it.id }
                    entries.mapNotNull { entry -> byId[entry.trackId]?.let { UpcomingTrack(it, entry.timelineIndex) } }
                }
            }
            .flowOn(Dispatchers.IO) // applies only to the Room-resolving map above

    /** Empty while the section is off; the walk above is costly on a long queue. */
    val queuePreview: StateFlow<List<UpcomingTrack>> = section({ it.queuePreview }, emptyList()) { upcomingTracks }

    /**
     * Jumps to this queue entry. When the queue moved, jumps to the track's next entry.
     * A track that left the queue plays on its own.
     */
    fun playUpcoming(upcoming: UpcomingTrack) {
        val queue = playbackManager.queue
        val trackId = upcoming.track.id
        if (queue.skipToQueueItem(upcoming.timelineIndex, trackId)) return
        val moved = queue.upcomingEntries(Int.MAX_VALUE).firstOrNull { it.trackId == trackId }
        if (moved != null) queue.skipToQueueItem(moved.timelineIndex) else playTrack(upcoming.track)
    }

    fun hideSection(section: HomeSection) = setSectionShown(section, false)

    fun showSection(section: HomeSection) = setSectionShown(section, true)

    private fun setSectionShown(section: HomeSection, shown: Boolean) {
        applicationScope.launch { preferencesRepository.updatePreference(section.visibilityKey, shown) }
    }

    fun moveSection(section: HomeSection, step: Int) {
        val prefs = homePreferences.value
        val moved = movedHomeSection(prefs.sectionsOrder, prefs, section, step) ?: return
        viewModelScope.launch {
            preferencesRepository.updatePreference(PreferenceKeys.HOME_SECTIONS_ORDER, Json.encodeToString(moved))
        }
    }

    /**
     * A switched-off section queries nothing; several of these re-run on every track change.
     */
    private fun <T> section(isShown: (HomePreferences) -> Boolean, hidden: T, source: () -> Flow<T>): StateFlow<T> =
        preferencesRepository.homePreferences
            .map(isShown)
            .distinctUntilChanged()
            .flatMapLatest { shown -> if (shown) source() else flowOf(hidden) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), hidden)

    fun playTrack(track: Track, source: PlaybackSource = PlaybackSource.Library) =
        playbackManager.queue.playTrack(track, source)

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, source: PlaybackSource = PlaybackSource.Library) =
        playbackManager.queue.playTracks(tracks, startIndex, source)

    /**
     * By id, never by row: the whole library is the queue's source list, walked in shuffled order
     * from a random first track.
     */
    fun shuffleAll() {
        playbackManager.queue.playLoadedIds(PlaybackSource.Library, shuffle = true) {
            trackRepository.getLibraryTrackIds().first().toLongArray()
        }
    }
}

/** A track further down the playing queue, and where in it. */
data class UpcomingTrack(val track: Track, val timelineIndex: Int)

/** A pick on each refresh and when the library fills, e.g. after a first scan that ends once Home is open. */
internal fun randomTrackPicks(refreshes: Flow<Int>, libraryCount: Flow<Int>): Flow<Unit> =
    combine(refreshes, libraryCount.map { it > 0 }.distinctUntilChanged()) { _, _ -> }

/**
 * Follows the picked track's row, so its card and Play stay current; once the row is hidden either way
 * or gone, another is picked. [pick] must exclude the same rows, or this would keep picking.
 */
internal fun keptRandomTrack(pick: suspend () -> Track?, rowOf: (Long) -> Flow<Track?>): Flow<Track?> = flow {
    var picked = pick()
    while (picked != null) {
        emitAll(
            rowOf(picked.id)
                .transformWhile { row ->
                    val kept = row != null && !row.isHidden && !row.hiddenFromLibrary
                    if (kept) emit(row)
                    kept
                }
                .distinctUntilChanged(),
        )
        picked = pick()
    }
    emit(null)
}

/** How many tracks a carousel row holds. */
private const val ROW_SIZE = 20

private const val STOP_TIMEOUT_MS = 5_000L

private fun daySeed(day: LocalDate): Long = (day.year * DAYS_PER_YEAR_SLOT + day.dayOfYear).toLong()

/** Room for 366 day numbers, so year+day makes a unique daily seed. */
private const val DAYS_PER_YEAR_SLOT = 1000

private const val CALENDAR_DAYS = 30L

private const val ON_THIS_DAY_LIMIT = 10

/** How many tracks the "Up next" row shows. */
private const val QUEUE_PREVIEW_SIZE = 3

/** How far into the recent history the "Continue" row looks, and how much of it it shows. */
private const val CONTINUE_PLAYBACK_LIMIT = 5

/** Past this share of a track there is nothing left worth resuming. */
private const val RESUMABLE_MAX_PROGRESS = 0.9f

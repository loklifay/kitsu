package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.LyricsPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.LyricsOffsetDao
import dev.loklifay.kitsu.data.local.dao.UserLyricsDao
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.service.LocalLyrics
import dev.loklifay.kitsu.domain.service.LyricsExport
import dev.loklifay.kitsu.domain.service.LyricsParserService
import dev.loklifay.kitsu.domain.service.LyricsResult
import dev.loklifay.kitsu.domain.service.LyricsRomanizer
import dev.loklifay.kitsu.domain.service.LyricsService
import dev.loklifay.kitsu.domain.service.RelocatedFiles
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.domain.service.UserLyrics
import dev.loklifay.kitsu.service.LivePosition
import dev.loklifay.kitsu.service.PlaybackManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach

@OptIn(ExperimentalCoroutinesApi::class)
abstract class LyricsViewModelFixture {

    protected val dispatcher = StandardTestDispatcher()
    protected val position = MutableStateFlow(POSITION_MS)
    protected val playback = MutableStateFlow(PlaybackState(currentTrack = TRACK))
    protected val playbackManager = mockk<PlaybackManager>(relaxed = true) {
        every { playbackState } returns playback
        every { positionMs } returns position
        every { livePosition() } returns LivePosition(mediaId = "1", positionMs = POSITION_MS, isPlaying = true)
    }
    protected val offsets = mockk<LyricsOffsetDao>(relaxed = true)
    protected val localLyrics = mockk<LocalLyrics> {
        every { sidecar(any()) } returns null
        every { readSidecar(any()) } answers { firstArg<File>().readText() }
        every { embedded(any()) } returns null
    }
    protected val lyricsExport = mockk<LyricsExport>()
    protected val parser = LyricsParserService()
    protected val lyricsService = mockk<LyricsService>(relaxed = true) {
        coEvery { fetchLyrics(any(), any(), any(), any()) } returns LyricsResult(
            syncedLyrics = "[00:10.00]Первая\n[00:10.00]First\n[00:20.00]Вторая\n[00:30.00]Третья",
            provider = "lrclib",
        )
    }

    /** Backs both what the view model stores and what the resolver reads. */
    protected val stored = mutableMapOf<Long, UserLyricsEntity>()
    protected val deletedTracks = mutableSetOf<Long>()
    protected val userLyricsDao = mockk<UserLyricsDao> {
        coEvery { find(any()) } answers { stored[firstArg()] }
        coEvery { save(any(), any(), any(), any()) } answers { store(firstArg(), secondArg(), thirdArg(), arg(3)) }
        coEvery { replace(any(), any(), any(), any()) } answers { store(firstArg(), secondArg(), thirdArg(), arg(3)) }
        coEvery { clear(any()) } answers { stored.remove(firstArg<Long>()) }
        coEvery { clearIf(any(), any(), any()) } answers {
            val row = stored[firstArg()]?.takeIf { it.lyrics == secondArg<String>() && it.timed == thirdArg<Boolean>() }
            if (row == null) 0 else 1.also { stored.remove(row.trackId) }
        }
        coEvery { touch(any(), any()) } answers {
            stored.computeIfPresent(firstArg()) { _, row -> row.copy(savedAt = secondArg()) }
        }
    }
    protected val userLyrics = UserLyrics(userLyricsDao, parser, { 0L }, dispatcher)
    protected val relocatedFiles = RelocatedFiles()
    protected val trackRepository = mockk<TrackRepository> {
        coEvery { getByIds(listOf(TRACK.id)) } returns listOf(RENAMED_TRACK)
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    protected fun store(trackId: Long, lyrics: String, timed: Boolean, savedAt: Long): Boolean {
        if (trackId in deletedTracks) return false
        stored[trackId] = UserLyricsEntity(trackId, lyrics, timed, savedAt)
        return true
    }

    protected fun TestScope.loaded(storedOffsetMs: Long?): LyricsViewModel {
        coEvery { offsets.offsetOf(TRACK.id) } returns storedOffsetMs
        val preferences = mockk<UserPreferencesRepository> {
            every { lyricsPreferences } returns flowOf(LyricsPreferences())
        }
        val resolver =
            TrackLyricsResolver(userLyrics, localLyrics, lyricsExport, lyricsService, parser, preferences, dispatcher)
        val viewModel = LyricsViewModel(
            playbackManager = playbackManager,
            lyricsParser = parser,
            lyricsService = lyricsService,
            lyricsResolver = resolver,
            lyricsExport = lyricsExport,
            romanizer = LyricsRomanizer(null),
            userLyrics = userLyrics,
            relocatedFiles = relocatedFiles,
            trackRepository = trackRepository,
            offsets = offsets,
            preferences = mockk(relaxed = true),
            ioDispatcher = dispatcher,
        )
        // Lyrics are looked up only while collected.
        backgroundScope.launch { viewModel.lyricsLines.collect {} }
        backgroundScope.launch { viewModel.currentLineIndex.collect {} }
        testScheduler.advanceUntilIdle()
        return viewModel
    }

    protected companion object {
        const val POSITION_MS = 41_000L
        val TRACK = Track(
            id = 1,
            title = "Track",
            artist = "Artist",
            duration = 180_000,
            filePath = "/music/1.mp3",
            fileName = "1.mp3",
            fileSize = 1024,
        )
        val RENAMED_TRACK = TRACK.copy(filePath = "/music/Renamed.mp3", fileName = "Renamed.mp3")
        val NEXT_TRACK = TRACK.copy(id = 2, filePath = "/music/2.mp3", fileName = "2.mp3")
        val OTHER_TRACK = TRACK.copy(id = 3, filePath = "/music/3.mp3", fileName = "3.mp3")
    }
}

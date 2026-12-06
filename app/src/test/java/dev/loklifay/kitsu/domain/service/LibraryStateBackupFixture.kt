package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository

/** A backup over every table of [database], the way the app wires it. */
internal fun libraryStateBackup(database: KitsuDatabase, preferences: UserPreferencesRepository) = LibraryStateBackup(
    transactions = RoomTransactionRunner(database),
    trackDao = database.trackDao(),
    trackStatsDao = database.trackStatsDao(),
    historyDao = database.playbackHistoryDao(),
    bookmarkDao = database.bookmarkDao(),
    lyricsOffsetDao = database.lyricsOffsetDao(),
    userLyricsDao = database.userLyricsDao(),
    deviceProfileDao = database.deviceProfileDao(),
    eqPresetDao = database.eqPresetDao(),
    queueDao = database.queueDao(),
    queues = QueueRepository(database.queueDao(), preferences),
    queueSources = QueueSourceRepository(database.queueSourceDao()),
    portableSources = PortableSources(
        folderDao = database.folderDao(),
        albumDao = database.albumDao(),
        artistDao = database.artistDao(),
        playlistDao = database.playlistDao(),
    ),
    graphWriter = LibraryGraphWriter(
        trackDao = database.trackDao(),
        albumDao = database.albumDao(),
        artistDao = database.artistDao(),
        folderDao = database.folderDao(),
        playlistDao = database.playlistDao(),
        preferences = preferences,
        transactions = RoomTransactionRunner(database),
    ),
    preferences = preferences,
    radioStationDao = database.radioStationDao(),
    folderDao = database.folderDao(),
)

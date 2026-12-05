package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.PlaybackParameters
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.local.entity.RadioStationEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import dev.loklifay.kitsu.service.playback.decodeTrackParameters
import dev.loklifay.kitsu.service.playback.encodeTrackParameters
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Restore runs on a real database: it merges into existing rows, and history finds its track by exported index. */
@RunWith(RobolectricTestRunner::class)
class LibraryStateBackupTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var preferences: UserPreferencesRepository
    private var storedActiveQueueId = 0L
    private var storedTrackParameters = ""

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-state", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll(listOf(entity(NIGHTCALL, "Nightcall"), entity(ODD_LOOK, "Odd Look")))

        val activeId = slot<Long>()
        preferences = mockk(relaxed = true) {
            coEvery { readPreference(PreferenceKeys.ACTIVE_QUEUE_ID, 0L) } answers { storedActiveQueueId }
            coEvery { updatePreference(PreferenceKeys.ACTIVE_QUEUE_ID, capture(activeId)) } answers {
                storedActiveQueueId = activeId.captured
            }
            coEvery { readPreference(PreferenceKeys.TRACK_PLAYBACK_PARAMS, "") } answers { storedTrackParameters }
            val parameters = slot<String>()
            coEvery { updatePreference(PreferenceKeys.TRACK_PLAYBACK_PARAMS, capture(parameters)) } answers {
                storedTrackParameters = parameters.captured
            }
        }
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `everything a listener accumulated survives the round trip`() = runTest {
        val source = backup()
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 7, lastPlayedAt = 100L)))
        database.trackDao().setFavorite(ODD_LOOK, true)
        database.bookmarkDao().insert(AudioBookmarkEntity(trackId = NIGHTCALL, positionMs = 42_000, label = "solo"))
        database.playbackHistoryDao().insertAll(
            listOf(PlaybackHistoryEntity(trackId = NIGHTCALL, playedAt = 100L, durationPlayed = 60L)),
        )
        database.deviceProfileDao().insert(
            DeviceProfileEntity(
                name = "XM4",
                deviceAddress = "AA:BB",
                eqPreset = "Rock",
                eqMode = "parametric",
                parametricBands = """[{"frequencyHz":80,"gainMb":-450,"q":0.7,"shape":"LOW_SHELF"}]""",
                monoOutput = true,
                balance = -40,
                outputGain = 70,
                crossfeed = "chu_moy",
                playbackSpeed = 125,
                bluetoothDelayMs = -150,
                outputMode = "pure",
                replayGainMode = "album",
                allowsCrossfade = false,
                processingOutput = "shaped_16",
            ),
        )

        val exported = source.collect(library())

        assertEquals(2, exported.tracks.size)
        assertEquals(1, exported.history.size)
        assertEquals(1, exported.audioProfiles.size)
        assertEquals(listOf("solo"), exported.tracks.flatMap { it.bookmarks }.map { it.label })

        wipe()
        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(2, counts.tracks)
        assertEquals(0, counts.missing)
        assertEquals(1, counts.favourites)
        assertEquals(1, counts.listens)
        assertEquals(1, counts.bookmarks)
        assertEquals(1, counts.profiles)
        assertEquals(7, database.trackStatsDao().getByTrackId(NIGHTCALL)?.playCount)
        assertEquals(true, database.trackDao().getTrackById(ODD_LOOK)?.isFavorite)
        val profile = database.deviceProfileDao().getProfileByAddress("AA:BB")
        assertEquals("Rock", profile?.eqPreset)
        // The curve and the per-output numbers travel too, or a new phone loses how it sounded.
        assertEquals("parametric", profile?.eqMode)
        assertEquals(true, profile?.monoOutput)
        assertEquals(-40, profile?.balance)
        assertEquals(70, profile?.outputGain)
        assertEquals("chu_moy", profile?.crossfeed)
        assertEquals(125, profile?.playbackSpeed)
        assertEquals(-150, profile?.bluetoothDelayMs)
        assertEquals("pure", profile?.outputMode)
        assertEquals("album", profile?.replayGainMode)
        assertEquals(false, profile?.allowsCrossfade)
        assertEquals("shaped_16", profile?.processingOutput)
        assertEquals(1, decodeParametricBands(profile?.parametricBands.orEmpty()).size)
    }

    /** A named curve is user data like any other, and a new phone has to sound the same. */
    @Test
    fun `saved presets travel with the backup`() = runTest {
        database.eqPresetDao().upsert(
            EqPresetEntity(
                name = "Мои наушники",
                bandLevels = "[100,0,0,0,0,0,0,0,0,-200]",
                parametricBands = """[{"frequencyHz":80,"gainMb":300,"q":1.0,"shape":"PEAKING"}]""",
                source = EqPresetEntity.SOURCE_AUTOEQ,
            ),
        )

        val exported = backup().collect(library())
        assertEquals(1, exported.eqPresets.size)

        wipe()
        database.eqPresetDao().deleteByName("Мои наушники")
        backup().restore(exported, matcherOf(NIGHTCALL))

        val restored = database.eqPresetDao().getByName("Мои наушники")
        assertEquals("[100,0,0,0,0,0,0,0,0,-200]", restored?.bandLevels)
        assertEquals(1, decodeParametricBands(restored?.parametricBands.orEmpty()).size)
        assertEquals(EqPresetEntity.SOURCE_AUTOEQ, restored?.source)
    }

    /** A preset already on the device is the one being listened to; a restore must not replace it. */
    @Test
    fun `a preset that already exists is left alone`() = runTest {
        database.eqPresetDao().upsert(
            EqPresetEntity(name = "Мои наушники", bandLevels = "[0,0,0,0,0,0,0,0,0,0]", parametricBands = "[]"),
        )
        val exported = backup().collect(library())
        database.eqPresetDao().upsert(
            EqPresetEntity(name = "Мои наушники", bandLevels = "[500,0,0,0,0,0,0,0,0,0]", parametricBands = "[]"),
        )

        backup().restore(exported, matcherOf(NIGHTCALL))

        assertEquals("[500,0,0,0,0,0,0,0,0,0]", database.eqPresetDao().getByName("Мои наушники")?.bandLevels)
    }

    @Test
    fun `queues come back with their tracks, their place, their origin and their icon`() = runTest {
        val source = backup()
        val albumId = database.albumDao().insertRow(AlbumEntity(name = "OutRun", artist = "Kavinsky"))
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0, icon = "car"))
        database.queueDao().replaceTracks(queueId, listOf(ODD_LOOK, NIGHTCALL).map(::QueueRow))
        database.queueDao().savePosition(queueId, index = 1, positionMs = 4_000)
        database.queueDao().saveSource(queueId, PlaybackSource.album(albumId).encode())

        val exported = source.collect(library())
        assertEquals(listOf("Car"), exported.queues.map { it.name })

        // Another device: the same album under another id.
        database.albumDao().deleteOrphans()
        val localAlbumId = database.albumDao().insertRow(AlbumEntity(name = "OutRun", artist = "Kavinsky"))
        database.queueDao().setDeleted(queueId, true)
        database.queueDao().purge(queueId)
        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(1, counts.queues)
        val restoredId = database.queueDao().getAll().single { it.name == "Car" }.id
        assertEquals(listOf(ODD_LOOK, NIGHTCALL), database.queueDao().trackIdsOf(restoredId))
        assertEquals(1, database.queueDao().stateOf(restoredId)?.currentIndex)
        assertTrue(localAlbumId != albumId)
        assertEquals(
            PlaybackSource.album(localAlbumId).encode(),
            database.queueDao().stateOf(restoredId)?.playbackSource,
        )
        assertEquals("car", database.queueDao().getById(restoredId)?.icon)
    }

    @Test
    fun `a source from an older file that names a row id plays from the library`() = runTest {
        val exported = LibraryStateExport(
            tracks = listOf(TrackStateExport(domainTrack(NIGHTCALL).toPlaylistTrackExport())),
            queues = listOf(
                QueueExport(name = "Old", tracks = listOf(0), playbackSource = "ALBUM 7 "),
                QueueExport(name = "Genre", tracks = listOf(0), playbackSource = "GENRE 0 Synthwave"),
            ),
        )

        backup().restore(exported, matcherOf(NIGHTCALL))

        val sources = database.queueDao().getAll().associate { queue ->
            queue.name to database.queueDao().stateOf(queue.id)?.playbackSource
        }
        assertEquals(PlaybackSource.Library.encode(), sources["Old"])
        assertEquals("GENRE 0 Synthwave", sources["Genre"])
    }

    /** A long queue is a window over its source lists; a backup of the window alone would lose the rest. */
    @Test
    fun `a long queue comes back whole, with its order, its places and the gaps of deleted tracks`() = runTest {
        val sources = QueueSourceRepository(database.queueSourceDao())
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        sources.putStoredSourceList(
            queueId,
            StoredSourceList(
                generation = GENERATION,
                trackIds = longArrayOf(NIGHTCALL, DELETED, ODD_LOOK),
                seed = SEED,
                window = SourceWindow(remaining = 1, earlier = 0),
                source = PlaybackSource.genre("Synthwave").encode(),
            ),
        )
        database.queueDao().replaceTracks(
            queueId,
            listOf(QueueRow(NIGHTCALL, sourcePosition = 0, sourceGeneration = GENERATION), QueueRow(ODD_LOOK)),
        )

        val exported = backup().collect(library())
        database.queueDao().setDeleted(queueId, true)
        database.queueDao().purge(queueId)
        backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        val restoredId = database.queueDao().getAll().single { it.name == "Car" }.id
        val list = sources.storedSourceListsOf(restoredId).single()
        assertEquals(listOf(NIGHTCALL, 0L, ODD_LOOK), list.trackIds.toList())
        assertEquals(SEED, list.seed)
        assertEquals(1, list.window.remaining)
        assertEquals(PlaybackSource.genre("Synthwave").encode(), list.source)
        assertEquals(
            listOf(QueueRow(NIGHTCALL, sourcePosition = 0, sourceGeneration = list.generation), QueueRow(ODD_LOOK)),
            database.queueDao().rowsOf(restoredId),
        )
    }

    @Test
    fun `empty named queues come back from a backup that carries no tracks`() = runTest {
        database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0, icon = "car"))
        storedActiveQueueId = database.queueDao().insert(QueueEntity(name = "Gym", sortOrder = 1, icon = "gym"))
        val exported = backup().collect(emptyList())
        assertTrue(exported.tracks.isEmpty())
        database.queueDao().getAll().forEach {
            database.queueDao().setDeleted(it.id, true)
            database.queueDao().purge(it.id)
        }

        val counts = backup().restore(exported, matcherOf())

        assertEquals(2, counts.queues)
        val restored = database.queueDao().getAll()
        assertEquals(listOf("Car" to "car", "Gym" to "gym"), restored.map { it.name to it.icon })
        assertEquals(restored.single { it.name == "Gym" }.id, counts.activeQueueId)
    }

    @Test
    fun `a queue write leaves out a track deleted since it was read`() = runTest {
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))

        database.queueDao().replaceTracks(queueId, listOf(NIGHTCALL, DELETED, ODD_LOOK).map(::QueueRow))

        assertEquals(listOf(NIGHTCALL, ODD_LOOK), database.queueDao().trackIdsOf(queueId))
    }

    @Test
    fun `radio stations and hidden folders survive a reset`() = runTest {
        database.radioStationDao().insert(RadioStationEntity(name = "FIP", url = "https://fip.example/stream"))
        val folderId = database.folderDao().insert(FolderEntity(path = "/music/podcasts", name = "podcasts"))
        database.folderDao().setHidden(folderId, true)
        val exported = backup().collect(library())
        database.radioStationDao().getAllOnce().forEach {
            database.radioStationDao().setDeleted(it.id, true)
            database.radioStationDao().purge(it.id)
        }
        database.folderDao().setHidden(folderId, false)

        backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))
        backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(listOf("FIP"), database.radioStationDao().getAllOnce().map { it.name })
        assertEquals(true, database.folderDao().getByPath("/music/podcasts")?.isHidden)
    }

    @Test
    fun `a queue this device already has is not restored twice`() = runTest {
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        database.queueDao().replaceTracks(queueId, listOf(ODD_LOOK).map(::QueueRow))
        val exported = backup().collect(library())

        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(0, counts.queues)
        assertEquals(1, database.queueDao().getAll().size)
    }

    /** Two queues alike in name and window, apart in what their source lists hold, are two queues. */
    @Test
    fun `a queue with the same window but other source lists is restored`() = runTest {
        val sources = QueueSourceRepository(database.queueSourceDao())
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        database.queueDao().replaceTracks(queueId, listOf(ODD_LOOK).map(::QueueRow))
        val exported = backup().collect(library())
        sources.putStoredSourceList(
            queueId,
            StoredSourceList(GENERATION, longArrayOf(NIGHTCALL), SEED, SourceWindow(0, 0), ""),
        )

        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(1, counts.queues)
    }

    /** Row ids differ between devices: the speed kept for a track follows the track, not its id. */
    @Test
    fun `a track's own speed follows the track and the playing queue comes back as the one to play`() = runTest {
        storedTrackParameters = encodeTrackParameters(mapOf(NIGHTCALL to PlaybackParameters(1.25f, 0.9f)))
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        database.queueDao().replaceTracks(queueId, listOf(ODD_LOOK).map(::QueueRow))
        storedActiveQueueId = queueId
        val exported = backup().collect(library())
        storedTrackParameters = ""
        database.queueDao().setDeleted(queueId, true)
        database.queueDao().purge(queueId)

        // On the other device Nightcall has the id Odd Look had here.
        val elsewhere = exported.copy(
            tracks = exported.tracks.map { state ->
                state.copy(track = domainTrack(swap(state.track.filePath)).toPlaylistTrackExport())
            },
        )
        val counts = backup().restore(elsewhere, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(mapOf(ODD_LOOK to PlaybackParameters(1.25f, 0.9f)), counts.trackParameters)
        // DataStore is no part of the transaction: they are stored with the settings, after it.
        assertEquals("", storedTrackParameters)
        assertEquals(database.queueDao().getAll().single { it.name == "Car" }.id, counts.activeQueueId)
    }

    @Test
    fun `a speed already kept on this device wins over the imported one`() {
        val prefs = emptyPreferences().toMutablePreferences().apply {
            this[PreferenceKeys.TRACK_PLAYBACK_PARAMS] =
                encodeTrackParameters(mapOf(NIGHTCALL to PlaybackParameters(0.8f, 1f)))
        }

        prefs.withTrackParameters(
            mapOf(NIGHTCALL to PlaybackParameters(1.25f, 1f), ODD_LOOK to PlaybackParameters(1.5f, 1f)),
        )

        assertEquals(
            mapOf(NIGHTCALL to PlaybackParameters(0.8f, 1f), ODD_LOOK to PlaybackParameters(1.5f, 1f)),
            decodeTrackParameters(prefs[PreferenceKeys.TRACK_PLAYBACK_PARAMS].orEmpty()),
        )
    }

    @Test
    fun `a track carried only by a queue gets no counters row`() = runTest {
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        database.queueDao().replaceTracks(queueId, listOf(ODD_LOOK).map(::QueueRow))
        val exported = backup().collect(library())

        database.queueDao().setDeleted(queueId, true)
        database.queueDao().purge(queueId)
        backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertTrue(database.trackStatsDao().getAll().isEmpty())
    }

    @Test
    fun `a listen finds the right track through its index`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(ODD_LOOK, playCount = 1)))
        database.playbackHistoryDao().insertAll(
            listOf(PlaybackHistoryEntity(trackId = ODD_LOOK, playedAt = 555L, durationPlayed = 90L)),
        )
        val exported = backup().collect(library())

        wipe()
        backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        val restored = database.playbackHistoryDao().getAllForBackup()
        assertEquals(listOf(ODD_LOOK), restored.map { it.trackId })
        assertEquals(listOf(555L), restored.map { it.playedAt })
    }

    @Test
    fun `a restore never lowers what the device already counted`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 2, lastPlayedAt = 10L)))
        val exported = backup().collect(library())
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 9, lastPlayedAt = 99L)))

        backup().restore(exported, matcherOf(NIGHTCALL))

        val stats = database.trackStatsDao().getByTrackId(NIGHTCALL)
        assertEquals(9, stats?.playCount)
        assertEquals(99L, stats?.lastPlayedAt)
    }

    /** Two copies of a song in the old library, one file here: their counters fold, they never overwrite. */
    @Test
    fun `two copies landing on one track keep the larger count and the later play in either order`() = runTest {
        val often = copyOfNightcall("/old/a/1.mp3", playCount = 100, lastPlayedAt = 10L)
        val seldom = copyOfNightcall("/old/b/1.mp3", playCount = 2, lastPlayedAt = 50L)

        for (copies in listOf(listOf(often, seldom), listOf(seldom, often))) {
            wipe()
            val counts = backup().restore(LibraryStateExport(tracks = copies), matcherOf(NIGHTCALL, ODD_LOOK))

            val stats = database.trackStatsDao().getByTrackId(NIGHTCALL)
            assertEquals(100, stats?.playCount)
            assertEquals(50L, stats?.lastPlayedAt)
            assertEquals(1, counts.tracks)
            assertEquals(1, counts.favourites)
        }
    }

    @Test
    fun `two copies landing on one track never lower what the device already counted`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 300, lastPlayedAt = 999L)))
        val copies = listOf(
            copyOfNightcall("/old/a/1.mp3", playCount = 100, lastPlayedAt = 10L),
            copyOfNightcall("/old/b/1.mp3", playCount = 2, lastPlayedAt = 50L),
        )

        backup().restore(LibraryStateExport(tracks = copies), matcherOf(NIGHTCALL, ODD_LOOK))
        backup().restore(LibraryStateExport(tracks = copies), matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(
            listOf(TrackStatsEntity(NIGHTCALL, playCount = 300, lastPlayedAt = 999L)),
            database.trackStatsDao().getAll(),
        )
    }

    @Test
    fun `two copies landing on one track take this device's resume point, else the first copy that has one`() =
        runTest {
            val copies = listOf(
                copyOfNightcall("/old/a/1.mp3", playCount = 1, lastPlayedAt = 10L),
                copyOfNightcall("/old/b/1.mp3", playCount = 1, lastPlayedAt = 10L, savedPosition = 40_000),
                copyOfNightcall("/old/c/1.mp3", playCount = 1, lastPlayedAt = 10L, savedPosition = 70_000),
            )

            backup().restore(LibraryStateExport(tracks = copies), matcherOf(NIGHTCALL, ODD_LOOK))
            assertEquals(40_000L, database.trackStatsDao().getByTrackId(NIGHTCALL)?.savedPosition)

            database.trackStatsDao().upsertAll(
                listOf(TrackStatsEntity(NIGHTCALL, playCount = 1, savedPosition = 5_000)),
            )
            backup().restore(LibraryStateExport(tracks = copies), matcherOf(NIGHTCALL, ODD_LOOK))
            assertEquals(5_000L, database.trackStatsDao().getByTrackId(NIGHTCALL)?.savedPosition)
        }

    @Test
    fun `importing the same file twice adds nothing the second time`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 1)))
        database.bookmarkDao().insert(AudioBookmarkEntity(trackId = NIGHTCALL, positionMs = 42_000))
        database.playbackHistoryDao().insertAll(listOf(PlaybackHistoryEntity(trackId = NIGHTCALL, playedAt = 7L)))
        val exported = backup().collect(library())

        val second = backup().restore(exported, matcherOf(NIGHTCALL))

        assertEquals(0, second.listens)
        assertEquals(0, second.bookmarks)
        assertEquals(1, database.playbackHistoryDao().getAllForBackup().size)
        assertEquals(1, database.bookmarkDao().getAll().size)
    }

    @Test
    fun `a track the library does not have is counted as missing`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(NIGHTCALL, playCount = 3)))
        val exported = backup().collect(library())
        wipe()

        val counts = backup().restore(exported, matcherOf())

        assertEquals(0, counts.tracks)
        assertEquals(1, counts.missing)
        assertTrue(database.trackStatsDao().getAll().isEmpty())
    }

    @Test
    fun `a track that shares only its names with one here at another length is counted as missing`() = runTest {
        val shortEdit = PlaylistTrackExport(
            filePath = "/old/nightcall-edit.mp3",
            title = "Nightcall",
            artist = "Kavinsky",
            durationMs = 30_000,
        )
        val exported = LibraryStateExport(tracks = listOf(TrackStateExport(shortEdit, playCount = 5)))

        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(0, counts.tracks)
        assertEquals(1, counts.missing)
        assertNull(database.trackStatsDao().getByTrackId(NIGHTCALL))
    }

    @Test
    fun `a hidden track keeps its state and comes back hidden`() = runTest {
        database.trackDao().setHidden(listOf(ODD_LOOK), true)
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(ODD_LOOK, playCount = 4)))
        val exported = backup().collect(library())

        wipe()
        database.trackDao().setHidden(listOf(ODD_LOOK), false)
        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(1, counts.hidden)
        assertEquals(true, database.trackDao().getTrackById(ODD_LOOK)?.isHidden)
        assertEquals(4, database.trackStatsDao().getByTrackId(ODD_LOOK)?.playCount)
    }

    @Test
    fun `a queue that lost a track keeps its place on the track that was playing`() = runTest {
        val queueId = database.queueDao().insert(QueueEntity(name = "Car", sortOrder = 0))
        database.queueDao().replaceTracks(queueId, listOf(NIGHTCALL, ODD_LOOK).map(::QueueRow))
        database.queueDao().savePosition(queueId, index = 1, positionMs = 4_000)
        val exported = backup().collect(library())

        database.queueDao().setDeleted(queueId, true)
        database.queueDao().purge(queueId)
        backup().restore(exported, matcherOf(ODD_LOOK))

        val restoredId = database.queueDao().getAll().single { it.name == "Car" }.id
        assertEquals(listOf(ODD_LOOK), database.queueDao().trackIdsOf(restoredId))
        assertEquals(0, database.queueDao().stateOf(restoredId)?.currentIndex)
        assertEquals(4_000L, database.queueDao().stateOf(restoredId)?.positionMs)
    }

    /** An offset set by ear belongs to the listener; one already on this device was set by ear here. */
    @Test
    fun `a lyrics offset travels and never overrides the one already set`() = runTest {
        database.lyricsOffsetDao().save(NIGHTCALL, 1_200)
        database.lyricsOffsetDao().save(ODD_LOOK, -300)
        val exported = backup().collect(library())
        assertEquals(listOf(1_200L, -300L), exported.tracks.map { it.lyricsOffsetMs })

        database.lyricsOffsetDao().clear(NIGHTCALL)
        database.lyricsOffsetDao().save(ODD_LOOK, 500)
        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(setOf(NIGHTCALL), counts.lyricsTrackIds)
        assertEquals(1_200L, database.lyricsOffsetDao().offsetOf(NIGHTCALL))
        assertEquals(500L, database.lyricsOffsetDao().offsetOf(ODD_LOOK))
        assertTrue(database.trackStatsDao().getAll().isEmpty())
    }

    @Test
    fun `the user's own lyrics travel and never replace a version made on this device`() = runTest {
        database.userLyricsDao().save(NIGHTCALL, "[00:10.00] Мой текст", timed = true, savedAt = 1L)
        database.userLyricsDao().save(ODD_LOOK, "Старый", timed = false, savedAt = 1L)
        val exported = backup().collect(library())

        database.userLyricsDao().clear(NIGHTCALL)
        database.userLyricsDao().save(ODD_LOOK, "Новый", timed = false, savedAt = 1L)
        val counts = backup().restore(exported, matcherOf(NIGHTCALL, ODD_LOOK))

        assertEquals(setOf(NIGHTCALL), counts.lyricsTrackIds)
        assertEquals("[00:10.00] Мой текст", database.userLyricsDao().find(NIGHTCALL)?.lyrics)
        assertEquals(true, database.userLyricsDao().find(NIGHTCALL)?.timed)
        // Kept as it was, so a newer .lrc on the new phone is still told apart from the user's version.
        assertEquals(1L, database.userLyricsDao().find(NIGHTCALL)?.savedAt)
        assertEquals("Новый", database.userLyricsDao().find(ODD_LOOK)?.lyrics)
    }

    /** The state tables only; the tracks stay so the matcher can find them again. */
    private suspend fun wipe() {
        database.playbackHistoryDao().deleteAll()
        database.trackStatsDao().deleteAll()
        database.bookmarkDao().getAll().forEach { database.bookmarkDao().delete(it) }
        database.deviceProfileDao().getAllProfilesList().forEach { database.deviceProfileDao().delete(it) }
        database.trackDao().setFavorite(ODD_LOOK, false)
    }

    private fun backup() = LibraryStateBackup(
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

    /** A matcher over a library holding exactly [trackIds]; anything else reads as missing. */
    private fun matcherOf(vararg trackIds: Long) = TrackMatcher(trackIds.map(::domainTrack))

    private suspend fun library(): List<Track> = listOf(NIGHTCALL, ODD_LOOK).map { id ->
        val stored = requireNotNull(database.trackDao().getTrackById(id))
        domainTrack(id).copy(isFavorite = stored.isFavorite, isHidden = stored.isHidden)
    }

    private fun entity(id: Long, title: String) = TrackEntity(
        id = id,
        title = title,
        artist = "Kavinsky",
        duration = 180_000,
        filePath = path(id),
        fileName = "$id.mp3",
        fileSize = 1024,
    )

    private fun domainTrack(id: Long) = Track(
        id = id,
        title = if (id == NIGHTCALL) "Nightcall" else "Odd Look",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = path(id),
        fileName = "$id.mp3",
        fileSize = 1024,
    )

    /** Nightcall as another library held it at [oldPath]: only its file name is the same here. */
    private fun copyOfNightcall(oldPath: String, playCount: Int, lastPlayedAt: Long, savedPosition: Long = 0) =
        TrackStateExport(
            track = domainTrack(NIGHTCALL).copy(filePath = oldPath).toPlaylistTrackExport(),
            favorite = true,
            playCount = playCount,
            lastPlayedAt = lastPlayedAt,
            savedPosition = savedPosition,
        )

    private fun path(id: Long) = "/music/$id.mp3"

    private fun swap(path: String) = if (path == path(NIGHTCALL)) ODD_LOOK else NIGHTCALL

    private companion object {
        const val NIGHTCALL = 1L
        const val ODD_LOOK = 2L
        const val DELETED = 99L
        const val GENERATION = 7L
        const val SEED = 42L
    }
}

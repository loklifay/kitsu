package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.domain.model.SystemPlaylistCounts
import dev.loklifay.kitsu.domain.model.TrackSortMode
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Counts computed in SQL agree with the lists themselves: hidden tracks never count. */
@RunWith(RobolectricTestRunner::class)
class LibraryCountQueriesTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-counts", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll((1L..3L).map(::track))
        database.trackDao().setHidden(listOf(HIDDEN), true)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a playlist's count and duration leave hidden tracks out`() = runTest {
        val playlistId = database.playlistDao().insert(PlaylistEntity(name = "Road"))
        database.playlistDao().addTracksToPlaylist(
            (1L..3L).mapIndexed { position, id ->
                PlaylistTrackEntity(playlistId = playlistId, trackId = id, position = position)
            },
        )

        database.playlistDao().refreshCounts(playlistId)

        val playlist = requireNotNull(database.playlistDao().getByIdOnce(playlistId))
        assertEquals(2, playlist.trackCount)
        assertEquals(2 * DURATION, playlist.totalDuration)
    }

    @Test
    fun `a quiet refresh leaves updated_at alone`() = runTest {
        val playlistId = database.playlistDao().insert(PlaylistEntity(name = "Smart", updatedAt = 5L))

        database.playlistDao().refreshCountsQuietly(playlistId)

        assertEquals(5L, database.playlistDao().getByIdOnce(playlistId)?.updatedAt)
    }

    @Test
    fun `the system playlist counts match what their lists would hold`() = runTest {
        (1L..3L).forEach { database.trackDao().setFavorite(it, true) }
        database.playbackHistoryDao().insertAll(
            listOf(1L, 1L, HIDDEN).map { PlaybackHistoryEntity(trackId = it, playedAt = 100L) },
        )
        database.trackStatsDao().upsertAll(
            listOf(TrackStatsEntity(1L, playCount = 2), TrackStatsEntity(HIDDEN, playCount = 5)),
        )

        assertEquals(
            SystemPlaylistCounts(favorites = 2, recentlyPlayed = 1, mostPlayed = 1, recentlyAdded = 2),
            database.trackDao().observeSystemPlaylistCounts(recentlyAddedSince = 0L).first(),
        )
        val addedCountedOff = database.trackDao().observeSystemPlaylistCounts(recentlyAddedSince = null).first()
        assertEquals(0, addedCountedOff.recentlyAdded)
    }

    @Test
    fun `listens kept for statistics alone are neither listed nor counted as recent, nor lift a track`() = runTest {
        database.playbackHistoryDao().insertAll(
            listOf(
                PlaybackHistoryEntity(trackId = 1L, playedAt = 100L),
                PlaybackHistoryEntity(trackId = 3L, playedAt = 200L),
                PlaybackHistoryEntity(trackId = 1L, playedAt = 300L, inHistory = false),
            ),
        )
        assertEquals(listOf(3L, 1L), database.trackDao().getRecentlyPlayed().first().map { it.track.id })

        database.playbackHistoryDao().deleteOlderThan(300L)

        assertEquals(emptyList<Long>(), database.trackDao().getRecentlyPlayed().first().map { it.track.id })
        val counts = database.trackDao().observeSystemPlaylistCounts(recentlyAddedSince = null).first()
        assertEquals(0, counts.recentlyPlayed)
    }

    @Test
    fun `a limited list takes the newest additions`() = runTest {
        val newest = database.trackDao().getRecentlyAdded(since = 0L, limit = 1).first()

        assertEquals(listOf(3L), newest.map { it.id })
    }

    @Test
    fun `the substring fallback searches only the column a prefix named`() = runTest {
        val byArtist = database.trackDao().searchGlob("*kavinsky*", limit = 10, scope = "artist")
        val byTitle = database.trackDao().searchGlob("*kavinsky*", limit = 10, scope = "title")

        assertEquals(listOf(1L, 3L), byArtist.map { it.id }.sorted())
        assertEquals(emptyList<Long>(), byTitle.map { it.id })
    }

    @Test
    fun `the Wi-Fi list applies the duration filters and hides hidden rows unless asked`() = runTest {
        val dao = database.trackDao()

        suspend fun all(hidden: Boolean, min: Long, max: Long) =
            dao.getTracksInDurationRangePage(hidden, min, max, afterKey = "", afterId = -1, limit = 10).map { it.id }

        assertEquals(listOf(1L, 3L), all(false, 0L, 0L))
        assertEquals(listOf(1L, 2L, 3L), all(true, 0L, 0L))
        assertEquals(emptyList<Long>(), all(true, DURATION + 1, 0L))
        assertEquals(emptyList<Long>(), all(true, 0L, DURATION - 1))
        assertEquals(3, dao.countTracksInDurationRange(true, 0L, 0L))
    }

    @Test
    fun `the Wi-Fi list's pages follow on from the cursor, equal titles included`() = runTest {
        val dao = database.trackDao()
        dao.insertAll((10L..14L).map { track(it).copy(title = "Same") })
        val pages = mutableListOf<List<Long>>()
        var afterKey = ""
        var afterId = -1L
        while (true) {
            val page = dao.getTracksInDurationRangePage(true, 0L, 0L, afterKey, afterId, limit = 2)
            if (page.isEmpty()) break
            pages += page.map { it.id }
            afterKey = page.last().titleKey
            afterId = page.last().id
        }

        val ids = pages.flatten()
        assertEquals(ids.distinct(), ids)
        assertEquals(setOf(1L, 2L, 3L, 10L, 11L, 12L, 13L, 14L), ids.toSet())
        assertEquals(listOf(10L, 11L, 12L, 13L, 14L), ids.filter { it >= 10 })
    }

    @Test
    fun `a track hidden from the library leaves the all-tracks list and its count but not its folder`() = runTest {
        val dao = database.trackDao()
        dao.setHiddenFromLibrary(listOf(1L), true)

        assertEquals(listOf(3L), dao.observeOrder(TITLE_ORDER).first().map { it.id })
        assertEquals(1, dao.getLibraryTrackCount().first())
        assertEquals(2, dao.getTrackCount().first())
        assertEquals(listOf(3L), dao.getLibraryTracksList().map { it.id })
        assertEquals(listOf(1L, 3L), dao.searchGlob("*kavinsky*", limit = 10, scope = "artist").map { it.id }.sorted())
        assertEquals(listOf(1L), database.hiddenTrackDao().observeHiddenFromLibrary(glob = null).first().map { it.id })
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "kavinsky",
        duration = DURATION,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
        dateAdded = id,
    )

    private companion object {
        const val HIDDEN = 2L
        const val DURATION = 180_000L
    }
}

private val TITLE_ORDER = LibrarySortSql.trackOrder(TrackSortMode.TITLE, descending = false, filter = "")

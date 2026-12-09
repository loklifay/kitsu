package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.PlaylistTrackSort
import dev.loklifay.kitsu.domain.model.SortDirection
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A regular playlist's screen reads its entries as an order sorted and narrowed in SQL, the way the
 * library's lists are: text by the folded sort keys, equal keys in the stored order either way.
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistEntryOrderTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var playlists: PlaylistRepositoryImpl
    private lateinit var orders: TrackOrderRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-playlist-order", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        playlists = PlaylistRepositoryImpl(database.playlistDao(), RoomTransactionRunner(database), database.trackDao())
        orders = TrackOrderRepositoryImpl(database.trackDao(), mockk(relaxed = true), mockk())
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `titles order regardless of case, Ё and accents`() = runTest {
        val titles = listOf("ёлка", "Звезда", "Ель", "élan", "Алиса", "Zebra")
        val id = playlistOf(titles.mapIndexed { index, title -> track(index + 1L, title) })

        val order = orders.observePlaylistEntries(id, PlaylistTrackOrder(PlaylistTrackSort.TITLE)).first()

        assertEquals(listOf(4L, 6L, 5L, 1L, 3L, 2L), order.ids.toList())
    }

    @Test
    fun `equal keys keep the stored order in both directions`() = runTest {
        val id = playlistOf(listOf(track(1, "Кино"), track(2, "Аквариум"), track(3, "КИНО")))

        val descending = PlaylistTrackOrder(PlaylistTrackSort.TITLE, SortDirection.DESCENDING)

        assertEquals(listOf(1L, 3L, 2L), orders.observePlaylistEntries(id, descending).first().ids.toList())
        assertEquals(
            listOf(2L, 1L, 3L),
            orders.observePlaylistEntries(id, PlaylistTrackOrder(PlaylistTrackSort.TITLE)).first().ids.toList(),
        )
    }

    @Test
    fun `a track without an album sorts first by album, as a blank key`() = runTest {
        val id = playlistOf(listOf(track(1, "A", album = "Zeta"), track(2, "B"), track(3, "C", album = "Alpha")))

        val order = orders.observePlaylistEntries(id, PlaylistTrackOrder(PlaylistTrackSort.ALBUM)).first()

        assertEquals(listOf(2L, 3L, 1L), order.ids.toList())
    }

    @Test
    fun `the stored order holds a track twice, hides hidden tracks and sums what it shows`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "One"), track(2, "Two"), track(3, "Three")))
        val id = playlists.createPlaylist("Road trip")
        val entries = playlists.addTracksToPlaylist(id, listOf(2L, 1L, 3L, 2L))
        database.trackDao().setHidden(listOf(3L), true)

        val order = orders.observePlaylistEntries(id, PlaylistTrackOrder()).first()

        assertEquals(listOf(2L, 1L, 2L), order.ids.toList())
        assertArrayEquals(longArrayOf(entries[0], entries[1], entries[3]), order.entryIds)
        assertEquals(3 * DURATION, order.totalDurationMs)
    }

    @Test
    fun `the search narrows by title, artist and album, ignoring case and Ё`() = runTest {
        val id = playlistOf(
            listOf(
                track(1, "Ёлочка"),
                track(2, "Other", artist = "Елена"),
                track(3, "Third", album = "ЕЛЬ"),
                track(4, "Nothing"),
            ),
        )

        val order = orders.observePlaylistEntries(id, PlaylistTrackOrder(), filter = "ел").first()

        assertEquals(listOf(1L, 2L, 3L), order.ids.toList())
    }

    @Test
    fun `a deleted playlist shows nothing`() = runTest {
        val id = playlistOf(listOf(track(1, "One")))

        playlists.softDelete(id)

        assertEquals(0, orders.observePlaylistEntries(id, PlaylistTrackOrder()).first().size)
    }

    private suspend fun playlistOf(tracks: List<TrackEntity>): Long {
        database.trackDao().insertAll(tracks)
        val id = playlists.createPlaylist("Road trip")
        playlists.addTracksToPlaylist(id, tracks.map { it.id })
        return id
    }

    private fun track(id: Long, title: String, artist: String = "Kavinsky", album: String? = null) = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        album = album,
        duration = DURATION,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    ).withSortKeys()

    private companion object {
        const val DURATION = 180_000L
    }
}

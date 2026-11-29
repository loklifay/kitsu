package dev.loklifay.kitsu.service.session

import android.app.Service
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The tree a car sees: a nested media id must resolve back to its parent, and a smart playlist is
 * refreshed before listing, or the car plays what its rules matched at the previous scan.
 */
@RunWith(RobolectricTestRunner::class)
class MediaBrowseTreeTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val service = mockk<Service> {
        every { getString(any()) } answers { context.getString(firstArg()) }
    }

    private val trackDao = mockk<TrackDao>()
    private val albumDao = mockk<AlbumDao>()
    private val artistDao = mockk<ArtistDao>()
    private val playlistDao = mockk<PlaylistDao>()
    private val playlistRepository = mockk<PlaylistRepository>(relaxed = true)
    private val playbackHistoryDao = mockk<PlaybackHistoryDao>()
    private val trackRepository = mockk<TrackRepository> {
        every { getComposersWithCount() } returns flowOf(emptyList())
    }
    private val trackOrders = mockk<TrackOrderRepository>()
    private val preferences = mockk<UserPreferencesRepository> {
        every { integrationPreferences } returns flowOf(IntegrationPreferences())
    }

    private val tree = MediaBrowseTree(
        service = service,
        items = BrowseItemFactory(service, preferences, CoroutineScope(Dispatchers.Unconfined)),
        trackDao = trackDao,
        albumDao = albumDao,
        artistDao = artistDao,
        playlistDao = playlistDao,
        playlistRepository = playlistRepository,
        playbackHistoryDao = playbackHistoryDao,
        trackRepository = trackRepository,
        trackOrders = trackOrders,
    )

    private suspend fun children(parentId: String) = tree.children(parentId, page = 0, pageSize = Int.MAX_VALUE)

    private fun track(id: Long, artist: String = "Artist") = TrackEntity(
        id = id,
        title = "Track $id",
        artist = artist,
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1_000L,
    )

    @Test
    fun `the root lists the six browsable sections`() = runTest {
        val children = children(MediaBrowseTree.BROWSE_ROOT)

        assertEquals(
            listOf(
                MediaBrowseTree.BROWSE_RECENTLY_PLAYED,
                MediaBrowseTree.BROWSE_FAVORITES,
                MediaBrowseTree.BROWSE_ALL_TRACKS,
                MediaBrowseTree.BROWSE_ALBUMS,
                MediaBrowseTree.BROWSE_ARTISTS,
                MediaBrowseTree.BROWSE_PLAYLISTS,
            ),
            children.map { it.mediaId },
        )
        assertTrue(children.all { it.mediaMetadata.isBrowsable == true })
    }

    @Test
    fun `composers appear once a tag names one, by sort name, and a name with a slash survives its id`() = runTest {
        every { trackRepository.getComposersWithCount() } returns flowOf(
            listOf(
                ComposerWithCount("Lennon/McCartney", sortName = null, trackCount = 2),
                ComposerWithCount("Johann Sebastian Bach", sortName = "Bach, Johann Sebastian", trackCount = 5),
            ),
        )
        every { trackOrders.observeComposer("Lennon/McCartney") } returns flowOf(TrackOrder(longArrayOf(41)))
        coEvery { trackOrders.rows(listOf(41L)) } returns listOf(track(41).toDomain())

        val root = children(MediaBrowseTree.BROWSE_ROOT).map { it.mediaId }
        val composers = children(MediaBrowseTree.BROWSE_COMPOSERS)
        val tracks = children(composers.last().mediaId)

        assertEquals(MediaBrowseTree.BROWSE_COMPOSERS, root[root.lastIndex - 1])
        assertEquals(
            listOf("Johann Sebastian Bach", "Lennon/McCartney"),
            composers.map { it.mediaMetadata.title.toString() },
        )
        assertEquals(listOf("41"), tracks.map { it.mediaId })
    }

    @Test
    fun `an album row is read back into the album it addresses`() = runTest {
        coEvery { trackDao.getTracksByAlbumIdPage(5, any(), any()) } returns listOf(track(11), track(12))

        val children = children("${MediaBrowseTree.BROWSE_ALBUMS}/5")

        assertEquals(listOf("11", "12"), children.map { it.mediaId })
        assertTrue(children.all { it.mediaMetadata.isPlayable == true })
    }

    @Test
    fun `a smart playlist is refreshed before its tracks are listed`() = runTest {
        coEvery { playlistDao.getByIdOnce(7) } returns PlaylistEntity(id = 7, name = "Smart", isSmart = true)
        coEvery { trackDao.getTracksByPlaylistIdPage(7, any(), any()) } returns listOf(track(21))

        children("${MediaBrowseTree.BROWSE_PLAYLISTS}/7")

        coVerify(exactly = 1) { playlistRepository.refreshSmartPlaylist(7) }
    }

    /** A car pages through a long playlist; re-running the rules per page would reshuffle its rows. */
    @Test
    fun `later pages of a smart playlist page the stored result`() = runTest {
        coEvery { playlistDao.getByIdOnce(7) } returns PlaylistEntity(id = 7, name = "Smart", isSmart = true)
        coEvery { trackDao.getTracksByPlaylistIdPage(7, any(), any()) } returns listOf(track(21), track(22))

        tree.children("${MediaBrowseTree.BROWSE_PLAYLISTS}/7", page = 1, pageSize = 1)

        coVerify(exactly = 0) { playlistRepository.refreshSmartPlaylist(any()) }
    }

    @Test
    fun `an ordinary playlist is listed as it stands`() = runTest {
        coEvery { playlistDao.getByIdOnce(8) } returns PlaylistEntity(id = 8, name = "Mine")
        coEvery { trackDao.getTracksByPlaylistIdPage(8, any(), any()) } returns listOf(track(31))

        children("${MediaBrowseTree.BROWSE_PLAYLISTS}/8")

        coVerify(exactly = 0) { playlistRepository.refreshSmartPlaylist(any()) }
    }

    @Test
    fun `an id that addresses nothing yields no children`() = runTest {
        assertTrue(children("albums/not-a-number").isEmpty())
        assertTrue(children("something-else").isEmpty())
    }

    @Test
    fun `a single item is looked up by its track id`() = runTest {
        coEvery { trackDao.getTrackById(42) } returns track(42)

        assertEquals("42", tree.item("42")?.mediaId)
        assertNull(tree.item("root"))
    }

    @Test
    fun `a track without an artist tag is named in the browse row`() = runTest {
        coEvery { trackDao.getFavoriteTracksPage(any(), any()) } returns listOf(track(51, artist = ""))

        val children = children(MediaBrowseTree.BROWSE_FAVORITES)

        assertEquals(context.getString(R.string.unknown_artist), children.single().mediaMetadata.artist)
    }

    @Test
    fun `the unknown artist is named in the artists list`() = runTest {
        coEvery { artistDao.getArtistsPage(any(), any()) } returns listOf(ArtistEntity(id = 3, name = ""))

        val children = children(MediaBrowseTree.BROWSE_ARTISTS)

        assertEquals(context.getString(R.string.unknown_artist), children.single().mediaMetadata.title)
    }

    /** Without the flag the car reads a missing key as "not a favorite" and can only ever add. */
    @Test
    fun `a browse row carries whether the track is a favorite`() = runTest {
        coEvery { trackDao.getFavoriteTracksPage(any(), any()) } returns listOf(track(52).copy(isFavorite = true))

        val extras = children(MediaBrowseTree.BROWSE_FAVORITES).single().mediaMetadata.extras

        assertTrue(extras?.getBoolean(Constants.EXTRA_IS_FAVORITE) == true)
    }

    /** Thirty thousand rows are a Binder transaction the car cannot receive. */
    @Test
    fun `the whole-library node asks the database for one page`() = runTest {
        coEvery { trackDao.getVisibleTracksPage(20, 40) } returns listOf(track(1), track(2))

        val children = tree.children(MediaBrowseTree.BROWSE_ALL_TRACKS, page = 2, pageSize = 20)

        assertEquals(2, children.size)
        coVerify(exactly = 1) { trackDao.getVisibleTracksPage(20, 40) }
    }

    /** A playlist of a hundred thousand tracks would otherwise be read and made into items for every page. */
    @Test
    fun `an album, artist or playlist node asks the database for one page`() = runTest {
        coEvery { trackDao.getTracksByAlbumIdPage(5, 20, 40) } returns listOf(track(1))
        coEvery { trackDao.getTracksByArtistIdPage(6, 20, 40) } returns listOf(track(2))
        coEvery { playlistDao.getByIdOnce(8) } returns PlaylistEntity(id = 8, name = "Mine")
        coEvery { trackDao.getTracksByPlaylistIdPage(8, 20, 40) } returns listOf(track(3))

        val pages = listOf(
            "${MediaBrowseTree.BROWSE_ALBUMS}/5",
            "${MediaBrowseTree.BROWSE_ARTISTS}/6",
            "${MediaBrowseTree.BROWSE_PLAYLISTS}/8",
        ).map { tree.children(it, page = 2, pageSize = 20) }

        assertEquals(listOf(listOf("1"), listOf("2"), listOf("3")), pages.map { page -> page.map { it.mediaId } })
    }
}

package dev.loklifay.kitsu.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.AlbumTag
import dev.loklifay.kitsu.data.scanner.AlbumTagProbe
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryGraphWriterTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var writer: LibraryGraphWriter

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-graph", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        writer = writer()
    }

    private fun writer(foldersAsAlbums: Boolean = false) = LibraryGraphWriter(
        trackDao = database.trackDao(),
        albumDao = database.albumDao(),
        artistDao = database.artistDao(),
        folderDao = database.folderDao(),
        playlistDao = database.playlistDao(),
        preferences = scannerPreferences(foldersAsAlbums),
        transactions = RoomTransactionRunner(database),
    )

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `renaming a track's artist creates the row it now names and drops the one it left`() = runTest {
        val trackId = givenTrack(artist = "Old Artist", album = "Album")
        writer.onTracksRetagged(listOf(trackId), RetagOrigin())
        val oldArtistId = requireNotNull(database.artistDao().getByName("Old Artist")).id
        assertEquals(1, database.artistDao().getById(oldArtistId).first()?.trackCount)

        val origin = writer.originOf(listOf(trackId))
        retag(trackId) { copy(artist = "New Artist") }
        writer.onTracksRetagged(listOf(trackId), origin)

        val newArtist = database.artistDao().getByName("New Artist")
        assertNotNull("the artist named by the new tag has no row", newArtist)
        assertEquals(1, newArtist?.trackCount)
        assertNull("an artist no track credits is still listed", database.artistDao().getById(oldArtistId).first())
    }

    @Test
    fun `a featured artist counts the track as well as the main one`() = runTest {
        val trackId = givenTrack(artist = "The Weeknd feat. Daft Punk", album = "Starboy")

        writer.onTracksRetagged(listOf(trackId), RetagOrigin())

        assertEquals(
            listOf("The Weeknd", "Daft Punk"),
            database.artistDao().getArtistsOfTrack(trackId).map { it.name },
        )
        assertEquals(1, database.artistDao().getByName("Daft Punk")?.trackCount)
        assertNull(database.artistDao().getByName("The Weeknd feat. Daft Punk"))
    }

    @Test
    fun `taking the feature off a track leaves the featured artist with nothing to list`() = runTest {
        val trackId = givenTrack(artist = "The Weeknd feat. Daft Punk", album = "Starboy")
        writer.onTracksRetagged(listOf(trackId), RetagOrigin())

        val origin = writer.originOf(listOf(trackId))
        retag(trackId) { copy(artist = "The Weeknd") }
        writer.onTracksRetagged(listOf(trackId), origin)

        assertNull(database.artistDao().getByName("Daft Punk"))
        assertEquals(1, database.artistDao().getByName("The Weeknd")?.trackCount)
    }

    @Test
    fun `renaming a track's album re-points album_id and drops the album nothing references`() = runTest {
        val trackId = givenTrack(artist = "Artist", album = "Old Album")
        writer.onTracksRetagged(listOf(trackId), RetagOrigin())
        val oldAlbumId = requireNotNull(database.trackDao().getTrackById(trackId)?.albumId)

        retag(trackId) { copy(album = "New Album") }
        writer.onTracksRetagged(listOf(trackId), RetagOrigin(albumIds = setOf(oldAlbumId)))

        val newAlbumId = requireNotNull(database.trackDao().getTrackById(trackId)?.albumId)
        assertEquals("New Album", database.albumDao().getById(newAlbumId).first()?.name)
        assertEquals(1, database.albumDao().getById(newAlbumId).first()?.trackCount)
        assertNull("the album no track points at is still there", database.albumDao().getById(oldAlbumId).first())
    }

    @Test
    fun `a whole batch moved to one artist takes the artist they came from out of the list`() = runTest {
        val trackIds = (1..3).map { givenTrack(artist = "Various", album = "Album $it", index = it) }
        writer.onTracksRetagged(trackIds, RetagOrigin())
        val variousId = requireNotNull(database.artistDao().getByName("Various")).id

        val origin = writer.originOf(trackIds)
        trackIds.forEach { retag(it) { copy(artist = "One Artist") } }
        writer.onTracksRetagged(trackIds, origin)

        assertEquals(3, database.artistDao().getByName("One Artist")?.trackCount)
        assertNull(database.artistDao().getById(variousId).first())
    }

    @Test
    fun `with folders as albums a retag keeps the track in its own folder's album`() = runTest {
        val folderWriter = LibraryGraphWriter(
            trackDao = database.trackDao(),
            albumDao = database.albumDao(),
            artistDao = database.artistDao(),
            folderDao = database.folderDao(),
            playlistDao = database.playlistDao(),
            preferences = scannerPreferences(foldersAsAlbums = true),
            transactions = RoomTransactionRunner(database),
        )
        val trackId = givenTrack(artist = "Artist", album = "Greatest Hits")

        folderWriter.onTracksRetagged(listOf(trackId), RetagOrigin())

        val albumId = requireNotNull(database.trackDao().getTrackById(trackId)?.albumId)
        assertEquals(File(FOLDER).path, database.albumDao().getById(albumId).first()?.folderPath)
    }

    @Test
    fun `an album that was only its folder's name is taken off the tracks and dropped`() = runTest {
        val folderId = database.folderDao().insert(
            FolderEntity(path = FOLDER, name = "Music", parentPath = "/storage/emulated/0", dateModified = ADDED_AT),
        )
        val untagged = givenTrack(artist = "Artist", album = "Music", folderId = folderId, index = 1)
        val tagged = givenTrack(artist = "Artist", album = "Music", folderId = folderId, index = 2)
        writer.onTracksRetagged(listOf(untagged, tagged), RetagOrigin())
        val probe = mockk<AlbumTagProbe> {
            every { read("$FOLDER/track-1.mp3") } returns AlbumTag.Absent
            every { read("$FOLDER/track-2.mp3") } returns AlbumTag.Present("Music")
        }

        assertEquals(1, writer.detachFolderNamedAlbums(probe))

        val stripped = database.trackDao().getTrackById(untagged)
        assertNull(stripped?.album)
        assertNull(stripped?.albumId)
        val albumId = requireNotNull(database.trackDao().getTrackById(tagged)?.albumId)
        assertEquals(1, database.albumDao().getById(albumId).first()?.trackCount)
    }

    @Test
    fun `hiding a folder's only track empties every count that held it, and unhiding restores them`() = runTest {
        val folderId = database.folderDao().insert(
            FolderEntity(path = FOLDER, name = "Music", parentPath = "/storage/emulated/0", dateModified = ADDED_AT),
        )
        val trackId = givenTrack(artist = "Artist", album = "Album", folderId = folderId)
        writer.onTracksRetagged(listOf(trackId), RetagOrigin())
        writer.refreshCounts(emptyList(), emptyList(), listOf(folderId))
        val albumId = requireNotNull(database.trackDao().getTrackById(trackId)?.albumId)
        val playlistId = database.playlistDao().insert(PlaylistEntity(name = "Road"))
        database.playlistDao().addTracksToPlaylist(
            listOf(PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = 0)),
        )
        database.playlistDao().refreshCounts(playlistId)

        writer.setHidden(listOf(trackId), hidden = true)

        assertEquals(0, database.folderDao().getById(folderId).first()?.trackCount)
        assertEquals(0, database.albumDao().getById(albumId).first()?.trackCount)
        assertEquals(0, database.artistDao().getByName("Artist")?.trackCount)
        assertEquals(0, database.playlistDao().getByIdOnce(playlistId)?.trackCount)

        writer.unhideAll()

        assertEquals(1, database.folderDao().getById(folderId).first()?.trackCount)
        assertEquals(1, database.albumDao().getById(albumId).first()?.trackCount)
        assertEquals(1, database.playlistDao().getByIdOnce(playlistId)?.trackCount)
    }

    @Test
    fun `a removed track leaves the numbers of the playlists that held it and wakes no other`() = runTest {
        val gone = givenTrack(artist = "Artist", album = "Album", index = 1)
        val kept = givenTrack(artist = "Artist", album = "Album", index = 2)
        val held = givenPlaylist(PlaylistEntity(name = "Road", updatedAt = ADDED_AT), gone, gone, kept)
        val smart = givenPlaylist(PlaylistEntity(name = "Fresh", isSmart = true, updatedAt = ADDED_AT), gone)
        val other = givenPlaylist(PlaylistEntity(name = "Other", updatedAt = ADDED_AT), kept)
        countWritesToPlaylists()

        writer.deleteTracks(listOf(gone))

        val playlists = database.playlistDao().getAllPlaylistsList().associateBy { it.id }
        assertEquals(1 to 200_000L, playlists[held]?.let { it.trackCount to it.totalDuration })
        assertEquals(0 to 0L, playlists[smart]?.let { it.trackCount to it.totalDuration })
        assertEquals(1 to 200_000L, playlists[other]?.let { it.trackCount to it.totalDuration })
        assertEquals(setOf(ADDED_AT), playlists.values.map { it.updatedAt }.toSet())
        assertEquals(2, writesToPlaylists())
    }

    @Test
    fun `with folders as albums a moved track joins the album of its new folder`() = runTest {
        val folderWriter = writer(foldersAsAlbums = true)
        val moved = givenTrack(artist = "Artist", album = "Album", index = 1)
        val staying = givenTrack(artist = "Artist", album = "Album", index = 2)
        folderWriter.onTracksRetagged(listOf(moved, staying), RetagOrigin())
        val oldAlbumId = requireNotNull(database.trackDao().getTrackById(moved)?.albumId)

        val origin = folderWriter.originOf(listOf(moved))
        database.trackDao().moveFile(moved, File("$FOLDER/Other/track-1.mp3"), folderId = null)
        folderWriter.onTracksMoved(listOf(moved), origin)

        val newAlbumId = requireNotNull(database.trackDao().getTrackById(moved)?.albumId)
        assertNotEquals(oldAlbumId, newAlbumId)
        assertEquals(1, database.albumDao().getById(newAlbumId).first()?.trackCount)
        assertEquals(1, database.albumDao().getById(oldAlbumId).first()?.trackCount)

        val stayingOrigin = folderWriter.originOf(listOf(staying))
        database.trackDao().moveFile(staying, File("$FOLDER/Other/track-2.mp3"), folderId = null)
        folderWriter.onTracksMoved(listOf(staying), stayingOrigin)

        assertEquals(newAlbumId, database.trackDao().getTrackById(staying)?.albumId)
        assertNull("the folder's album outlived its last track", database.albumDao().getById(oldAlbumId).first())
    }

    @Test
    fun `without folders as albums a moved track stays in its album`() = runTest {
        // Left over from grouping by folders.
        val folderWriter = writer(foldersAsAlbums = true)
        val trackIds = listOf(1, 2).map { givenTrack(artist = "Artist", album = "Album", index = it) }
        database.trackDao().moveFile(trackIds[1], File("$FOLDER/Other/track-2.mp3"), folderId = null)
        folderWriter.onTracksRetagged(trackIds, RetagOrigin())
        val albumIds = trackIds.map { database.trackDao().getTrackById(it)?.albumId }

        writer.onTracksMoved(trackIds, writer.originOf(trackIds))

        assertEquals(albumIds, trackIds.map { database.trackDao().getTrackById(it)?.albumId })
    }

    private suspend fun givenPlaylist(playlist: PlaylistEntity, vararg trackIds: Long): Long {
        val dao = database.playlistDao()
        val playlistId = dao.insert(playlist)
        dao.addTracksToPlaylist(
            trackIds.mapIndexed { index, trackId ->
                PlaylistTrackEntity(playlistId = playlistId, trackId = trackId, position = index)
            },
        )
        dao.refreshCountsQuietly(playlistId)
        return playlistId
    }

    private fun countWritesToPlaylists() {
        val sql = database.openHelper.writableDatabase
        sql.execSQL("CREATE TABLE playlist_writes (id INTEGER NOT NULL)")
        sql.execSQL(
            "CREATE TRIGGER playlist_writes_update AFTER UPDATE ON playlists " +
                "BEGIN INSERT INTO playlist_writes VALUES (NEW.id); END",
        )
    }

    private fun writesToPlaylists(): Int =
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM playlist_writes").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private suspend fun givenTrack(artist: String, album: String, index: Int = 1, folderId: Long? = null): Long =
        database.trackDao().insert(
            TrackEntity(
                title = "Track $index",
                artist = artist,
                album = album,
                duration = 200_000L,
                filePath = "$FOLDER/track-$index.mp3",
                fileName = "track-$index.mp3",
                fileSize = 1024L,
                folderId = folderId,
                dateAdded = ADDED_AT,
                dateModified = ADDED_AT,
            ),
        )

    private fun scannerPreferences(foldersAsAlbums: Boolean = false) = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns flowOf(ScannerPreferences(foldersAsAlbums = foldersAsAlbums))
    }

    private companion object {
        const val FOLDER = "/storage/emulated/0/Music"
        const val ADDED_AT = 1_700_000_000_000L
    }

    private suspend fun retag(trackId: Long, change: TrackEntity.() -> TrackEntity) {
        val dao = database.trackDao()
        dao.update(requireNotNull(dao.getTrackById(trackId)).change())
    }
}

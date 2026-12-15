package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.missingFolderAncestors
import dev.loklifay.kitsu.data.repository.FolderRepositoryImpl
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Branches match by exact path prefix (no look-alike siblings, `%`, `_`, `[`); the scan writes only track folders. */
@RunWith(RobolectricTestRunner::class)
class FolderTreeQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: FolderRepositoryImpl
    private lateinit var writer: LibraryGraphWriter
    private val dao get() = database.folderDao()

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-folder-tree", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = FolderRepositoryImpl(dao)

        givenFolder("$MUSIC/Кино", tracks = 1)
        givenFolder("$MUSIC/Кино/Б-сайды", tracks = 1)
        givenFolder("$MUSIC/Кино/альбомы", tracks = 1)
        givenFolder("$MUSIC/Кино/Live [2020] 50%_off", tracks = 2)
        givenFolder("$MUSIC/Кино extras", tracks = 1)
        givenFolder("$MUSIC/Ария/Hidden", tracks = 1)
        givenFolder("$VOLUME/Download/new", tracks = 1)
        givenFolder("$VOLUME/Download/empty upload target", tracks = 0)
        givenFolder("$VOLUME/Podcasts/a/b", tracks = 0, dateModified = 30)
        givenFolder("$VOLUME/Podcasts/a", tracks = 0, dateModified = 10)
        givenFolder("$VOLUME/Podcasts/c/d", tracks = 0, dateModified = 20)
        givenFolder("$VOLUME/Podcasts old", tracks = 0, dateModified = 40)

        writer = LibraryGraphWriter(
            trackDao = database.trackDao(),
            albumDao = database.albumDao(),
            artistDao = database.artistDao(),
            folderDao = dao,
            playlistDao = database.playlistDao(),
            preferences = mockk(relaxed = true),
            transactions = RoomTransactionRunner(database),
        )
        writer.addFolderAncestors()
        dao.setHidden(folderId("$MUSIC/Ария/Hidden"), true)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the steps between the volume and a folder with tracks get rows of their own`() = runTest {
        val music = dao.getByPath(MUSIC)
        assertEquals("Music", music?.name)
        assertEquals(VOLUME, music?.parentPath)
        assertEquals(null, dao.getByPath(VOLUME))
        assertEquals(
            listOf("/storage/1234-5678/Music"),
            missingFolderAncestors(listOf("/storage/1234-5678/Music/Rock")),
        )
    }

    @Test
    fun `an added folder takes the latest date below it, not a look-alike sibling's`() = runTest {
        assertEquals(30L, dao.getByPath("$VOLUME/Podcasts")?.dateModified)
        assertEquals(20L, dao.getByPath("$VOLUME/Podcasts/c")?.dateModified)
        assertEquals(10L, dao.getByPath("$VOLUME/Podcasts/a")?.dateModified)
    }

    @Test
    fun `the roots are the folders right below the volume, with branches that hold tracks`() = runTest {
        val roots = repository.observeRoots().first()

        assertEquals(listOf("Download", "Music"), roots.map { it.folder.name })
        assertEquals(listOf(1, 6), roots.map { it.branchTrackCount })
    }

    @Test
    fun `a branch counts its subfolders, not the look-alike sibling nor a hidden folder`() = runTest {
        val children = repository.observeChildren(folderId(MUSIC)).first()

        assertEquals(listOf("Кино", "Кино extras"), children.map { it.folder.name })
        assertEquals(5, children.first().branchTrackCount)
        assertEquals(1, children.first().folder.trackCount)
        assertEquals(5 * TRACK_MS, children.first().branchDurationMs)
    }

    @Test
    fun `a folder under a hidden one is out of the tree until it is shown again`() = runTest {
        assertEquals(0, repository.observeNode(folderId("$MUSIC/Ария")).first()?.branchTrackCount)
        assertEquals(listOf("Hidden"), repository.observeHidden().first().map { it.name })

        repository.setHidden(folderId("$MUSIC/Ария/Hidden"), false)

        assertEquals(
            listOf("Ария", "Кино", "Кино extras"),
            repository.observeChildren(folderId(MUSIC)).first().map { it.folder.name },
        )
    }

    @Test
    fun `a scanned folder below a folder outside the scope is a root`() = runTest {
        dao.setExcluded(folderId(MUSIC), true)
        dao.setExcluded(folderId("$VOLUME/Download"), true)
        dao.setExcluded(folderId("$VOLUME/Download/new"), true)

        assertEquals(listOf("Кино", "Кино extras"), repository.observeRoots().first().map { it.folder.name })
    }

    @Test
    fun `a branch shows at most four distinct covers`() = runTest {
        val music = repository.observeNode(folderId(MUSIC)).first()

        assertEquals(4, music?.coverUris?.size)
        assertEquals(music?.coverUris?.distinct(), music?.coverUris)
    }

    /** Bytewise, "Б-сайды" would come before "альбомы"; the tree orders by sort key, case folded. */
    @Test
    fun `the tracks of a branch come folder by folder in the tree's order`() = runTest {
        val folders = repository.tracksUnder(folderId("$MUSIC/Кино")).map { it.filePath.substringBeforeLast('/') }

        assertEquals(
            listOf("$MUSIC/Кино", "$MUSIC/Кино/Live [2020] 50%_off", "$MUSIC/Кино/альбомы", "$MUSIC/Кино/Б-сайды"),
            folders.distinct(),
        )
    }

    @Test
    fun `the flat list leaves out the steps of the tree and a folder without tracks`() = runTest {
        val listed = dao.getVisibleSortedByName().first().map { it.path }

        assertEquals(false, MUSIC in listed)
        assertEquals(true, "$MUSIC/Кино" in listed)
        assertEquals(false, "$VOLUME/Download/empty upload target" in listed)
    }

    @Test
    fun `a folder whose only track is hidden everywhere leaves the flat list and the tree`() = runTest {
        givenFolder("$VOLUME/Samsung", tracks = 1)
        val samsung = folderId("$VOLUME/Samsung")
        val listedBefore = dao.getVisibleFolderCount().first()
        assertEquals(true, "Samsung" in repository.observeRoots().first().map { it.folder.name })

        writer.setHidden(database.trackDao().getTracksByFolderId(samsung).first().map { it.id }, hidden = true)

        assertEquals(0, dao.getByIdOnce(samsung)?.trackCount)
        assertEquals(false, "$VOLUME/Samsung" in dao.getVisibleSortedByName().first().map { it.path })
        assertEquals(listedBefore - 1, dao.getVisibleFolderCount().first())
        assertEquals(listOf("Download", "Music"), repository.observeRoots().first().map { it.folder.name })
    }

    @Test
    fun `a flat-listed folder shows the cover of its first visible track that has one`() = runTest {
        val folder = "$VOLUME/Covers"
        val folderId = dao.insert(FolderEntity(path = folder, name = "Covers", parentPath = VOLUME))
        listOf(
            Triple("a.mp3", null, false),
            Triple("b.mp3", "file:///covers/hidden.jpg", true),
            Triple("c.mp3", "file:///covers/first.jpg", false),
            Triple("d.mp3", "file:///covers/second.jpg", false),
        ).forEach { (fileName, artworkUri, hidden) ->
            database.trackDao().insert(
                TrackEntity(
                    title = fileName,
                    artist = "Кино",
                    duration = TRACK_MS,
                    filePath = "$folder/$fileName",
                    fileName = fileName,
                    fileSize = 1L,
                    folderId = folderId,
                    artworkUri = artworkUri,
                    isHidden = hidden,
                ),
            )
        }
        dao.updateTrackCount(folderId, VISIBLE_COVER_TRACKS)

        val covers = repository.observeFlatCovers().first()

        assertEquals("file:///covers/first.jpg", covers[folderId])
        assertEquals(false, folderId(MUSIC) in covers)
    }

    private suspend fun folderId(path: String): Long = requireNotNull(dao.getByPath(path)).id

    private suspend fun givenFolder(path: String, tracks: Int, dateModified: Long = 0) {
        val folderId = dao.insert(
            FolderEntity(
                path = path,
                name = path.substringAfterLast('/'),
                parentPath = path.substringBeforeLast('/'),
                dateModified = dateModified,
            ),
        )
        repeat(tracks) { index ->
            val fileName = "track $index.mp3"
            database.trackDao().insert(
                TrackEntity(
                    title = "$path $index",
                    artist = "Кино",
                    duration = TRACK_MS,
                    filePath = "$path/$fileName",
                    fileName = fileName,
                    fileSize = 1L,
                    folderId = folderId,
                    artworkUri = "file:///covers/${path.hashCode()}.jpg",
                ),
            )
        }
        dao.updateTrackCount(folderId, tracks)
    }

    private companion object {
        const val VOLUME = "/storage/emulated/0"
        const val MUSIC = "$VOLUME/Music"
        const val TRACK_MS = 200_000L
        const val VISIBLE_COVER_TRACKS = 3
    }
}

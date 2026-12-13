package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The prefix match is exact: a sibling sharing leading letters, or a path with GLOB/LIKE wildcards, is not caught. */
@RunWith(RobolectricTestRunner::class)
class FolderPathMoveQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-folder-move", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        givenFolder(1, "/music/Live [2020]")
        givenFolder(2, "/music/Live [2020]/Disc 1")
        givenFolder(3, "/music/Live [2020] extras")
        givenTrack(1, "/music/Live [2020]/intro.mp3", folderId = 1)
        givenTrack(2, "/music/Live [2020]/Disc 1/opening.mp3", folderId = 2)
        givenTrack(3, "/music/Live [2020] extras/bonus.mp3", folderId = 3)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the folder and everything under it move, the look-alike sibling stays`() = runTest {
        database.folderDao().movePathPrefix("/music/Live [2020]", "/music/Live 2020")
        database.trackDao().movePathPrefix("/music/Live [2020]", "/music/Live 2020")

        assertEquals("/music/Live 2020", database.folderDao().getByIdOnce(1)?.path)
        assertEquals("/music", database.folderDao().getByIdOnce(1)?.parentPath)
        assertEquals("/music/Live 2020/Disc 1", database.folderDao().getByIdOnce(2)?.path)
        assertEquals("/music/Live 2020", database.folderDao().getByIdOnce(2)?.parentPath)
        assertEquals("/music/Live [2020] extras", database.folderDao().getByIdOnce(3)?.path)

        assertEquals("/music/Live 2020/intro.mp3", database.trackDao().getTrackById(1)?.filePath)
        assertEquals("/music/Live 2020/Disc 1/opening.mp3", database.trackDao().getTrackById(2)?.filePath)
        assertEquals("/music/Live [2020] extras/bonus.mp3", database.trackDao().getTrackById(3)?.filePath)
    }

    @Test
    fun `what lies under a folder is found by the same exact prefix`() = runTest {
        assertEquals(listOf(1L, 2L), database.folderDao().getUnder("/music/Live [2020]").map { it.id }.sorted())
        assertEquals(listOf(1L, 2L), database.trackDao().getUnder("/music/Live [2020]").map { it.id }.sorted())
        assertEquals(
            listOf("/music/Live [2020]/Disc 1/opening.mp3", "/music/Live [2020]/intro.mp3"),
            database.trackDao().getPathsUnder("/music/Live [2020]").sorted(),
        )
    }

    private suspend fun givenFolder(id: Long, path: String) {
        database.folderDao().insert(
            FolderEntity(
                id = id,
                path = path,
                name = path.substringAfterLast('/'),
                parentPath = path.substringBeforeLast('/'),
            ),
        )
    }

    private suspend fun givenTrack(id: Long, path: String, folderId: Long) {
        database.trackDao().insert(
            TrackEntity(
                id = id,
                title = File(path).nameWithoutExtension,
                artist = "Kavinsky",
                duration = 200_000L,
                filePath = path,
                fileName = File(path).name,
                fileSize = 1L,
                folderId = folderId,
            ),
        )
    }
}

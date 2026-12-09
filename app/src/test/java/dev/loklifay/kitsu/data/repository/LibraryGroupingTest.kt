package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.OrderEntry
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackOrder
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

/** Ordered in SQL on sort keys and cut into runs in Kotlin; genres and composers have no key column and sort folded. */
@RunWith(RobolectricTestRunner::class)
class LibraryGroupingTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var orders: TrackOrderRepositoryImpl

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-grouping", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        orders = TrackOrderRepositoryImpl(database.trackDao(), mockk(), mockk())
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `an artist spelled in two cases is one group`() = runTest {
        givenTrack(1, artist = "Кино")
        givenTrack(2, artist = "КИНО")
        givenTrack(3, artist = "Aria")

        val groups = groups(TrackGrouping.ARTIST)

        assertEquals(listOf(1, 2), groups.map { it.second.size })
        assertEquals("Aria", groups.first().first)
    }

    @Test
    fun `two albums that share a name stay two groups, and tracks without one come last`() = runTest {
        val queen = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "Queen"))
        val abba = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "ABBA"))
        givenTrack(1, album = "Greatest Hits", albumId = queen)
        givenTrack(2, album = "Greatest Hits", albumId = abba)
        givenTrack(3, album = "Greatest Hits", albumId = queen)
        givenTrack(4)

        val groups = groups(TrackGrouping.ALBUM)

        assertEquals(listOf("Greatest Hits", "Greatest Hits", ""), groups.map { it.first })
        assertEquals(listOf(listOf(1L, 3L), listOf(2L), listOf(4L)), groups.map { it.second })
    }

    @Test
    fun `genres sort folded, Cyrillic included, and the untagged come last`() = runTest {
        givenTrack(1, genre = "Рэп")
        givenTrack(2, genre = "джаз")
        givenTrack(3, genre = null)
        givenTrack(4, genre = "Ambient")

        val groups = groups(TrackGrouping.GENRE)

        // Bytewise "Рэп" comes before "джаз": upper-case Cyrillic sorts ahead of lower-case.
        assertEquals(listOf("Ambient", "джаз", "Рэп", ""), groups.map { it.first })
    }

    @Test
    fun `composers sort by their sort tag where they have one, and the untagged come last`() = runTest {
        givenTrack(1, composer = "Johann Sebastian Bach", composerSort = "Bach, Johann Sebastian")
        givenTrack(2, composer = null)
        givenTrack(3, composer = "Arvo Pärt", composerSort = "Pärt, Arvo")
        givenTrack(4, composer = "Johann Sebastian Bach", composerSort = "Bach, Johann Sebastian")

        val groups = groups(TrackGrouping.COMPOSER)

        assertEquals(listOf("Johann Sebastian Bach", "Arvo Pärt", ""), groups.map { it.first })
        assertEquals(listOf(1L, 4L), groups.first().second)
    }

    @Test
    fun `spellings one sort tag ties together are one composer group`() = runTest {
        givenTrack(1, composer = "Bach", composerSort = "Bach, Johann Sebastian")
        givenTrack(2, composer = "J. S. Bach", composerSort = "Bach, Johann Sebastian")
        givenTrack(3, composer = "J. S. Bach", composerSort = "Bach, Johann Sebastian")

        val groups = groups(TrackGrouping.COMPOSER)

        assertEquals(listOf("J. S. Bach"), groups.map { it.first })
        assertEquals(setOf(1L, 2L, 3L), groups.single().second.toSet())
    }

    @Test
    fun `the search row narrows each run and drops the ones it empties`() = runTest {
        givenTrack(1, artist = "Кино", title = "Группа крови")
        givenTrack(2, artist = "Кино", title = "Звезда")
        givenTrack(3, artist = "Aria", title = "Беспечный ангел")

        val order = orders.observeLibraryGrouped(TrackGrouping.ARTIST, "ГРУППА").first()

        assertEquals(listOf("Кино" to listOf(1L)), order.groups())
        assertEquals(listOf(OrderEntry.Header(0), OrderEntry.Row(0)), (0 until order.entryCount).map(order::entryAt))
    }

    private suspend fun groups(grouping: TrackGrouping): List<Pair<String, List<Long>>> =
        orders.observeLibraryGrouped(grouping, filter = "").first().groups()

    private fun TrackOrder.groups(): List<Pair<String, List<Long>>> =
        runs.orEmpty().map { it.label to idsOf(it).toList() }

    private suspend fun givenTrack(
        id: Long,
        artist: String = "Various",
        title: String = "Track $id",
        album: String? = null,
        albumId: Long? = null,
        genre: String? = null,
        composer: String? = null,
        composerSort: String? = null,
    ) {
        database.trackDao().insert(
            TrackEntity(
                id = id,
                title = title,
                artist = artist,
                album = album,
                albumId = albumId,
                genre = genre,
                composer = composer,
                composerSort = composerSort,
                duration = 200_000,
                filePath = "/music/$id.mp3",
                fileName = "$id.mp3",
                fileSize = 1,
            ),
        )
    }
}

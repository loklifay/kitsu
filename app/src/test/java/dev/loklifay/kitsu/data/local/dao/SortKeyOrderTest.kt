package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.TrackSortMode
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import dev.loklifay.kitsu.domain.service.edited
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Text is ordered by keys the DAOs fold on every write. `COLLATE NOCASE` put every capitalised
 * Cyrillic name ahead of the lowercase ones; these lists read alphabetically whatever the case.
 */
@RunWith(RobolectricTestRunner::class)
class SortKeyOrderTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-sort-keys", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `tracks sort alphabetically across case, Ё and accents`() = runTest {
        database.trackDao().insertAll(
            listOf("яблоко", "Ёлка", "Арбуз", "дыня", "Émile", "abba").mapIndexed { index, title ->
                track(index + 1L, title)
            },
        )

        val titles = titlesInOrder()

        assertEquals(listOf("abba", "Émile", "Арбуз", "дыня", "Ёлка", "яблоко"), titles)
    }

    @Test
    fun `a tag edit moves the track to its new place`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "Альфа"), track(2, "Гамма")))
        val stored = requireNotNull(database.trackDao().getTrackById(2))
        val edited = stored.edited(TrackMetadataUpdate(title = "бета"), dateModified = null, artworkUri = null)

        database.trackDao().update(edited)

        assertEquals(listOf("Альфа", "бета"), titlesInOrder())
    }

    @Test
    fun `a sort tag puts the track where the tag says, not where its title would`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "Альфа"), track(2, "Гамма")))
        val stored = requireNotNull(database.trackDao().getTrackById(1))

        database.trackDao().update(stored.withExtendedTags(ExtendedTags(titleSort = "Дельта"), readAt = 0L))

        assertEquals(listOf("Гамма", "Альфа"), titlesInOrder())
    }

    @Test
    fun `an update through a copy refreshes the key`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "Альфа"), track(2, "Гамма")))
        val stored = requireNotNull(database.trackDao().getTrackById(2))

        database.trackDao().update(stored.copy(title = "бета"))

        assertEquals(listOf("Альфа", "бета"), titlesInOrder())
    }

    @Test
    fun `albums and artists sort by their folded names`() = runTest {
        listOf("Ёлки", "альбом", "Звезда").forEach { database.albumDao().insert(AlbumEntity(name = it)) }
        listOf("Земфира", "аквариум", "Кино").forEach { database.artistDao().insert(ArtistEntity(name = it)) }

        assertEquals(
            listOf("альбом", "Ёлки", "Звезда"),
            database.albumDao().getAlbumsPage(Int.MAX_VALUE, 0).map { it.name },
        )
        assertEquals(
            listOf("аквариум", "Земфира", "Кино"),
            database.artistDao().getAllSortedByName().first().map { it.name },
        )
    }

    @Test
    fun `a renamed playlist keeps its place in name order`() = runTest {
        val first = database.playlistDao().insert(PlaylistEntity(name = "Бег", isSmart = true))
        database.playlistDao().insert(PlaylistEntity(name = "Вечер", isSmart = true))

        database.playlistDao().updatePlaylistInfo(first, name = "яркое", description = null)

        assertEquals(listOf("Вечер", "яркое"), database.playlistDao().search("*").first().map { it.name })
    }

    @Test
    fun `genres come back in folded order`() = runTest {
        database.trackDao().insertAll(
            listOf("рок", "Джаз", "Электроника").mapIndexed { index, genre ->
                track(index + 1L, "Track $index").copy(genre = genre)
            },
        )

        assertEquals(
            listOf("Джаз", "рок", "Электроника"),
            database.trackDao().getGenresWithCount().first().map { it.genre },
        )
    }

    private suspend fun titlesInOrder(): List<String> {
        val ids = database.trackDao().observeOrder(TITLE_ORDER).first().map { it.id }
        val titles = database.trackDao().getTracksByIds(ids).associate { it.id to it.title }
        return ids.map(titles::getValue)
    }

    private fun track(id: Long, title: String) = TrackEntity(
        id = id,
        title = title,
        artist = "Artist",
        duration = 1000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )
}

private val TITLE_ORDER = LibrarySortSql.trackOrder(TrackSortMode.TITLE, descending = false, filter = "")

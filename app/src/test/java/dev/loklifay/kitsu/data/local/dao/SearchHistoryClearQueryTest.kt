package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.SearchHistoryEntity
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A clear settles by the moment it was made: what was searched after it, anew or again, is kept. */
@RunWith(RobolectricTestRunner::class)
class SearchHistoryClearQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-search-history", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        listOf("old" to 100L, "older" to 50L).forEach { (query, at) ->
            database.searchHistoryDao().insert(SearchHistoryEntity(query = query, searchedAt = at))
        }
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a clear keeps what was searched after it, new or repeated`() = runTest {
        val dao = database.searchHistoryDao()
        dao.insert(SearchHistoryEntity(query = "new", searchedAt = 300))
        dao.incrementFrequency("old", timestamp = 400)

        dao.clearUpTo(clearedAt = 200)

        assertEquals(listOf("old", "new"), dao.getRecent().first().map { it.query })
    }

    @Test
    fun `hidden rows do not use up the limit`() = runTest {
        val dao = database.searchHistoryDao()
        dao.insert(SearchHistoryEntity(query = "new", searchedAt = 300))

        assertEquals(listOf("new"), dao.getRecent(after = 200, limit = 1).first().map { it.query })
        assertEquals(listOf("new", "old", "older"), dao.getRecent().first().map { it.query })
    }
}

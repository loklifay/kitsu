package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import dev.loklifay.kitsu.ui.viewmodels.LogFilter
import dev.loklifay.kitsu.ui.viewmodels.LogPeriod
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The log screen shows a capped page, so every filter has to run before the cap, in SQL. */
@RunWith(RobolectricTestRunner::class)
class ErrorLogFilterQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-logs", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    /** The 301st entry back is past the first page, yet it is the one the search is for. */
    @Test
    fun `an old match is found behind a full page of newer entries`() = runTest {
        logs().insert(entry("Decoder gave up on Кино — Группа крови.flac", timestamp = NOW - PAGE * 2))
        repeat(PAGE) { logs().insert(entry("Scan step $it", timestamp = NOW - it)) }

        val found = query(LogFilter(query = "группа КРОВИ"))

        assertEquals(listOf("Decoder gave up on Кино — Группа крови.flac"), found.map { it.message })
    }

    @Test
    fun `severity, category, period and text combine`() = runTest {
        logs().insert(entry("Request timeout", category = "NETWORK", timestamp = NOW - MINUTE_MS))
        logs().insert(entry("Request timeout", category = "PLAYBACK", timestamp = NOW - MINUTE_MS))
        logs().insert(entry("Request timeout", category = "NETWORK", timestamp = NOW - DAY_MS))
        logs().insert(entry("Request timeout", category = "NETWORK", severity = "ERROR", timestamp = NOW))
        logs().insert(entry("Request refused", category = "NETWORK", timestamp = NOW - MINUTE_MS))

        val found = query(
            LogFilter(severity = "WARNING", category = "NETWORK", period = LogPeriod.HOUR, query = "timeout"),
        )

        assertEquals(listOf(NOW - MINUTE_MS), found.map { it.timestamp })
    }

    @Test
    fun `the tag is searched as well as the message`() = runTest {
        logs().insert(entry("Session lost", tag = "CastCoordinator"))

        assertEquals(1, query(LogFilter(query = "cast")).size)
    }

    private fun logs() = database.errorLogDao()

    private suspend fun query(filter: LogFilter) =
        logs().observeFiltered(filter.severity, filter.category, filter.since(NOW), filter.glob()).first()

    private fun entry(
        message: String,
        category: String = "GENERAL",
        severity: String = "WARNING",
        tag: String? = "Kitsu",
        timestamp: Long = NOW,
    ) = ErrorLogEntity(severity = severity, category = category, message = message, tag = tag, timestamp = timestamp)

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val PAGE = 300
        const val MINUTE_MS = 60_000L
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

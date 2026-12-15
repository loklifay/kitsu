package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.AlbumPlays
import dev.loklifay.kitsu.data.local.dao.ArtistPlays
import dev.loklifay.kitsu.data.local.dao.PlayTotals
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackPlays
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatisticsExportTest {

    private val history = mockk<PlaybackHistoryDao> {
        every { observeTotalsInRange(any(), any()) } returns flowOf(PlayTotals(4, 1_290_000L, 2))
        every { getTopTracksInRange(any(), any(), any(), any()) } answers {
            flowOf(listOf(TrackPlays(track(leader(lastArg())), plays = 1, listenedMs = 1_200L)))
        }
        every { getTopArtistsInRange(any(), any(), any(), any()) } answers {
            flowOf(listOf(ArtistPlays(1L, leader(lastArg()), null, plays = 2, listenedMs = 1_300L)))
        }
        every { getTopAlbumsInRange(any(), any(), any(), any()) } answers {
            flowOf(
                listOf(AlbumPlays(1L, leader(lastArg()), "Artist", plays = 3, listenedMs = 1_400L, artworkUri = null)),
            )
        }
    }
    private val file = File.createTempFile("kitsu-stats", ".txt")
    private val service = StatisticsService(
        ApplicationProvider.getApplicationContext<Context>(),
        history,
        mockk(),
        { flowOf(ZonedDateTime.now()) },
    )

    @After
    fun tearDown() {
        file.delete()
    }

    private fun leader(byTime: Boolean) = if (byTime) "Long" else "Frequent"

    private fun track(title: String) = TrackEntity(
        title = title,
        artist = "Artist",
        duration = 200_000L,
        filePath = "/music/$title.mp3",
        fileName = "$title.mp3",
        fileSize = 1L,
    )

    @Test
    fun `the csv ranks every top by the metric`() = runTest {
        service.exportCsv(StatsPeriod.WEEK, StatsMetric.PLAYS, Uri.fromFile(file))
        val byPlays = file.readLines()
        service.exportCsv(StatsPeriod.WEEK, StatsMetric.LISTENING_TIME, Uri.fromFile(file))
        val byTime = file.readLines()

        assertEquals(
            listOf("Frequent,Artist,,1,200000,1200", "Frequent,2,1300", "Frequent,Artist,3,1400"),
            byPlays.filter { it.startsWith("Frequent") },
        )
        assertEquals(3, byTime.count { it.startsWith("Long") })
    }

    @Test
    fun `the json ranks every top by the metric`() = runTest {
        service.exportJson(StatsPeriod.WEEK, StatsMetric.PLAYS, Uri.fromFile(file))
        val exported = Json.decodeFromString<StatsExportData>(file.readText())

        assertEquals("Frequent" to 1_200L, exported.topTracks.single().let { it.title to it.listenedMs })
        assertEquals("Frequent", exported.topArtists.single().artist)
        assertEquals("Frequent" to 1_400L, exported.topAlbums.single().let { it.album to it.totalDurationMs })
    }
}

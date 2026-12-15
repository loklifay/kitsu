package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.TrackArtistEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.creditedArtists
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tops are counted in SQL over the period's plays. */
@RunWith(RobolectricTestRunner::class)
class TopPlaysQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private val dao get() = database.playbackHistoryDao()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-top-plays", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `an artist ranks by listens, not by how many of their tracks were played`() = runTest {
        val single = givenTrack("Single", artist = "One Hit")
        givenPlays(single, times = 5)
        listOf("A", "B", "C").forEach { givenPlays(givenTrack(it, artist = "Deep Catalogue"), times = 1) }

        val top = dao.getTopArtistsInRange(PERIOD_START, PERIOD_END, limit = 10).first()

        assertEquals(listOf("One Hit" to 5, "Deep Catalogue" to 3), top.map { it.artist to it.plays })
    }

    @Test
    fun `a play counts for every artist the track credits`() = runTest {
        givenPlays(givenTrack("Starboy", artist = "The Weeknd feat. Daft Punk"), times = 2)
        givenPlays(givenTrack("One More Time", artist = "Daft Punk"), times = 1)

        val top = dao.getTopArtistsInRange(PERIOD_START, PERIOD_END, limit = 10).first()

        assertEquals(listOf("Daft Punk" to 3, "The Weeknd" to 2), top.map { it.artist to it.plays })
    }

    /** A skip is listening time, and not a listen: half the track or four minutes is. */
    @Test
    fun `a skip adds its time to the period and nothing to its plays`() = runTest {
        val track = givenTrack("Numb", artist = "Linkin Park")
        givenPlays(track, times = 1, durationMs = 180_000L)
        givenPlays(track, times = 1, at = PERIOD_START + 10, durationMs = 6_000L, heard = false)

        val totals = dao.observeTotalsInRange(PERIOD_START, PERIOD_END).first()
        val top = dao.getTopTracksInRange(PERIOD_START, PERIOD_END, limit = 10).first()

        assertEquals(1 to 186_000L, totals.plays to totals.listenedMs)
        assertEquals(listOf(1), top.map { it.plays })
    }

    @Test
    fun `listens kept with statistics off count nowhere on the statistics screen`() = runTest {
        val track = givenTrack("Numb", artist = "Linkin Park")
        givenPlays(track, times = 2)
        givenPlays(track, times = 3, at = PERIOD_START + 10, inStatistics = false)

        val totals = dao.observeTotalsInRange(PERIOD_START, PERIOD_END).first()

        assertEquals(2 to 360_000L, totals.plays to totals.listenedMs)
        assertEquals(360_000L, dao.getListeningTimeInRange(PERIOD_START, PERIOD_END).first())
    }

    @Test
    fun `a track counts only the listens inside the period`() = runTest {
        val track = givenTrack("Numb", artist = "Linkin Park")
        givenPlays(track, times = 4, at = PERIOD_START - 60_000L)
        givenPlays(track, times = 2)

        val top = dao.getTopTracksInRange(PERIOD_START, PERIOD_END, limit = 10).first()

        assertEquals(listOf(2), top.map { it.plays })
    }

    @Test
    fun `two albums that share a name are counted apart`() = runTest {
        val first = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "Queen"))
        val second = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "ABBA"))
        givenPlays(givenTrack("Bohemian Rhapsody", artist = "Queen", albumId = first), times = 2)
        givenPlays(givenTrack("Waterloo", artist = "ABBA", albumId = second), times = 1)

        val top = dao.getTopAlbumsInRange(PERIOD_START, PERIOD_END, limit = 10).first()

        assertEquals(listOf("Queen" to 2, "ABBA" to 1), top.map { it.artist to it.plays })
    }

    @Test
    fun `a top ranks by listening time or by listens, as asked`() = runTest {
        val skimmed = givenTrack("Skimmed", artist = "Often")
        val album = givenTrack("Whole album side", artist = "Once")
        givenPlays(skimmed, times = 3, durationMs = 30_000L)
        givenPlays(album, times = 1, durationMs = 1_200_000L)

        val byTime = dao.getTopTracksInRange(PERIOD_START, PERIOD_END, limit = 10, byTime = true).first()
        val byPlays = dao.getTopTracksInRange(PERIOD_START, PERIOD_END, limit = 10, byTime = false).first()

        assertEquals(listOf("Whole album side", "Skimmed"), byTime.map { it.track.title })
        assertEquals(listOf("Skimmed", "Whole album side"), byPlays.map { it.track.title })
        assertEquals(listOf(1_200_000L, 90_000L), byTime.map { it.listenedMs })
    }

    @Test
    fun `a top artist carries the row it can be opened by`() = runTest {
        givenPlays(givenTrack("Nightcall", artist = "Kavinsky"), times = 1)
        val artist = requireNotNull(database.artistDao().getByName("Kavinsky"))
        database.artistDao().updateArtwork(artist.id, "file:///artists/kavinsky.jpg")

        val top = dao.getTopArtistsInRange(PERIOD_START, PERIOD_END, limit = 10).first().single()

        assertEquals(artist.id, top.artistId)
        assertEquals("file:///artists/kavinsky.jpg", top.artworkUri)
    }

    @Test
    fun `plays are totalled per bucket, the empty ones included`() = runTest {
        val track = givenTrack("Numb", artist = "Linkin Park")
        givenPlays(track, times = 2, at = PERIOD_START + 10)
        givenPlays(track, times = 1, at = PERIOD_START + 2 * HOUR_MS + 5)
        val buckets = (0 until 3).map { PERIOD_START + it * HOUR_MS until PERIOD_START + (it + 1) * HOUR_MS }

        val totals = dao.observeBucketTotals(buckets).first()

        assertEquals(listOf(0, 1, 2), totals.map { it.bucket })
        assertEquals(listOf(2, 0, 1), totals.map { it.plays })
        assertEquals(listOf(360_000L, 0L, 180_000L), totals.map { it.listenedMs })
    }

    @Test
    fun `a period's totals count plays, time and distinct tracks in one pass`() = runTest {
        givenPlays(givenTrack("A", artist = "X"), times = 2)
        givenPlays(givenTrack("B", artist = "X"), times = 1)
        givenPlays(givenTrack("C", artist = "X"), times = 1, at = PERIOD_START - 1)

        val totals = dao.observeTotalsInRange(PERIOD_START, PERIOD_END).first()

        assertEquals(PlayTotals(plays = 3, listenedMs = 540_000L, uniqueTracks = 2), totals)
    }

    @Test
    fun `an album's week sees a play stored while it is watched`() = runTest {
        val albumId = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "Queen"))
        val track = givenTrack("Bohemian Rhapsody", artist = "Queen", albumId = albumId)

        dao.observeAlbumPlays(albumId, PERIOD_START, PERIOD_END).test {
            assertEquals(0, awaitItem().size)
            givenPlays(track, times = 1)
            assertEquals(listOf(PERIOD_START + 1), awaitItem().map { it.playedAt })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an artist's week sees a play stored while it is watched`() = runTest {
        val track = givenTrack("Starboy", artist = "The Weeknd feat. Daft Punk")
        val artistId = requireNotNull(database.artistDao().getByName("Daft Punk")).id

        dao.observeArtistPlays(artistId, PERIOD_START, PERIOD_END).test {
            assertEquals(0, awaitItem().size)
            givenPlays(track, times = 2, inStatistics = false)
            givenPlays(track, times = 1)
            var plays = awaitItem()
            while (plays.isEmpty()) plays = awaitItem()
            assertEquals(1, plays.size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a hidden track counts in no total, chart or card, and comes back with the undo`() = runTest {
        val albumId = database.albumDao().insert(AlbumEntity(name = "Greatest Hits", artist = "Queen"))
        val hidden = givenTrack("Bohemian Rhapsody", artist = "Queen", albumId = albumId)
        val artistId = requireNotNull(database.artistDao().getByName("Queen")).id
        givenPlays(hidden, times = 2)
        givenPlays(givenTrack("Waterloo", artist = "ABBA"), times = 1, at = PERIOD_START + 10)
        val hour = listOf(PERIOD_START until PERIOD_START + HOUR_MS)

        dao.observeBucketTotals(hour).test {
            assertEquals(3, awaitItem().single().plays)

            database.trackDao().setHidden(listOf(hidden), true)
            assertEquals(BucketTotals(bucket = 0, plays = 1, listenedMs = 180_000L), awaitItem().single())
            assertEquals(PlayTotals(1, 180_000L, 1), dao.observeTotalsInRange(PERIOD_START, PERIOD_END).first())
            assertEquals(180_000L, dao.getListeningTimeInRange(PERIOD_START, PERIOD_END).first())
            assertEquals(1, dao.getUniqueTrackCountInRange(PERIOD_START, PERIOD_END).first())
            assertEquals(listOf(PERIOD_START + 10), dao.observePlayTimesSince(PERIOD_START).first())
            assertEquals(PERIOD_START + 10, dao.observeEarliestCountedPlayAt().first())
            assertEquals(0, dao.observeAlbumPlays(albumId, PERIOD_START, PERIOD_END).first().size)
            assertEquals(0, dao.observeArtistPlays(artistId, PERIOD_START, PERIOD_END).first().size)

            database.trackDao().setHidden(listOf(hidden), false)
            assertEquals(3, awaitItem().single().plays)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `on this day lists the visible tracks as they are now, last played first`() = runTest {
        val first = givenTrack("First", artist = "X")
        val second = givenTrack("Second", artist = "X")
        val lastYear = LocalDate.of(2025, 6, 14).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val today = LocalDate.of(2026, 6, 14).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        givenPlays(first, times = 1, at = lastYear)
        givenPlays(second, times = 2, at = lastYear + 10)

        dao.getOnThisDay(month = 6, day = 14, todayStartMs = today, limit = 10).test {
            assertEquals(listOf("Second", "First"), awaitItem().map { it.title })

            database.trackDao().setHidden(listOf(second), true)
            assertEquals(listOf("First"), awaitItem().map { it.title })
            cancelAndIgnoreRemainingEvents()
        }
        assertEquals(1, dao.getOnThisDay(month = 6, day = 14, todayStartMs = today, limit = 1).first().size)
    }

    private suspend fun givenTrack(title: String, artist: String, albumId: Long? = null): Long {
        val trackId = database.trackDao().insert(
            TrackEntity(
                title = title,
                artist = artist,
                album = albumId?.let { "Greatest Hits" },
                albumId = albumId,
                duration = 200_000L,
                filePath = "/music/$artist/$title.mp3",
                fileName = "$title.mp3",
                fileSize = 1L,
            ),
        )
        val artistDao = database.artistDao()
        val links = creditedArtists(artist).mapIndexed { position, name ->
            val artistId = artistDao.insert(ArtistEntity(name = name)).takeIf { it != -1L }
                ?: requireNotNull(artistDao.getByName(name)).id
            TrackArtistEntity(trackId, artistId, position)
        }
        artistDao.insertLinks(links)
        return trackId
    }

    @Suppress("LongParameterList")
    private suspend fun givenPlays(
        trackId: Long,
        times: Int,
        at: Long = PERIOD_START + 1,
        durationMs: Long = 180_000L,
        heard: Boolean = true,
        inStatistics: Boolean = true,
    ) {
        dao.insertAll(
            List(times) {
                PlaybackHistoryEntity(
                    trackId = trackId,
                    playedAt = at + it,
                    durationPlayed = durationMs,
                    heard = heard,
                    inStatistics = inStatistics,
                )
            },
        )
    }

    private companion object {
        const val PERIOD_START = 1_700_000_000_000L
        const val PERIOD_END = PERIOD_START + 7 * 24 * 3_600_000L
        const val HOUR_MS = 3_600_000L
    }
}

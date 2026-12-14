package dev.loklifay.kitsu.service.playback

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.NoSampleRenderer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.PlaybackPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.session.QueueItems
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Uses a real player: ExoPlayer decides whether an ended queue plays on. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class QueueContinuationPlaybackTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var player: ExoPlayer
    private val scope = TestScope(UnconfinedTestDispatcher())

    @Before
    fun setUp() {
        // Nothing is rendered; the clock alone advances the player.
        player = ExoPlayer.Builder(
            ApplicationProvider.getApplicationContext(),
            RenderersFactory { _, _, _, _, _ -> arrayOf(NothingRenderer) },
        ).setLooper(Looper.getMainLooper()).build()
    }

    @After
    fun tearDown() = player.release()

    @Test
    fun `the queue plays on into the similar track it was given`() {
        val similar = item("9", wav("similar.wav", seconds = 60))
        val trackDao = mockk<TrackDao> {
            coEvery { getTracksByGenre("Synthwave", any()) } returns listOf(entity(9))
        }
        QueueContinuation(
            trackDao = trackDao,
            items = mockk<QueueItems> { every { of(any<TrackEntity>()) } returns similar },
            castCoordinator = mockk(relaxed = true),
            userPreferencesRepository = mockk<UserPreferencesRepository> {
                every { playbackPreferences } returns flowOf(PlaybackPreferences(autoPlaySimilar = true))
            },
            scope = scope,
            ioDispatcher = UnconfinedTestDispatcher(scope.testScheduler),
        ).attach(
            PlaybackHost(
                exoPlayer = player,
                endlessPlayer = EndlessShufflePlayer(player),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        player.setMediaItem(item("7", wav("last.wav", seconds = 1)))
        player.prepare()
        player.play()

        settleUntil { player.currentMediaItem?.mediaId == "9" && player.playbackState == Player.STATE_READY }

        assertEquals(1, player.currentMediaItemIndex)
        assertTrue(player.isPlaying)
    }

    private fun settleUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TIMEOUT_NANOS
        while (!condition()) {
            assertTrue("The player never got there", System.nanoTime() < deadline)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(STEP_MS))
            Thread.sleep(1)
        }
    }

    private fun item(id: String, file: File) = MediaItem.Builder()
        .setMediaId(id)
        .setUri("file://${file.absolutePath.replace('\\', '/').let { if (it.startsWith("/")) it else "/$it" }}")
        .setMediaMetadata(MediaMetadata.Builder().setGenre("Synthwave").build())
        .build()

    /** Eight-bit mono silence at 8 kHz. */
    private fun wav(name: String, seconds: Int): File = folder.newFile(name).also { file ->
        val dataSize = SAMPLE_RATE * seconds
        RandomAccessFile(file, "rw").use { out ->
            fun int(value: Int) = out.writeInt(Integer.reverseBytes(value))
            fun short(value: Int) = out.writeShort(java.lang.Short.reverseBytes(value.toShort()).toInt())
            out.writeBytes("RIFF")
            int(36 + dataSize)
            out.writeBytes("WAVEfmt ")
            int(16)
            short(1)
            short(1)
            int(SAMPLE_RATE)
            int(SAMPLE_RATE)
            short(1)
            short(8)
            out.writeBytes("data")
            int(dataSize)
            out.write(ByteArray(dataSize) { 0x80.toByte() })
        }
    }

    private fun entity(id: Long) = TrackEntity(
        id = id,
        title = "Odd Look",
        artist = "Kavinsky",
        genre = "Synthwave",
        duration = 60_000L,
        filePath = "/music/odd-look.wav",
        fileName = "odd-look.wav",
        fileSize = 0L,
        dateAdded = 0L,
        dateModified = 0L,
    )

    private object NothingRenderer : NoSampleRenderer() {
        override fun getName() = "nothing"

        override fun render(positionUs: Long, elapsedRealtimeUs: Long) = Unit
    }

    private companion object {
        const val SAMPLE_RATE = 8_000
        const val STEP_MS = 20L
        const val TIMEOUT_NANOS = 20_000_000_000L
    }
}

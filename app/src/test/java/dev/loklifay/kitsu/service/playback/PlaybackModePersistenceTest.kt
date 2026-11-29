package dev.loklifay.kitsu.service.playback

import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Test

/**
 * Shuffle and repeat outlive the service and are saved by watching the player, since the widget,
 * Android Auto and the headset bypass the app's own toggles.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackModePersistenceTest {

    private val player = mockk<Player>(relaxed = true)
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)
    private val listener = slot<Player.Listener>()

    private fun attach(
        shuffle: Boolean = false,
        repeat: Int = Player.REPEAT_MODE_OFF,
        dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ): PlaybackModePersistence {
        coEvery { preferences.readPreference(PreferenceKeys.SHUFFLE_ENABLED, false) } returns shuffle
        coEvery { preferences.readPreference(PreferenceKeys.REPEAT_MODE, Player.REPEAT_MODE_OFF) } returns repeat
        every { player.addListener(capture(listener)) } returns Unit

        val modes = PlaybackModePersistence(
            userPreferencesRepository = preferences,
            scope = TestScope(dispatcher),
        )
        modes.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
        return modes
    }

    @Test
    fun `a new session gets the stored modes back`() {
        attach(shuffle = true, repeat = Player.REPEAT_MODE_ONE)

        verify { player.shuffleModeEnabled = true }
        verify { player.repeatMode = Player.REPEAT_MODE_ONE }
    }

    @Test
    fun `the restore is not written back`() {
        every { player.shuffleModeEnabled = any() } answers {
            listener.captured.onShuffleModeEnabledChanged(firstArg())
        }

        attach(shuffle = true, repeat = Player.REPEAT_MODE_ONE)

        coVerify(exactly = 0) { preferences.updatePreference(any<Preferences.Key<Boolean>>(), any()) }
    }

    /** A toggle from the widget while the stored modes were still being read is the newer choice. */
    @Test
    fun `a mode changed during the restore is kept`() {
        val dispatcher = StandardTestDispatcher()
        attach(shuffle = true, dispatcher = dispatcher)

        listener.captured.onShuffleModeEnabledChanged(false)
        dispatcher.scheduler.advanceUntilIdle()

        verify(exactly = 0) { player.shuffleModeEnabled = true }
    }

    @Test
    fun `a mode changed outside the app is written down`() {
        attach()
        every { player.shuffleModeEnabled } returns true
        every { player.repeatMode } returns Player.REPEAT_MODE_ALL

        listener.captured.onShuffleModeEnabledChanged(true)

        coVerify { preferences.updatePreference(PreferenceKeys.SHUFFLE_ENABLED, true) }
        coVerify { preferences.updatePreference(PreferenceKeys.REPEAT_MODE, Player.REPEAT_MODE_ALL) }
    }

    @Test
    fun `detaching drops the listener`() {
        val modes = attach()

        modes.detach()

        verify { player.removeListener(any()) }
    }
}

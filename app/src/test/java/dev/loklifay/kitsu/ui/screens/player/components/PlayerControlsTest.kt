package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ⏮/⏭ come in two layouts: a tap changes the track and a hold restarts it or seeks forward, or,
 * with the seek setting on, a tap seeks by the configured seconds and a hold changes the track.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerControlsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private fun show(tapSeek: TapSeek?) {
        rule.setContent {
            PlayerControls(
                isPlaying = true,
                shuffleEnabled = false,
                repeatMode = RepeatMode.OFF,
                onPlayPause = {},
                onPrevious = { calls += "previous" },
                onRestart = { calls += "restart" },
                onNext = { calls += "next" },
                onSeekForward = { calls += "seek forward" },
                onToggleShuffle = {},
                onCycleRepeat = {},
                onSeekBack = { calls += "seek back" },
                tapSeek = tapSeek,
            )
        }
    }

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    @Test
    fun `a tap skips and a hold restarts or seeks forward by default`() {
        show(tapSeek = null)

        rule.onNodeWithContentDescription(string(R.string.player_previous)).performClick()
        rule.onNodeWithContentDescription(string(R.string.player_previous)).performTouchInput { longClick() }
        rule.onNodeWithContentDescription(string(R.string.player_next)).performClick()
        rule.onNodeWithContentDescription(string(R.string.player_next)).performTouchInput { longClick() }

        assertEquals(listOf("previous", "restart", "next", "seek forward"), calls)
    }

    @Test
    fun `with the seek setting a tap seeks and a hold skips`() {
        show(tapSeek = TapSeek(backSeconds = 5, forwardSeconds = 15))
        val back = string(R.string.player_seek_back_by, 5)
        val forward = string(R.string.player_seek_forward_by, 15)

        rule.onNodeWithContentDescription(back).performClick()
        rule.onNodeWithContentDescription(back).performTouchInput { longClick() }
        rule.onNodeWithContentDescription(forward).performClick()
        rule.onNodeWithContentDescription(forward).performTouchInput { longClick() }

        assertEquals(listOf("seek back", "previous", "seek forward", "next"), calls)
    }
}

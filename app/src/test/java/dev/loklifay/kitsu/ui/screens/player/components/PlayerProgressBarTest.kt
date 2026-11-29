package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Right after a track change the player replaces the library's duration with the one it read from
 * the file. A gesture already under the finger must survive that and seek against the new length.
 */
@RunWith(RobolectricTestRunner::class)
class PlayerProgressBarTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var durationMs by mutableLongStateOf(LIBRARY_DURATION_MS)
    private var seekedTo: Long? = null

    private fun show() {
        rule.setContent {
            PlayerProgressBar(
                positionMs = 0L,
                durationMs = durationMs,
                accentColor = Color.White,
                onSeek = { seekedTo = it },
                modifier = Modifier.testTag(BAR_TAG),
            )
        }
    }

    private fun settleDuration() {
        durationMs = PLAYER_DURATION_MS
        rule.waitForIdle()
    }

    @Test
    fun `a tap survives the duration settling under the finger`() {
        show()

        rule.onNodeWithTag(BAR_TAG).performTouchInput { down(center) }
        settleDuration()
        rule.onNodeWithTag(BAR_TAG).performTouchInput { up() }
        rule.waitForIdle()

        val position = checkNotNull(seekedTo) { "the tap was dropped" }
        assertEquals(PLAYER_DURATION_MS / 2, position, TOLERANCE_MS)
    }

    @Test
    fun `a drag survives the duration settling under the finger`() {
        show()

        rule.onNodeWithTag(BAR_TAG).performTouchInput {
            down(Offset(width * 0.2f, centerY))
            moveTo(Offset(width * 0.5f, centerY))
        }
        settleDuration()
        rule.onNodeWithTag(BAR_TAG).performTouchInput {
            moveTo(Offset(width * 0.75f, centerY))
            up()
        }
        rule.waitForIdle()

        val position = checkNotNull(seekedTo) { "the drag was cancelled" }
        assertEquals(PLAYER_DURATION_MS * 3 / 4, position, TOLERANCE_MS)
    }

    private fun assertEquals(expected: Long, actual: Long, tolerance: Long) =
        assertEquals(expected.toDouble(), actual.toDouble(), tolerance.toDouble())

    private companion object {
        const val BAR_TAG = "progress_bar"
        const val LIBRARY_DURATION_MS = 215_000L
        const val PLAYER_DURATION_MS = 215_046L

        /** The bar is padded on both sides, so the centre of the node is not exactly the centre of the track. */
        const val TOLERANCE_MS = 20_000L
    }
}

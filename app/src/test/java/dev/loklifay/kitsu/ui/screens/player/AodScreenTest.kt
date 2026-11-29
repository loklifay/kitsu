package dev.loklifay.kitsu.ui.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.screens.player.components.VisualizerStyle
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The always-on screen is assembled from independent parts, and a tap anywhere on it leaves the
 * mode, which is exactly what a button sitting on it must not do.
 */
@RunWith(RobolectricTestRunner::class)
class AodScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val track = Track(
        id = 1,
        title = "Nightcall",
        artist = "Kavinsky",
        duration = DURATION_MS,
        filePath = "/music/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
    )

    private var exits = 0
    private var playPauses = 0

    private fun show(vararg elements: AodElement, isPlaying: Boolean = true) {
        rule.setContent {
            AodScreen(
                track = track,
                isPlaying = isPlaying,
                elements = elements.toList(),
                positionFlow = MutableStateFlow(0L),
                durationMs = DURATION_MS,
                visualizerStyle = VisualizerStyle.OFF,
                accentColor = androidx.compose.ui.graphics.Color.White,
                visualizerSensitivity = 50,
                visualizerSmoothness = 50,
                brightnessPercent = 5,
                onPlayPause = { playPauses++ },
                onPrevious = {},
                onNext = {},
                onExit = { exits++ },
            )
        }
    }

    @Test
    fun `a part is drawn only while its own switch is on`() {
        show(AodElement.CLOCK)

        assertTrue(rule.onAllNodesWithText(track.title).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithContentDescription(PAUSE).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText(DURATION_TEXT).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun `switching parts on puts them on the screen`() {
        show(AodElement.CLOCK, AodElement.TRACK, AodElement.PROGRESS, AodElement.CONTROLS)

        rule.onNodeWithText(track.title).assertIsDisplayed()
        rule.onNodeWithText(track.artist).assertIsDisplayed()
        rule.onNodeWithContentDescription(PAUSE).assertIsDisplayed()
        rule.onNodeWithText(DURATION_TEXT).assertIsDisplayed()
    }

    @Test
    fun `pressing a control works the player instead of closing the mode`() {
        show(AodElement.CONTROLS)

        rule.onNodeWithContentDescription(PAUSE).performClick()

        assertEquals(1, playPauses)
        assertEquals(0, exits)
    }

    @Test
    fun `tapping anywhere else still leaves the mode`() {
        show(AodElement.CLOCK, AodElement.TRACK)

        rule.onNodeWithText(track.title).performClick()

        assertEquals(1, exits)
    }

    @Test
    fun `the controls fade away on their own and the next tap brings them back`() {
        show(AodElement.CONTROLS)
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(IDLE_MS + FADE_MS)
        rule.onNodeWithContentDescription(PAUSE).assertIsNotEnabled()
        // Injected gestures need the frames the manual clock was holding back.
        rule.mainClock.autoAdvance = true

        // Faded, the row itself takes the tap: it wakes instead of pressing anything or exiting.
        rule.onNodeWithContentDescription(PAUSE).performClick()
        assertEquals("the first tap must only wake", 0, playPauses)
        assertEquals("waking must not leave the mode", 0, exits)

        // Awake again, the same tap reaches the button underneath.
        rule.onNodeWithContentDescription(PAUSE).performClick()
        assertEquals(1, playPauses)
    }

    private companion object {
        const val IDLE_MS = 60_000L
        const val FADE_MS = 2_000L
        const val DURATION_MS = 185_000L
        const val DURATION_TEXT = "3:05"
        const val PAUSE = "Pause"
    }
}

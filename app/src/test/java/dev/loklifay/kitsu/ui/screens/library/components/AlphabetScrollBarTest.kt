package dev.loklifay.kitsu.ui.screens.library.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The letter bubble has to sit beside the letter it shows: offset from the bar's centre by a
 * distance measured from its top, it would float roughly half a bar below it.
 */
@RunWith(RobolectricTestRunner::class)
class AlphabetScrollBarTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val letters = setOf('A', 'B', 'C', 'D', 'E')
    private val barHeight = 400.dp
    private var selected: Char? = null

    /** More first letters than any short bar can give a legible row to. */
    private val crowded = ('A'..'Z').toList() + ('А'..'Я').take(14)

    private fun show() {
        rule.setContent {
            Box(modifier = Modifier.height(barHeight)) {
                AlphabetScrollBar(
                    onLetterSelect = { selected = it },
                    availableLetters = letters,
                    modifier = Modifier.testTag(BAR_TAG),
                )
            }
        }
    }

    private fun showCrowded(mode: AlphabetBarMode, currentLetter: Char? = null) {
        rule.setContent {
            Box(modifier = Modifier.height(SHORT_BAR_HEIGHT.dp)) {
                AlphabetScrollBar(
                    onLetterSelect = { selected = it },
                    availableLetters = crowded.toSet(),
                    mode = mode,
                    currentLetter = { currentLetter },
                    modifier = Modifier.testTag(BAR_TAG),
                )
            }
        }
    }

    private fun isRendered(letter: Char): Boolean =
        rule.onAllNodesWithText(letter.toString()).fetchSemanticsNodes().isNotEmpty()

    /** Holds the finger down on the bar: the bubble only shows while a drag is in progress. */
    private fun dragTo(fraction: Float) {
        rule.onNodeWithTag(BAR_TAG).performTouchInput {
            down(Offset(centerX, height * 0.05f))
            moveTo(Offset(centerX, height * fraction))
        }
        rule.waitForIdle()
    }

    @Test
    fun `dragging picks the letter under the finger`() {
        show()

        // Five letters over the full height: 0.7 lands inside the fourth row.
        dragTo(fraction = 0.7f)

        assertEquals('D', selected)
    }

    @Test
    fun `the bubble sits beside the letter it shows`() {
        show()

        dragTo(fraction = 0.7f)

        val bar = rule.onNodeWithTag(BAR_TAG).getBoundsInRoot()
        val nodes = rule.onAllNodesWithText("D")
        nodes.assertCountEquals(2)

        val first = nodes[0].getBoundsInRoot()
        val second = nodes[1].getBoundsInRoot()
        // The bubble is the one drawn to the left of the bar; the other is the row in the bar.
        val (bubble, row) = if (first.left < bar.left) first to second else second to first

        assertTrue("bubble should sit left of the bar", bubble.left < bar.left)
        val bubbleCenter = bubble.top + bubble.height / 2
        val rowCenter = row.top + row.height / 2
        assertTrue(
            "bubble centre $bubbleCenter should track the letter centre $rowCenter",
            (bubbleCenter - rowCenter).value.let { if (it < 0) -it else it } <= TOLERANCE_DP,
        )
    }

    @Test
    fun `grouping keeps the bar readable by giving a row to several letters at once`() {
        showCrowded(AlphabetBarMode.GROUPED)

        // Every letter on its own row would turn the bar into a solid smear of clipped glyphs.
        assertTrue("some letters must share a row", crowded.count { isRendered(it) } < crowded.size)
        assertTrue("the alphabet still starts where it did", isRendered(crowded.first()))
    }

    @Test
    fun `grouping costs no precision - the finger still picks a letter no row shows`() {
        showCrowded(AlphabetBarMode.GROUPED)

        dragTo(fraction = 0.7f)

        assertEquals(crowded[(crowded.size * 0.7f).toInt()], selected)
    }

    @Test
    fun `the scrolling window follows where the library actually is`() {
        showCrowded(AlphabetBarMode.SCROLL, currentLetter = crowded[30])

        assertTrue("the letter the list is on must be in view", isRendered(crowded[30]))
        assertTrue("letters a window away must not be", !isRendered(crowded.first()))
    }

    private companion object {
        const val BAR_TAG = "alphabet_bar"
        const val TOLERANCE_DP = 8f
        const val SHORT_BAR_HEIGHT = 200
    }
}

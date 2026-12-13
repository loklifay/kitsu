package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A switched-off row keeps its place but cannot be dragged, and a new order is reported only once
 * the finger lets go.
 */
@RunWith(RobolectricTestRunner::class)
class ReorderableToggleListTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var reportedOrder: List<String>? = null
    private var toggled: String? = null

    /** Rows that follow what the list reports, as the settings screens feed them back. */
    private fun showLive() {
        rule.setContent {
            var order by remember { mutableStateOf(IDS) }
            var hidden by remember { mutableStateOf(emptySet<String>()) }
            ReorderableToggleList(
                rows = order.map { ToggleRow(id = it, label = it, visible = it !in hidden) },
                onOrderChange = {
                    reportedOrder = it
                    order = it
                },
                onToggleVisible = { id -> hidden = if (id in hidden) hidden - id else hidden + id },
            )
        }
    }

    private fun rowHeight() = rule.onNodeWithText("beta").getBoundsInRoot().top -
        rule.onNodeWithText("alpha").getBoundsInRoot().top

    private fun show(hidden: Set<String> = emptySet()) {
        rule.setContent {
            ReorderableToggleList(
                rows = IDS.map { ToggleRow(id = it, label = it, visible = it !in hidden) },
                onOrderChange = { reportedOrder = it },
                onToggleVisible = { toggled = it },
            )
        }
    }

    @Test
    fun `the eye reports the row it belongs to`() {
        show()

        rule.onAllNodesWithContentDescription(HIDE)[1].performClick()

        assertEquals("beta", toggled)
    }

    @Test
    fun `a switched-off row keeps its place but loses its handle`() {
        show(hidden = setOf("beta"))

        rule.onNodeWithText("beta").assertExists()
        rule.onAllNodesWithContentDescription(REORDER).assertCountEquals(IDS.size - 1)
    }

    @Test
    fun `dragging a row one place down reports the new order on release`() {
        show()

        // The row is taller than its label, so the step is measured between two rows instead.
        val rowHeight = rule.onNodeWithText("beta").getBoundsInRoot().top -
            rule.onNodeWithText("alpha").getBoundsInRoot().top
        rule.onAllNodesWithContentDescription(REORDER)[0].performTouchInput {
            down(center)
            advanceEventTime(LONG_PRESS_MS)
            // Past a whole row, not merely up to it: the swap happens once the dragged row fully
            // covers its neighbour, and a pixel short of that is still no move.
            moveBy(Offset(0f, rowHeight.toPx() * 1.5f))
            up()
        }
        rule.waitForIdle()

        assertEquals(listOf("beta", "alpha", "gamma"), reportedOrder)
    }

    @Test
    fun `a drag too small to cross a row leaves the order alone`() {
        show()

        rule.onAllNodesWithContentDescription(REORDER)[0].performTouchInput {
            down(center)
            advanceEventTime(LONG_PRESS_MS)
            moveBy(Offset(0f, 4f))
            up()
        }
        rule.waitForIdle()

        assertEquals(IDS, reportedOrder)
    }

    @Test
    fun `a second drag moves the row now under the finger`() {
        showLive()
        val step = rowHeight()

        repeat(2) {
            rule.onAllNodesWithContentDescription(REORDER)[0].performTouchInput {
                down(center)
                advanceEventTime(LONG_PRESS_MS)
                moveBy(Offset(0f, step.toPx() * 1.5f))
                up()
            }
            rule.waitForIdle()
        }

        assertEquals(IDS, reportedOrder)
    }

    @Test
    fun `a drag in small steps carries the row two places down`() {
        showLive()
        val step = rowHeight()

        rule.onAllNodesWithContentDescription(REORDER)[0].performTouchInput {
            down(center)
            advanceEventTime(LONG_PRESS_MS)
            repeat(SMALL_STEPS) { moveBy(Offset(0f, step.toPx() * 2.5f / SMALL_STEPS)) }
            up()
        }
        rule.waitForIdle()

        assertEquals(listOf("beta", "gamma", "alpha"), reportedOrder)
    }

    @Test
    fun `after a row is hidden and shown again a drag still carries its row two places down`() {
        showLive()
        val step = rowHeight()
        rule.onAllNodesWithContentDescription(HIDE)[2].performClick()
        rule.onNodeWithContentDescription(SHOW).performClick()

        rule.onAllNodesWithContentDescription(REORDER)[0].performTouchInput {
            down(center)
            advanceEventTime(LONG_PRESS_MS)
            repeat(SMALL_STEPS) { moveBy(Offset(0f, step.toPx() * 2.5f / SMALL_STEPS)) }
            up()
        }
        rule.waitForIdle()

        assertEquals(listOf("beta", "gamma", "alpha"), reportedOrder)
    }

    private companion object {
        val IDS = listOf("alpha", "beta", "gamma")
        const val HIDE = "Hide"
        const val SHOW = "Show"
        const val REORDER = "Reorder"
        const val LONG_PRESS_MS = 600L
        const val SMALL_STEPS = 10
    }
}

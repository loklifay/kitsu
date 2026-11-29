package dev.loklifay.kitsu.ui.screens.library.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The rail indexes the data, but scrolls the lazy list, and the two only line up once whatever the
 * list emits ahead of the data is accounted for.
 */
@RunWith(RobolectricTestRunner::class)
class AlphabetIndexTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val names = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel")

    private lateinit var listState: LazyListState

    private fun show(label: ((String) -> String)?, leadingItems: Int) {
        rule.setContent {
            listState = rememberLazyListState()
            Box(modifier = Modifier.height(LIST_HEIGHT.dp)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    repeat(leadingItems) { index -> item(key = "lead$index") { Text("lead$index") } }
                    items(names, key = { it }) { name ->
                        Text(text = name, modifier = Modifier.height(ROW_HEIGHT.dp))
                    }
                }
                AlphabetIndex(
                    items = names,
                    listState = listState,
                    label = label,
                    leadingItems = leadingItems,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .testTag(RAIL_TAG),
                )
            }
        }
    }

    /** Taps the rail on the row that belongs to [index] of eight equal ones. */
    private fun tapLetter(index: Int) {
        // The letters are folded on Dispatchers.Default, which waitForIdle does not wait for.
        rule.waitUntil { rule.onAllNodesWithTag(RAIL_TAG).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(RAIL_TAG).performTouchInput {
            val y = height * (index + 0.5f) / names.size
            down(Offset(centerX, y))
            up()
        }
        rule.waitForIdle()
    }

    @Test
    fun `a leading item shifts what the rail scrolls to`() {
        show(label = { it }, leadingItems = 1)

        tapLetter(4)

        assertEquals(4 + 1, listState.firstVisibleItemIndex)
    }

    @Test
    fun `without a leading item the letter is the row`() {
        show(label = { it }, leadingItems = 0)

        tapLetter(4)

        assertEquals(4, listState.firstVisibleItemIndex)
    }

    @Test
    fun `a list that is not sorted by the label carries no rail at all`() {
        show(label = null, leadingItems = 0)

        assertTrue(rule.onAllNodesWithTag(RAIL_TAG).fetchSemanticsNodes().isEmpty())
    }

    private companion object {
        const val RAIL_TAG = "alphabet_rail"
        const val LIST_HEIGHT = 300

        // Tall enough that the list can actually scroll every letter to its top.
        const val ROW_HEIGHT = 200
    }
}

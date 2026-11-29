package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The wheel is public API in `components/common`, and it lives inside sheets and dialogs. */
@RunWith(RobolectricTestRunner::class)
class NumberWheelTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /**
     * An empty list reaches the wheel as soon as a caller computes its values. Two things would throw
     * on it: `coerceIn` on an empty range, then `maxOf` on nothing.
     */
    @Test
    fun anEmptyWheelDrawsNothingInsteadOfCrashing() {
        rule.setContent {
            NumberWheel(values = emptyList(), value = 0, onValueChange = {})
        }

        rule.waitForIdle()
    }

    /** A preset that turns the wheel lands on its value: the rows it passes are not reported back. */
    @Test
    fun aValueSetFromOutsideIsReachedWithoutReportingTheRowsOnTheWay() {
        var value by mutableIntStateOf(15)
        val reported = mutableListOf<Int>()
        rule.setContent {
            NumberWheel(
                values = (0..59).toList(),
                value = value,
                onValueChange = {
                    reported += it
                    value = it
                },
                cyclic = true,
            )
        }
        rule.waitForIdle()

        value = 45
        rule.waitForIdle()

        assertEquals(emptyList<Int>(), reported)
        assertEquals(45, value)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun draggingAWheelPastItsStartLeavesTheSheetInPlace() {
        var value by mutableIntStateOf(0)
        rule.setContent {
            KitsuBottomSheet(onDismiss = {}) {
                Column {
                    Text(text = "Title", modifier = Modifier.testTag(TITLE))
                    NumberWheel(
                        values = (0..59).toList(),
                        value = value,
                        onValueChange = { value = it },
                        modifier = Modifier.width(80.dp).testTag(WHEEL),
                    )
                }
            }
        }
        rule.waitForIdle()
        val title = rule.onNodeWithTag(TITLE)
        val titleTop = title.getUnclippedBoundsInRoot().top

        rule.onNodeWithTag(WHEEL).performTouchInput { swipeDown(startY = top + 10f, endY = bottom - 10f) }
        rule.waitForIdle()

        assertEquals(titleTop, title.getUnclippedBoundsInRoot().top)
        assertEquals(0, value)
    }

    private companion object {
        const val TITLE = "title"
        const val WHEEL = "wheel"
    }
}

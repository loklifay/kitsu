package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ValueSlidersTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aRangeSliderInAScrollingListKeepsADragThatTurnsVertical() {
        var range by mutableStateOf(0f..1f)
        lateinit var list: LazyListState
        rule.setContent {
            list = rememberLazyListState()
            LazyColumn(state = list) {
                item {
                    ValueRangeSlider(
                        value = range,
                        onValueChange = { range = it },
                        modifier = Modifier.fillMaxWidth().testTag(SLIDER),
                    )
                }
                items(FILLER_ROWS) { Box(modifier = Modifier.fillMaxWidth().height(80.dp)) }
            }
        }

        rule.onNodeWithTag(SLIDER).performTouchInput {
            val start = Offset(left + THUMB_INSET_PX, centerY)
            down(start)
            repeat(DRAG_STEPS) { moveBy(Offset(STEP_PX, 0f)) }
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -STEP_PX)) }
            up()
        }
        rule.waitForIdle()

        assertNotEquals(0f, range.start)
        assertEquals("the list scrolled under the thumb", 0, list.firstVisibleItemScrollOffset)
    }

    @Test
    fun aRangeSliderFollowsItsValueAcrossItsOldEnd() {
        var range by mutableStateOf(0.1f..0.2f)
        rule.setContent {
            ValueRangeSlider(value = range, onValueChange = {}, modifier = Modifier.testTag(SLIDER))
        }

        range = 0.6f..0.8f
        rule.waitForIdle()

        val thumbs = rule.onAllNodesWithTag(SLIDER, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.children }
            .mapNotNull { it.config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }?.current }
        assertEquals(listOf(0.6f, 0.8f), thumbs)
    }

    private companion object {
        const val SLIDER = "slider"
        const val FILLER_ROWS = 30
        const val THUMB_INSET_PX = 10f
        const val DRAG_STEPS = 10
        const val STEP_PX = 12f
    }
}

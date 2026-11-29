package dev.loklifay.kitsu.ui.components.common

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Material3 1.4 pads a sheet by the status bar it overlaps, so a sheet topping out there keeps
 * re-anchoring after a drag. Robolectric reports no insets, so the status bar is dispatched by hand.
 */
@RunWith(RobolectricTestRunner::class)
class KitsuBottomSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun aSheetReachingTheStatusBarSettlesAfterADrag() {
        val contentHeight = mutableIntStateOf(0)
        rule.setContent {
            KitsuBottomSheet(onDismiss = {}) {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Box(modifier = Modifier.fillMaxWidth().height(contentHeight.intValue.dp).testTag(CONTENT))
                }
            }
        }
        val content = rule.onNodeWithTag(CONTENT, useUnmergedTree = true)

        // Around the height at which the sheet's top meets the status bar on Robolectric's 470-dp screen.
        for (height in 360..400 step 5) {
            rule.mainClock.autoAdvance = true
            contentHeight.intValue = height
            dispatchStatusBar()
            rule.waitForIdle()

            rule.mainClock.autoAdvance = false
            content.performTouchInput { swipeUp(startY = centerY, endY = 0f, durationMillis = 300) }
            val tops = List(SETTLE_FRAMES + STILL_FRAMES) {
                rule.mainClock.advanceTimeByFrame()
                content.getUnclippedBoundsInRoot().top.value
            }.takeLast(STILL_FRAMES)

            assertEquals("content $height dp is still moving: $tops", 1, tops.distinct().size)
        }
    }

    private fun dispatchStatusBar() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, STATUS_BAR_PX, 0, 0))
            .build()
        rootViews().forEach { ViewCompat.dispatchApplyWindowInsets(it, insets) }
    }

    /** The sheet lives in a dialog window of its own, which the compose rule does not expose. */
    private fun rootViews(): List<View> {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val instance = global.getMethod("getInstance").invoke(null)
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }.get(instance)
        return (views as List<*>).filterIsInstance<View>()
    }

    private companion object {
        const val CONTENT = "content"
        const val STATUS_BAR_PX = 40
        const val SETTLE_FRAMES = 60
        const val STILL_FRAMES = 30
    }
}

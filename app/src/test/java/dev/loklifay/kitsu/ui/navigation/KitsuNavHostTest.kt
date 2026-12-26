package dev.loklifay.kitsu.ui.navigation

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KitsuNavHostTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    @Test
    fun `the back gesture slides the open screen off the previous one at full size`() {
        show()
        val resting = bounds(OPEN)

        swipeBack(progress = 0.5f)

        val moved = bounds(OPEN)
        assertTrue("$moved", moved.left > resting.width * 0.4f && moved.left < resting.width * 0.6f)
        assertEquals(resting.height, moved.height, 1f)
        assertEquals(resting, bounds(PREVIOUS))
    }

    @Test
    fun `a cancelled back gesture leaves the open screen in place`() {
        show()
        val resting = bounds(OPEN)

        swipeBack(progress = 0.5f)
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.dispatchOnBackCancelled() }
        rule.waitForIdle()

        assertEquals(resting, bounds(OPEN))
        rule.onNodeWithTag(PREVIOUS).assertDoesNotExist()
    }

    private fun show() {
        rule.setContent {
            navController = rememberNavController()
            KitsuNavHost(navController, startDestination = SettingsRoute, tabs = allBottomNavItems) {
                composable<SettingsRoute> { NavScreen { Box(Modifier.fillMaxSize().testTag(PREVIOUS)) } }
                composable<AboutRoute> { NavScreen { Box(Modifier.fillMaxSize().testTag(OPEN)) } }
            }
        }
        rule.runOnIdle { navController.navigate(AboutRoute) }
        rule.waitForIdle()
    }

    private fun swipeBack(progress: Float) {
        val dispatcher = rule.activity.onBackPressedDispatcher
        rule.runOnIdle { dispatcher.dispatchOnBackStarted(backEvent(0f)) }
        rule.runOnIdle { dispatcher.dispatchOnBackProgressed(backEvent(progress)) }
        rule.waitForIdle()
    }

    private fun backEvent(progress: Float) =
        BackEventCompat(touchX = 0f, touchY = 0f, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)

    /** `boundsInRoot` is clipped to the root. */
    private fun bounds(tag: String): Rect {
        val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
        val topLeft = node.positionInRoot
        return Rect(topLeft.x, topLeft.y, topLeft.x + node.size.width, topLeft.y + node.size.height)
    }

    private companion object {
        const val OPEN = "open"
        const val PREVIOUS = "previous"
    }
}

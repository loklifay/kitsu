package dev.loklifay.kitsu.ui.components.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Switching from the drawer back to the bar must not leave an invisible scrim, seen as a single
 * "close navigation menu" node that covers the screen and swallows touch.
 */
@RunWith(RobolectricTestRunner::class)
class NavigationDrawerShellTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var useDrawer by mutableStateOf(true)
    private var clicks = 0

    private fun show() {
        rule.setContent {
            NavigationDrawerShell(
                enabled = useDrawer,
                drawerState = rememberDrawerState(DrawerValue.Closed),
                sheet = { Text("Menu") },
            ) {
                Button(onClick = { clicks++ }) { Text("Behind") }
            }
        }
    }

    @Test
    fun `content takes touches after the drawer mode is switched off`() {
        show()
        rule.waitForIdle()

        useDrawer = false
        rule.waitForIdle()
        rule.onNodeWithText("Behind").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun `and after it is switched back on`() {
        show()
        useDrawer = false
        rule.waitForIdle()
        useDrawer = true
        rule.waitForIdle()

        rule.onNodeWithText("Behind").performClick()

        assertEquals(1, clicks)
    }
}

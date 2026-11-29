package dev.loklifay.kitsu.ui.components.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.ui.navigation.SettingsGraphRoute
import dev.loklifay.kitsu.ui.navigation.allBottomNavItems
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * With labels on, five intrinsically sized tabs inside a fillMaxWidth Row would push the last one
 * (Settings) off screen, out of reach. A narrow width is the whole point here.
 */
@RunWith(RobolectricTestRunner::class)
class FloatingNavBarTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = rule.activity.getString(id)

    private var selected: Any? = null

    private fun showAt(
        width: Int,
        showLabels: Boolean = true,
        highlight: NavTabHighlight = NavTabHighlight.BRIGHTNESS,
    ) {
        rule.setContent {
            Box(modifier = Modifier.width(width.dp)) {
                FloatingNavBar(
                    navItems = allBottomNavItems,
                    selectedIndex = 0,
                    onItemSelect = { selected = it },
                    showLabels = showLabels,
                    highlight = highlight,
                )
            }
        }
    }

    @Test
    fun `all five tabs stay on screen at 320dp with labels`() {
        showAt(width = 320)

        allBottomNavItems.forEach { item ->
            rule.onNodeWithText(string(item.labelResId)).assertIsDisplayed()
        }
    }

    @Test
    fun `the last tab is still reachable at 320dp`() {
        showAt(width = 320)

        rule.onNodeWithText(string(allBottomNavItems.last().labelResId)).performClick()

        assertEquals(SettingsGraphRoute, selected)
    }

    @Test
    fun `labels off keeps every tab reachable by its icon`() {
        showAt(width = 320, showLabels = false)

        allBottomNavItems.forEach { item ->
            rule.onNodeWithContentDescription(string(item.labelResId)).assertIsDisplayed()
        }
        rule.onNodeWithContentDescription(string(allBottomNavItems.last().labelResId)).performClick()

        assertEquals(SettingsGraphRoute, selected)
    }

    @Test
    fun `without the pill the open tab is still announced as selected`() {
        showAt(width = 320, highlight = NavTabHighlight.BRIGHTNESS)

        rule.onNodeWithContentDescription(string(allBottomNavItems.first().labelResId)).assertIsSelected()
        rule.onNodeWithContentDescription(string(allBottomNavItems.last().labelResId)).assertIsNotSelected()
    }
}

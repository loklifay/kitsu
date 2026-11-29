package dev.loklifay.kitsu.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.WindowCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The bar icons follow the app's theme, and turn light while a dark-backdrop screen is up, however
 * two such screens overlap on their way in and out.
 */
@RunWith(RobolectricTestRunner::class)
class DarkBackdropsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val backdrops = DarkBackdrops()
    private var darkTheme by mutableStateOf(false)
    private var playerShown by mutableStateOf(false)
    private var lyricsShown by mutableStateOf(false)

    private fun show() {
        rule.setContent {
            SystemBarsAppearance(rule.activity, darkTheme, backdrops)
            CompositionLocalProvider(LocalDarkBackdrops provides backdrops) {
                if (playerShown) DarkBackdropSystemBars()
                if (lyricsShown) DarkBackdropSystemBars()
            }
        }
        rule.waitForIdle()
    }

    private val lightIcons: Boolean
        get() = WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView)
            .let { !it.isAppearanceLightStatusBars && !it.isAppearanceLightNavigationBars }

    @Test
    fun `a light theme gets dark icons and a dark one light icons`() {
        show()
        assertFalse(lightIcons)

        darkTheme = true
        rule.waitForIdle()

        assertTrue(lightIcons)
    }

    @Test
    fun `a dark backdrop turns the icons light in the light theme`() {
        show()

        playerShown = true
        rule.waitForIdle()
        assertTrue(lightIcons)

        playerShown = false
        rule.waitForIdle()
        assertFalse(lightIcons)
    }

    @Test
    fun `the first of two overlapping backdrops to leave does not clear the other`() {
        playerShown = true
        show()

        lyricsShown = true
        rule.waitForIdle()
        playerShown = false
        rule.waitForIdle()

        assertEquals(1, backdrops.count)
        assertTrue(lightIcons)
    }
}

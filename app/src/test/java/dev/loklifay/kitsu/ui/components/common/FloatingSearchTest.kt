package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.loklifay.kitsu.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The field owns the query text; the screen's view model hears about every change, the clear button's too. */
@RunWith(RobolectricTestRunner::class)
class FloatingSearchTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val heard = mutableListOf<String>()

    private fun show(initial: String = "") {
        rule.setContent {
            val query = rememberQueryState(initial) { heard += it }
            FloatingSearchField(state = query, placeholder = "")
        }
    }

    @Test
    fun `typing reaches the view model`() {
        show()

        rule.onNode(hasSetTextAction()).performTextInput("ro")
        rule.waitForIdle()

        assertEquals("ro", heard.last())
    }

    @Test
    fun `clearing the field tells the view model the query is gone`() {
        show(initial = "Rock")

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.action_clear)).performClick()
        rule.waitForIdle()

        assertEquals(listOf("Rock", ""), heard)
    }

    @Test
    fun `a query restored after the process died reaches the new view model`() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            val query = rememberQueryState("") { heard += it }
            FloatingSearchField(state = query, placeholder = "")
        }
        rule.onNode(hasSetTextAction()).performTextInput("ro")
        rule.waitForIdle()
        heard.clear()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        assertEquals(listOf("ro"), heard)
    }
}

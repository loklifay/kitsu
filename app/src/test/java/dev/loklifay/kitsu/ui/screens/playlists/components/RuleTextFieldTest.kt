package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The rule value comes back through a StateFlow one dispatch late. Echoed straight into the field, a
 * stale value would overwrite what had been typed since; here the test decides when each echo lands.
 */
@RunWith(RobolectricTestRunner::class)
class RuleTextFieldTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var value by mutableStateOf("")
    private val sent = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            RuleTextField(value = value, onValueChange = { sent += it }, modifier = Modifier.testTag(FIELD))
        }
    }

    @Test
    fun `a late echo does not undo what was typed after it`() {
        show()
        rule.onNodeWithTag(FIELD).performTextInput("a")
        rule.onNodeWithTag(FIELD).performTextInput("b")
        rule.waitForIdle()

        value = "a"
        rule.waitForIdle()

        rule.onNodeWithTag(FIELD).assertTextEquals("ab")
        assertEquals(listOf("a", "ab"), sent)
    }

    @Test
    fun `a value set elsewhere replaces the text`() {
        show()
        rule.onNodeWithTag(FIELD).performTextInput("ro")
        rule.waitForIdle()
        value = "ro"
        rule.waitForIdle()

        value = "Rock"
        rule.waitForIdle()

        rule.onNodeWithTag(FIELD).assertTextEquals("Rock")
        assertEquals(listOf("ro"), sent)
    }
}

private const val FIELD = "field"

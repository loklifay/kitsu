package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Wi-Fi PIN and the wheel's keypad take only some characters, and no more than they can hold. */
@RunWith(RobolectricTestRunner::class)
class KitsuTextFieldTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = TextFieldState()

    private fun show() {
        rule.setContent {
            BasicTextField(
                state = state,
                inputTransformation = filteringInput(maxLength = 4, accepts = Char::isDigit),
                modifier = Modifier.testTag(FIELD),
            )
        }
    }

    @Test
    fun `a paste keeps only the accepted characters`() {
        show()

        rule.onNodeWithTag(FIELD).performTextInput("1-2 3")

        assertEquals("123", state.text.toString())
    }

    @Test
    fun `text past the limit is cut off`() {
        show()

        rule.onNodeWithTag(FIELD).performTextInput("123456")

        assertEquals("1234", state.text.toString())
    }
}

private const val FIELD = "field"

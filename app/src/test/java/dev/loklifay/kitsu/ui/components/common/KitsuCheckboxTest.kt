package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app's own checkbox has to be one for TalkBack too, not just a square that changes colour. */
@RunWith(RobolectricTestRunner::class)
class KitsuCheckboxTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aTapTogglesItAndItReadsAsACheckbox() {
        var checked by mutableStateOf(false)
        rule.setContent {
            KitsuCheckbox(checked = checked, onCheckedChange = { checked = it }, modifier = Modifier.testTag(BOX))
        }
        val box = rule.onNodeWithTag(BOX)

        box.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)).assertIsOff()
        box.performClick()

        box.assertIsOn()
    }

    private companion object {
        const val BOX = "box"
    }
}

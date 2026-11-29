package dev.loklifay.kitsu.ui.screens.playlists.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertAny
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.RuleMatch
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The editor has no scroll of its own, or it would crash inside the dialog's scroll with "Vertically
 * scrollable component was measured with an infinity maximum height". Every case mounts it in a scrolling parent.
 */
@RunWith(RobolectricTestRunner::class)
class SmartRulesEditorTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = rule.activity.getString(id)

    private lateinit var latest: SmartPlaylistRuleGroup

    private fun showInScrollingParent(initial: SmartPlaylistRuleGroup = SmartPlaylistRuleGroup()) {
        latest = initial
        rule.setContent {
            var group by remember { mutableStateOf(initial) }
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SmartRulesEditor(
                    ruleGroup = group,
                    onRuleGroupChange = {
                        group = it
                        latest = it
                    },
                    genreSuggestions = listOf("Rock", "Метал"),
                )
            }
        }
    }

    @Test
    fun `an empty editor measures inside a scrolling parent`() {
        showInScrollingParent()

        rule.onNodeWithText(string(R.string.smart_match)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.smart_add_rule)).assertIsDisplayed()
    }

    @Test
    fun `adding a rule keeps the editor measurable`() {
        showInScrollingParent()

        rule.onNodeWithText(string(R.string.smart_add_rule)).performClick()

        assertEquals(1, latest.tree.children.size)
        assertTrue(latest.tree.children.single() is SmartPlaylistRule)
        rule.onNodeWithText(string(R.string.smart_add_rule)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `adding a nested group keeps the editor measurable`() {
        showInScrollingParent()

        rule.onNodeWithText(string(R.string.smart_add_group)).performClick()

        val nested = latest.tree.children.single()
        assertTrue(nested is SmartRuleGroup)
        assertEquals(RuleMatch.ANY, (nested as SmartRuleGroup).match)
        rule.onNodeWithText(string(R.string.smart_match_any_short)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a three level deep tree still renders`() {
        val deep = SmartRuleGroup(
            match = RuleMatch.ALL,
            children = listOf(
                SmartRuleGroup(
                    match = RuleMatch.ANY,
                    children = listOf(
                        SmartRuleGroup(match = RuleMatch.NONE, children = listOf(newTestRule())),
                    ),
                ),
            ),
        )
        showInScrollingParent(SmartPlaylistRuleGroup().withTree(deep))

        // Each bracket shows all three modes as segments; its own one is the selected segment.
        rule.onAllNodesWithText(string(R.string.smart_match_any_short)).assertCountEquals(2).assertAny(isSelected())
        rule.onAllNodesWithText(string(R.string.smart_match_none_short)).assertCountEquals(2).assertAny(isSelected())
    }

    @Test
    fun `the match mode is reported back`() {
        showInScrollingParent()

        rule.onNodeWithText(string(R.string.smart_any_rule)).performClick()

        assertEquals(RuleMatch.ANY, latest.tree.match)
    }

    private fun newTestRule() = SmartPlaylistRule(
        field = dev.loklifay.kitsu.domain.model.RuleField.GENRE,
        operator = dev.loklifay.kitsu.domain.model.RuleOperator.EQUALS,
        value = "Rock",
    )
}

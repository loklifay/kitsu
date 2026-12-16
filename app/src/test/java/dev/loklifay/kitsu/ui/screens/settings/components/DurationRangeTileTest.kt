package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import dev.loklifay.kitsu.domain.model.DurationBands
import dev.loklifay.kitsu.domain.model.DurationScale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DurationRangeTileTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var storedMin by mutableIntStateOf(0)
    private var refusals by mutableIntStateOf(0)
    private val proposed = mutableListOf<Pair<Int, Int>>()

    @Test
    fun aRefusedRangeGivesWayToTheStoredOne() {
        givenTile()
        dragMinTo(30)
        rule.onNodeWithText("30 s").assertIsDisplayed()

        refusals++
        rule.waitForIdle()

        rule.onNodeWithText("0 s").assertIsDisplayed()
    }

    @Test
    fun anAcceptedRangeStaysShownUntilItIsStored() {
        givenTile()
        dragMinTo(30)
        rule.onNodeWithText("30 s").assertIsDisplayed()

        storedMin = 30
        rule.waitForIdle()

        rule.onNodeWithText("30 s").assertIsDisplayed()
        assertEquals(listOf(30 to 0), proposed)
    }

    private fun givenTile() = rule.setContent {
        DurationRangeTile(
            minTitle = "Shortest",
            maxTitle = "Longest",
            minSeconds = storedMin,
            maxMinutes = 0,
            bands = DurationBands(),
            formatSeconds = { "$it s" },
            noLimitLabel = "No limit",
            onRangeChange = { min, max -> proposed += min to max },
            refusals = refusals,
        )
    }

    private fun dragMinTo(seconds: Int) {
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress), useUnmergedTree = true)
            .onFirst()
            .performSemanticsAction(SemanticsActions.SetProgress) {
                it(DurationScale.positionOfMin(seconds).toFloat())
            }
        rule.waitForIdle()
    }
}

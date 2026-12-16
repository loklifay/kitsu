package dev.loklifay.kitsu.ui.screens.search.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AdvancedSearchFilterSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var applied: AdvancedSearchFilters? = null
    private var yearBounds by mutableStateOf<IntRange?>(null)

    @Test
    fun aLibraryOfOneYearIsFilteredByThatYear() {
        showSheet(1940..1940)

        turnYearsOn()
        rule.onNodeWithText("1940").assertExists()
        apply()

        assertEquals(1940..1940, applied?.yearRange)
    }

    @Test
    fun untouchedYearsFollowTheLibraryWhileTheSheetIsOpen() {
        showSheet(2000..2010)
        turnYearsOn()

        yearBounds = 1940..2020
        apply()

        assertEquals(1940..2020, applied?.yearRange)
    }

    @Test
    fun pickedYearsOutliveBoundsThatShrankForAMoment() {
        showSheet(1990..2020, AdvancedSearchFilters(yearRange = 1995..2005))

        yearBounds = 2000..2000
        rule.waitForIdle()
        yearBounds = 1990..2020
        apply()

        assertEquals(1995..2005, applied?.yearRange)
    }

    private fun showSheet(bounds: IntRange, filters: AdvancedSearchFilters = AdvancedSearchFilters()) {
        yearBounds = bounds
        rule.setContent {
            AdvancedSearchFilterSheet(
                currentFilters = filters,
                genres = emptyList(),
                yearBounds = yearBounds,
                onApply = { applied = it },
                onDismiss = {},
                countMatches = null,
            )
        }
        rule.waitForIdle()
    }

    private fun turnYearsOn() {
        rule.onAllNodes(isToggleable())[0].performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun apply() {
        rule.waitForIdle()
        rule.onNodeWithText(rule.activity.getString(R.string.search_filter_apply)).performScrollTo().performClick()
        rule.waitForIdle()
    }
}

package dev.loklifay.kitsu.ui.screens.playlists.components

import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A rule reads the way a person would say it: lengths as m:ss, a range low to high, a flag as yes or no. */
class SmartRuleSummaryTest {

    @Test
    fun `a duration rule shows minutes and seconds, not the stored seconds`() {
        val rule = SmartPlaylistRule(RuleField.DURATION, RuleOperator.GREATER_THAN, "185")

        assertEquals(RuleStatement.Compare(">", "3:05"), rule.statement())
    }

    @Test
    fun `a range is read low to high whichever way it was typed`() {
        val rule = SmartPlaylistRule(RuleField.YEAR, RuleOperator.BETWEEN, "2010", secondValue = "1999")

        assertEquals(RuleStatement.Range("1999", "2010"), rule.statement())
    }

    @Test
    fun `recency says whether it is within or outside the days`() {
        val within = SmartPlaylistRule(RuleField.DATE_ADDED, RuleOperator.IN_LAST_DAYS, "30")
        val outside = SmartPlaylistRule(RuleField.LAST_PLAYED, RuleOperator.NOT_IN_LAST_DAYS, "90")

        assertEquals(RuleStatement.Recency(30, within = true), within.statement())
        assertEquals(RuleStatement.Recency(90, within = false), outside.statement())
    }

    @Test
    fun `a favourite rule is a yes or a no`() {
        assertEquals(
            RuleStatement.Flag(true),
            SmartPlaylistRule(RuleField.IS_FAVORITE, RuleOperator.EQUALS, "TRUE").statement(),
        )
        assertEquals(
            RuleStatement.Flag(false),
            SmartPlaylistRule(RuleField.IS_FAVORITE, RuleOperator.EQUALS, "false").statement(),
        )
    }

    @Test
    fun `typed durations read as minutes, m-ss and h-mm-ss`() {
        assertEquals(180L, parseRuleDuration("3"))
        assertEquals(185L, parseRuleDuration("3:05"))
        assertEquals(3723L, parseRuleDuration("1:02:03"))
    }

    @Test
    fun `half-typed durations are not read yet`() {
        assertNull(parseRuleDuration("3:"))
        assertNull(parseRuleDuration(""))
        assertNull(parseRuleDuration("1:2:3:4"))
    }

    @Test
    fun `what is typed reads back as it is shown`() {
        listOf(0L, 59L, 185L, 3723L).forEach { seconds ->
            assertEquals(seconds, parseRuleDuration(formatRuleSeconds(seconds)))
        }
    }
}

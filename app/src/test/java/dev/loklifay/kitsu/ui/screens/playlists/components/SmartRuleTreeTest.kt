package dev.loklifay.kitsu.ui.screens.playlists.components

import dev.loklifay.kitsu.domain.model.RuleField
import dev.loklifay.kitsu.domain.model.RuleMatch
import dev.loklifay.kitsu.domain.model.RuleOperator
import dev.loklifay.kitsu.domain.model.SmartPlaylistRule
import dev.loklifay.kitsu.domain.model.SmartRuleGroup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Undoing a removed condition puts it back where it was, even inside a bracket. */
class SmartRuleTreeTest {

    private val rock = rule("Rock")
    private val jazz = rule("Jazz")
    private val metal = rule("Metal")
    private val tree = SmartRuleGroup(
        match = RuleMatch.ALL,
        children = listOf(rock, SmartRuleGroup(match = RuleMatch.ANY, children = listOf(jazz, metal))),
    )

    @Test
    fun `a nested rule comes out and goes back to the same place`() {
        val removal = tree.removeAt(listOf(1, 0))

        assertEquals(jazz, removal?.removed)
        assertEquals(tree, removal?.group?.insertAt(listOf(1, 0), jazz))
    }

    @Test
    fun `a path that no longer leads anywhere removes nothing`() {
        assertNull(tree.removeAt(listOf(5)))
        assertNull(tree.removeAt(listOf(0, 0)))
    }

    @Test
    fun `a node whose bracket is gone comes back where the bracket was`() {
        val withoutBracket = SmartRuleGroup(match = RuleMatch.ALL, children = listOf(rock))

        val restored = withoutBracket.insertAt(listOf(1, 0), jazz)

        assertEquals(listOf(rock, jazz), restored.children)
    }

    private fun rule(genre: String) = SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, genre)
}

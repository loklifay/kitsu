package dev.loklifay.kitsu.domain.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Rule sets are stored as JSON in `playlists.smart_rules`, so the nested-group format has to be
 * writable and readable, and playlists saved before nested groups existed have to keep loading.
 */
class SmartPlaylistRulesSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `a nested tree survives a round trip`() {
        val group = SmartPlaylistRuleGroup(
            sortField = RuleSortField.PLAY_COUNT,
            limit = 25,
        ).withTree(
            SmartRuleGroup(
                match = RuleMatch.ALL,
                children = listOf(
                    SmartPlaylistRule(RuleField.GENRE, RuleOperator.CONTAINS, "Rock"),
                    SmartRuleGroup(
                        match = RuleMatch.NONE,
                        children = listOf(SmartPlaylistRule(RuleField.ARTIST, RuleOperator.EQUALS, "Creed")),
                    ),
                ),
            ),
        )

        val decoded = json.decodeFromString<SmartPlaylistRuleGroup>(json.encodeToString(group))

        assertEquals(group, decoded)
        assertEquals(2, decoded.tree.children.size)
        assertEquals(RuleMatch.NONE, (decoded.tree.children[1] as SmartRuleGroup).match)
    }

    @Test
    fun `a legacy flat rule set becomes a root group`() {
        val legacy = """
            {"rules":[{"field":"GENRE","operator":"EQUALS","value":"Rock"}],
             "combinator":"OR","sortField":"TITLE","sortAscending":true}
        """.trimIndent()

        val decoded = json.decodeFromString<SmartPlaylistRuleGroup>(legacy)

        assertEquals(RuleMatch.ANY, decoded.tree.match)
        assertEquals(1, decoded.tree.children.size)
        assertTrue(decoded.tree.children.single() is SmartPlaylistRule)
    }

    @Test
    fun `replacing the tree drops the legacy list`() {
        val legacy = SmartPlaylistRuleGroup(
            rules = listOf(SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "Rock")),
        )

        val upgraded = legacy.withTree(legacy.tree.copy(match = RuleMatch.NONE))

        assertTrue(upgraded.rules.isEmpty())
        assertEquals(RuleMatch.NONE, upgraded.tree.match)
        assertEquals(1, upgraded.tree.children.size)
    }

    @Test
    fun `allRules walks nested groups depth first`() {
        val tree = SmartRuleGroup(
            children = listOf(
                SmartPlaylistRule(RuleField.GENRE, RuleOperator.EQUALS, "Rock"),
                SmartRuleGroup(
                    children = listOf(
                        SmartPlaylistRule(RuleField.YEAR, RuleOperator.GREATER_THAN, "2020"),
                        SmartRuleGroup(
                            children = listOf(SmartPlaylistRule(RuleField.ARTIST, RuleOperator.EQUALS, "Tool")),
                        ),
                    ),
                ),
            ),
        )

        assertEquals(
            listOf(RuleField.GENRE, RuleField.YEAR, RuleField.ARTIST),
            tree.allRules().map { it.field },
        )
    }
}

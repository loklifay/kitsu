package dev.loklifay.kitsu.data.search

import dev.loklifay.kitsu.domain.model.MatchSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SearchQueryPlanTest {

    @Test
    fun `a single word becomes one prefix term`() {
        val plan = buildSearchPlan("кино")

        assertEquals(listOf("кино"), plan.tokens)
        assertEquals("кино*", plan.variants.first().match)
        assertEquals(MatchSource.EXACT, plan.variants.first().source)
    }

    @Test
    fun `every word is a prefix so half typed words still match`() {
        val plan = buildSearchPlan("metallica master")

        assertEquals("metallica* master*", plan.variants.first().match)
    }

    @Test
    fun `punctuation never reaches the match expression`() {
        val plan = buildSearchPlan("AC/DC - Back in Black (remaster)")

        assertEquals(listOf("ac", "dc", "back", "in", "black", "remaster"), plan.tokens)
        assertTrue(plan.variants.all { variant -> HOSTILE.none { it in variant.match } })
    }

    @Test
    fun `operator keywords are lowercased into ordinary words`() {
        val plan = buildSearchPlan("OR AND NOT NEAR")

        assertEquals("or* and* not* near*", plan.variants.first().match)
    }

    @Test
    fun `a star typed by the user is dropped, not passed through`() {
        val plan = buildSearchPlan("кино*")

        assertEquals(listOf("кино"), plan.tokens)
        assertEquals("кино*", plan.variants.first().match)
    }

    @Test
    fun `a latin query also tries the russian layout and the transliteration`() {
        val plan = buildSearchPlan("rbyj")

        val sources = plan.variants.map { it.source }
        assertTrue(MatchSource.EXACT in sources)
        assertTrue(MatchSource.LAYOUT in sources)
        assertTrue(plan.variants.any { it.match == "кино*" }) { plan.variants.toString() }
    }

    @Test
    fun `a cyrillic query also tries the latin transliteration`() {
        val plan = buildSearchPlan("земфира")

        assertTrue(plan.variants.any { it.match == "zemfira*" }) { plan.variants.toString() }
    }

    @Test
    fun `the exact variant always comes first`() {
        assertEquals(MatchSource.EXACT, buildSearchPlan("rbyj").variants.first().source)
        assertEquals(MatchSource.EXACT, buildSearchPlan("кино").variants.first().source)
    }

    @Test
    fun `identical variants are not repeated`() {
        val plan = buildSearchPlan("2024")

        assertEquals(1, plan.variants.size)
    }

    @Test
    fun `a field prefix is lifted out and applied to every term`() {
        val plan = buildSearchPlan("artist:кино группа")

        assertEquals("artist", plan.fieldScope)
        assertEquals("artist:кино* artist:группа*", plan.variants.first().match)
    }

    @Test
    fun `russian field aliases work too`() {
        assertEquals("artist", buildSearchPlan("исполнитель:ария").fieldScope)
        assertEquals("genre", buildSearchPlan("жанр:рок").fieldScope)
        assertEquals("album", buildSearchPlan("альбом:химера").fieldScope)
    }

    @Test
    fun `the classical fields have aliases in both languages`() {
        assertEquals("composer", buildSearchPlan("композитор:бах").fieldScope)
        assertEquals("conductor", buildSearchPlan("дирижер:гергиев").fieldScope)
        assertEquals("work", buildSearchPlan("work:requiem").fieldScope)
        assertEquals("composer:бах*", buildSearchPlan("композитор:бах").variants.first().match)
    }

    @Test
    fun `an unknown prefix stays part of the query`() {
        val plan = buildSearchPlan("время:вперёд")

        assertNull(plan.fieldScope)
        assertEquals(listOf("время", "вперёд"), plan.tokens)
    }

    @Test
    fun `a blank query produces nothing to run`() {
        val plan = buildSearchPlan("   -–—   ")

        assertTrue(plan.isBlank)
        assertTrue(plan.variants.isEmpty())
    }

    @Test
    fun `the glob pattern folds case and yo`() {
        val plan = buildSearchPlan("Ёлка")

        assertTrue(plan.globPattern.startsWith("*") && plan.globPattern.endsWith("*"))
        assertTrue('ё' in plan.globPattern && 'е' in plan.globPattern) { plan.globPattern }
    }

    @Test
    fun `typo retries shorten every long word`() {
        val plan = buildSearchPlan("металика")

        val typo = plan.typoVariants().single()
        assertEquals(MatchSource.TYPO, typo.source)
        assertEquals("метал*", typo.match)
    }

    @Test
    fun `short words have nothing to shorten`() {
        assertTrue(buildSearchPlan("кино").typoVariants().isEmpty())
        assertTrue(buildSearchPlan("").typoVariants().isEmpty())
    }

    private companion object {
        val HOSTILE = listOf('(', ')', '/', '-', '"', ':')
    }
}

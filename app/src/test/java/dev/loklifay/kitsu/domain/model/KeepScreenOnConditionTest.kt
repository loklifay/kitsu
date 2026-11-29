package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The keep-screen-on preference holds several choices under the key that once held one. */
class KeepScreenOnConditionTest {

    @Test
    fun `every single-choice value an older build wrote reads as the same choice`() {
        assertEquals(emptySet<KeepScreenOnCondition>(), KeepScreenOnCondition.decode("off"))
        assertEquals(setOf(KeepScreenOnCondition.PLAYER_OPEN), KeepScreenOnCondition.decode("player"))
        assertEquals(setOf(KeepScreenOnCondition.PLAYING), KeepScreenOnCondition.decode("playing"))
        assertEquals(setOf(KeepScreenOnCondition.LYRICS_OPEN), KeepScreenOnCondition.decode("lyrics"))
    }

    @Test
    fun `nothing chosen is stored as the old off`() {
        assertEquals("off", KeepScreenOnCondition.encode(emptySet()))
    }

    @Test
    fun `several choices round-trip in declaration order`() {
        val chosen = setOf(KeepScreenOnCondition.LYRICS_OPEN, KeepScreenOnCondition.PLAYER_OPEN)

        assertEquals("player,lyrics", KeepScreenOnCondition.encode(chosen))
        assertEquals(chosen, KeepScreenOnCondition.decode(KeepScreenOnCondition.encode(chosen)))
    }

    @Test
    fun `an unknown key is skipped and the rest survive`() {
        assertEquals(setOf(KeepScreenOnCondition.PLAYING), KeepScreenOnCondition.decode("charging,playing"))
        assertEquals(emptySet<KeepScreenOnCondition>(), KeepScreenOnCondition.decode(null))
    }
}

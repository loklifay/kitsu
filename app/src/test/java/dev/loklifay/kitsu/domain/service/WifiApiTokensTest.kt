package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A token answers only as a bearer header of its own secret, only while it lives, and always with reading. */
class WifiApiTokensTest {

    private val tokens = WifiApiTokens { NOW_MS }

    @Test
    fun `every token can read, and writes only what it was given`() {
        val token = tokens.create("Agent", setOf(ApiScope.LYRICS))

        assertEquals(setOf(ApiScope.READ, ApiScope.LYRICS), token.scopes)
    }

    @Test
    fun `only the bearer header of a live token is let in`() {
        val token = tokens.create("Agent", emptySet())

        assertEquals(token, tokens.authorize("Bearer ${token.secret}"))
        assertEquals(token, tokens.authorize("bearer  ${token.secret} "))
        assertNull(tokens.authorize(token.secret))
        assertNull(tokens.authorize("Basic ${token.secret}"))
        assertNull(tokens.authorize("Bearer ${token.secret}x"))
        assertNull(tokens.authorize("Bearer "))
        assertNull(tokens.authorize(null))
    }

    @Test
    fun `a revoked token is refused while the others keep working`() {
        val revoked = tokens.create("First", emptySet())
        val kept = tokens.create("Second", emptySet())

        tokens.revoke(revoked.id)

        assertNull(tokens.authorize("Bearer ${revoked.secret}"))
        assertEquals(kept, tokens.authorize("Bearer ${kept.secret}"))
    }

    @Test
    fun `a stopped server forgets every token`() {
        val token = tokens.create("Agent", emptySet())

        tokens.clear()

        assertNull(tokens.authorize("Bearer ${token.secret}"))
        assertEquals(emptyList<ApiToken>(), tokens.tokens.value)
    }

    @Test
    fun `no two tokens share a secret`() {
        assertNotEquals(tokens.create("A", emptySet()).secret, tokens.create("B", emptySet()).secret)
    }

    private companion object {
        const val NOW_MS = 1_000L
    }
}

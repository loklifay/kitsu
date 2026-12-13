package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The help is read whole by an agent before anything else, so it stays small, shows only what the token may call
 * and names what it may not, so the agent can ask the user instead of guessing.
 */
class WifiApiHelpTest {

    @Test
    fun `the help of a token with every scope stays small, and examples stay within reach`() {
        val plain = render(ApiScope.entries.toSet(), examples = false)
        val withExamples = render(ApiScope.entries.toSet(), examples = true)

        assertTrue(plain.toByteArray().size <= PLAIN_BUDGET, "${plain.toByteArray().size} bytes")
        assertTrue(withExamples.toByteArray().size <= EXAMPLES_BUDGET, "${withExamples.toByteArray().size} bytes")
    }

    @Test
    fun `routes a token may not call are left out and its missing scopes named`() {
        val help = render(setOf(ApiScope.READ, ApiScope.LYRICS), examples = false)

        assertTrue(help.contains("POST /lyrics {"))
        assertFalse(help.contains("POST /tags {"))
        assertFalse(help.contains("/files/"))
        assertTrue(help.contains("not granted: tags,playlists,files"))
    }

    @Test
    fun `one group can be asked for, with its examples at the address the client used`() {
        val help = WifiApiHelp.render(ApiScope.entries.toSet(), true, HelpGroup.LYRICS, "http://192.168.1.5:8080")

        assertTrue(help.contains("[lyrics]"))
        assertFalse(help.contains("[tracks]"))
        assertTrue(help.contains("http://192.168.1.5:8080/api/v1/lyrics"))
        assertFalse(help.contains("{base}"))
    }

    private fun render(scopes: Set<ApiScope>, examples: Boolean) =
        WifiApiHelp.render(scopes, examples, group = null, baseUrl = "http://192.168.1.5:8080")

    private companion object {
        const val PLAIN_BUDGET = 2_000
        const val EXAMPLES_BUDGET = 4_500
    }
}

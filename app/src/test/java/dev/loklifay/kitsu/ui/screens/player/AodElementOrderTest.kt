package dev.loklifay.kitsu.ui.screens.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The always-on layout is a stored list of ids, so it has to survive an id this build no longer
 * knows and a part the stored list has never heard of.
 */
class AodElementOrderTest {

    @Test
    fun `the stored order is what comes out`() {
        val order = encodeAodOrder(listOf(AodElement.CONTROLS, AodElement.CLOCK))

        assertEquals(AodElement.CONTROLS, parseAodOrder(order).first())
        assertEquals(AodElement.CLOCK, parseAodOrder(order)[1])
    }

    @Test
    fun `a part the stored order never mentioned joins at the end`() {
        val parsed = parseAodOrder("""["controls","clock"]""")

        assertEquals(AodElement.entries.size, parsed.size)
        assertEquals(AodElement.entries.toSet(), parsed.toSet())
        assertEquals(listOf(AodElement.CONTROLS, AodElement.CLOCK), parsed.take(2))
    }

    @Test
    fun `ids this build does not know are dropped, and repeats collapse`() {
        val parsed = parseAodOrder("""["lyrics","clock","clock"]""")

        assertEquals(AodElement.CLOCK, parsed.first())
        assertEquals(AodElement.entries.size, parsed.size)
    }

    @Test
    fun `nothing stored yet means the default layout`() {
        assertEquals(AodElement.entries.toList(), parseAodOrder(""))
        assertEquals(AodElement.entries.toList(), parseAodOrder("not json at all"))
    }
}

package dev.loklifay.kitsu.ui.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The accent is stored as a key in preferences and in `.ks` backups, so a swatch that leaves the
 * palette still has to read back as something close to what was chosen.
 */
class AccentColorTest {

    @Test
    fun `every current accent reads back from its own key`() {
        AccentColor.entries.forEach { assertEquals(it, AccentColor.fromKey(it.key)) }
    }

    @Test
    fun `retired swatches fall to their nearest neighbour`() {
        assertEquals(AccentColor.PURPLE, AccentColor.fromKey("deep_purple"))
        assertEquals(AccentColor.BLUE, AccentColor.fromKey("light_blue"))
    }

    @Test
    fun `an unknown key is the neutral accent`() {
        assertEquals(AccentColor.NEUTRAL, AccentColor.fromKey("system"))
        assertEquals(AccentColor.NEUTRAL, AccentColor.fromKey(""))
    }
}

package dev.loklifay.kitsu.ui.components.miniplayer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The mini-player's buttons are stored as the list it shows; unedited, each style keeps its own. */
class MiniPlayerButtonTest {

    @Test
    fun `nothing stored means the style's own buttons`() {
        assertEquals(listOf(MiniPlayerButton.PLAY_PAUSE), parseMiniPlayerButtons("", "minimal"))
        assertEquals(
            listOf(MiniPlayerButton.PREVIOUS, MiniPlayerButton.PLAY_PAUSE, MiniPlayerButton.NEXT),
            parseMiniPlayerButtons("", "extended"),
        )
    }

    @Test
    fun `an edited list wins over every style, in its own order`() {
        val edited = listOf(MiniPlayerButton.FAVORITE, MiniPlayerButton.PLAY_PAUSE)

        assertEquals(edited, parseMiniPlayerButtons(encodeMiniPlayerButtons(edited), "minimal"))
    }

    @Test
    fun `an emptied list stays empty, and unknown ids are dropped`() {
        assertEquals(emptyList<MiniPlayerButton>(), parseMiniPlayerButtons("[]", "standard"))
        assertEquals(listOf(MiniPlayerButton.NEXT), parseMiniPlayerButtons("""["shuffle","next","next"]""", "standard"))
    }
}

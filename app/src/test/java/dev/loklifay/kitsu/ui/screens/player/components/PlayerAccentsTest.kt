package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.theme.HIGH_CONTRAST_RATIO
import dev.loklifay.kitsu.ui.theme.contrastRatio
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The player and the appearance previews read the same answer, so it is pinned once here. */
class PlayerAccentsTest {

    private val appAccent = Color(0xFF42A5F5)
    private val artwork = ArtworkColors.DEFAULT.copy(primary = Color(0xFFFF8A80), isDefault = false)

    @Test
    fun `a dark cover's accent is lifted until the current lyric line reads on the backdrop`() {
        val dark = ArtworkColors.DEFAULT.copy(primary = Color(0xFF6A1B9A), isDefault = false)

        val accent = dark.playerAccent()

        assertTrue(contrastRatio(accent, PLAYER_BACKDROP) >= HIGH_CONTRAST_RATIO)
        assertEquals(accent, progressColors("track_accent", dark, appAccent).accent)
        assertEquals(artwork.primary, artwork.playerAccent())
    }

    @Test
    fun `the track accent falls back to grey while the artwork has no colours`() {
        assertEquals(NEUTRAL_TRACK_ACCENT, progressColors("track_accent", ArtworkColors.DEFAULT, appAccent).accent)
        assertEquals(artwork.primary, progressColors("track_accent", artwork, appAccent).accent)
    }

    @Test
    fun `neutral is white and the app accent is the theme's`() {
        assertEquals(Color.White, progressColors("neutral", artwork, appAccent).accent)
        assertEquals(appAccent, progressColors("app_accent", artwork, appAccent).accent)
    }

    @Test
    fun `a gradient needs colours taken from the artwork`() {
        val withArt = progressColors("gradient", artwork, appAccent)
        assertEquals(artwork.gradientStart, withArt.gradientStart)
        assertEquals(artwork.primary, withArt.gradientEnd)

        val withoutArt = progressColors("gradient", ArtworkColors.DEFAULT, appAccent)
        assertNull(withoutArt.gradientStart)
        assertNull(withoutArt.gradientEnd)
    }

    @Test
    fun `the visualiser's neutral is whatever its surface asks for`() {
        assertEquals(Color.White, visualizerAccent("neutral", artwork, appAccent, neutral = Color.White))
        assertEquals(appAccent, visualizerAccent("app_accent", artwork, appAccent, neutral = Color.White))
        assertEquals(artwork.primary, visualizerAccent("track_accent", artwork, appAccent, neutral = Color.White))
    }
}

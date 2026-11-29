package dev.loklifay.kitsu.ui

import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.theme.HIGH_CONTRAST_RATIO
import dev.loklifay.kitsu.ui.theme.contrastRatio
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Track lists tint the playing row exactly as the queue does, or not at all. */
class PlayingTrackAccentTest {

    private val appAccent = Color(0xFF42A5F5)
    private val artwork = ArtworkColors.DEFAULT.copy(primary = Color(0xFFEF5350), isDefault = false)
    private val darkBackground = Color(0xFF121212)
    private val lightBackground = Color(0xFFFDF7FF)

    @Test
    fun `the row takes the cover's accent`() {
        assertEquals(artwork.primary, playingTrackAccent(enabled = true, artwork, appAccent, darkBackground))
    }

    @Test
    fun `a cover without colours falls back to the app accent`() {
        assertEquals(appAccent, playingTrackAccent(enabled = true, ArtworkColors.DEFAULT, appAccent, darkBackground))
    }

    @Test
    fun `switched off, no row is tinted`() {
        assertNull(playingTrackAccent(enabled = false, artwork, appAccent, darkBackground))
    }

    @Test
    fun `the title stays readable whatever the cover and the theme`() {
        val darkCover = ArtworkColors.DEFAULT.copy(primary = Color(0xFF6A1B9A), isDefault = false)
        val paleCover = ArtworkColors.DEFAULT.copy(primary = Color(0xFFFFE082), isDefault = false)

        val onDark = playingTrackAccent(enabled = true, darkCover, appAccent, darkBackground)
        val onLight = playingTrackAccent(enabled = true, paleCover, appAccent, lightBackground)

        assertTrue(contrastRatio(requireNotNull(onDark), darkBackground) >= HIGH_CONTRAST_RATIO)
        assertTrue(contrastRatio(requireNotNull(onLight), lightBackground) >= HIGH_CONTRAST_RATIO)
        assertEquals(onDark, currentRowAccent(darkCover, appAccent, darkBackground))
    }
}

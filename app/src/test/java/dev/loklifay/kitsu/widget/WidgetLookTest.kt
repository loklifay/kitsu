package dev.loklifay.kitsu.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.theme.AccentColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** Which accent the widgets are given: the app's, the cover's, or the launcher's own. */
class WidgetLookTest {

    private val red = ThemePreferences(accentColor = AccentColor.RED.key)
    private val redAccent = WidgetAccent(AccentColor.RED.light.toArgb(), AccentColor.RED.dark.toArgb())

    @Test
    fun `the app accent is its light and dark swatch`() {
        assertEquals(redAccent, widgetAccentOf(WidgetColorSource.APP, red, artwork = null, dynamicAvailable = true))
    }

    @Test
    fun `Material You in the app means the launcher's colour`() {
        assertNull(widgetAccentOf(WidgetColorSource.APP, red.copy(dynamicColor = true), null, dynamicAvailable = true))
    }

    @Test
    fun `the system colour falls back to the app's where there is none`() {
        assertNull(widgetAccentOf(WidgetColorSource.SYSTEM, red, null, dynamicAvailable = true))
        assertEquals(redAccent, widgetAccentOf(WidgetColorSource.SYSTEM, red, null, dynamicAvailable = false))
    }

    @Test
    fun `a cover lends its colour, a cover without one does not`() {
        val cover = ArtworkColors.DEFAULT.copy(primary = Color(0xFF123456), isDefault = false)
        val fromCover = Color(0xFF123456).toArgb()

        assertEquals(WidgetAccent(fromCover, fromCover), widgetAccentOf(WidgetColorSource.ARTWORK, red, cover, true))
        assertEquals(redAccent, widgetAccentOf(WidgetColorSource.ARTWORK, red, ArtworkColors.DEFAULT, true))
    }
}

package dev.loklifay.kitsu.ui.screens.playlists.components

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.Playlist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistEditorSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = rule.activity.getString(id)

    private var confirmed: Triple<String, String?, Uri?>? = null
    private var confirmedIcon: String? = null

    private fun showSheet(existing: Playlist? = null) {
        rule.setContent {
            PlaylistEditorSheet(
                title = "Новый плейлист",
                confirmText = string(R.string.action_create),
                onDismiss = {},
                onConfirm = { name, description, cover, icon ->
                    confirmed = Triple(name, description, cover)
                    confirmedIcon = icon
                },
                existing = existing,
            )
        }
    }

    @Test
    fun `sheet renders with a disabled confirm button`() {
        showSheet()

        rule.onNodeWithText(string(R.string.playlist_name)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_cancel)).assertIsDisplayed()
        rule.onNodeWithText(string(R.string.action_create)).assertIsNotEnabled()
    }

    @Test
    fun `typing a name enables confirm and reports the trimmed value`() {
        showSheet()

        rule.onNodeWithText(string(R.string.playlist_name)).performTextInput("  Дорога  ")
        rule.onNodeWithText(string(R.string.action_create)).assertIsEnabled().performClick()

        assertEquals("Дорога", confirmed?.first)
        assertNull("an untouched description must stay null", confirmed?.second)
    }

    @Test
    fun `a blank name never enables confirm`() {
        showSheet()

        rule.onNodeWithText(string(R.string.playlist_name)).performTextInput("   ")

        rule.onNodeWithText(string(R.string.action_create)).assertIsNotEnabled()
    }

    @Test
    fun `editing prefills the existing name and description`() {
        showSheet(
            existing = Playlist(id = 7, name = "Осень", description = "для дождя"),
        )

        rule.onNodeWithText("Осень").assertIsDisplayed()
        rule.onNodeWithText("для дождя").assertIsDisplayed()

        rule.onNodeWithText(string(R.string.action_create)).performClick()

        assertEquals("Осень", confirmed?.first)
        assertEquals("для дождя", confirmed?.second)
    }

    @Test
    fun `the icon picked in the grid is what confirm reports`() {
        showSheet(existing = Playlist(id = 7, name = "Осень"))

        rule.onNodeWithText(string(R.string.collection_icon)).performClick()
        rule.onNodeWithContentDescription("guitar").performScrollTo().performClick()
        rule.onNodeWithText(string(R.string.action_create)).performScrollTo().performClick()

        assertEquals("guitar", confirmedIcon)
    }
}

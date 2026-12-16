package dev.loklifay.kitsu.ui.screens.player.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.viewmodels.BookmarkMark
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkColorsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun string(id: Int) = rule.activity.getString(id)

    @Test
    fun everyColourIsNamedAndThePickedOneIsSelected() {
        rule.setContent {
            BookmarksSheet(
                bookmarks = emptyList(),
                positionFlow = MutableStateFlow(0L),
                durationMs = 180_000,
                trackId = 1,
                captureMark = { BookmarkMark(trackId = 1, positionMs = 5_000) },
                onAddBookmark = { _, _, _, _, _ -> },
                onUpdateBookmark = { _, _ -> },
                onDeleteBookmark = {},
                onJumpToBookmark = {},
                onLoopFrom = {},
                onDismiss = {},
            )
        }
        rule.onNodeWithText(string(R.string.bookmark_add_here)).performClick()
        rule.waitForIdle()

        NAMES.forEach { rule.onNodeWithContentDescription(string(it)).assertExists() }
        rule.onNodeWithContentDescription(string(R.string.color_green)).assertIsSelected()

        rule.onNodeWithContentDescription(string(R.string.color_pink))
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        rule.onNodeWithContentDescription(string(R.string.color_pink)).assertIsSelected()
        rule.onNodeWithContentDescription(string(R.string.color_green)).assertIsNotSelected()
    }

    private companion object {
        val NAMES = listOf(
            R.string.color_green,
            R.string.color_blue,
            R.string.color_red,
            R.string.color_orange,
            R.string.color_purple,
            R.string.color_yellow,
            R.string.color_cyan,
            R.string.color_pink,
        )
    }
}

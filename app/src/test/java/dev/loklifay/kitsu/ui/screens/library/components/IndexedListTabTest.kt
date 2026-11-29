package dev.loklifay.kitsu.ui.screens.library.components

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The four indexed tabs share one shell; what an empty tab says is the part that differs between them. */
@RunWith(RobolectricTestRunner::class)
class IndexedListTabTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val chrome = TabChrome(0.dp, 0.dp, null, AlphabetBarMode.SCROLL) {}

    @Test
    fun rowsAreDrawnWhenThereAreAny() {
        rule.setContent { tab(listOf("Rock", "Jazz"), searchActive = false) }

        rule.onNodeWithText("Jazz").assertIsDisplayed()
    }

    @Test
    fun anEmptyLibrarySaysSo() {
        val empty = rule.activity.getString(R.string.empty_genres)
        rule.setContent { tab(emptyList(), searchActive = false) }

        rule.onNodeWithText(empty).assertIsDisplayed()
    }

    @Composable
    private fun tab(items: List<String>, searchActive: Boolean) = IndexedListTab(
        items = items,
        key = { it },
        contentType = "genre",
        railLabel = { name: String -> name },
        chrome = chrome,
        empty = TabEmptiness(Lucide.drawable.lucide_ic_shapes, R.string.empty_genres, searchActive),
    ) { Text(it) }
}

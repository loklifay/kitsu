package dev.loklifay.kitsu.ui.components.common

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getAlignmentLinePosition
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Text with fallback-font metrics must keep the same baseline in the same box, bare and inside a
 * marquee's Box or caption's Row. Native graphics: legacy shadows report stub metrics for every size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PinnedLineTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pinnedLinesKeepOneBoxAndOneBaselineWhateverTheFontMetrics() {
        val anchorStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp)
        val tallStyle = TextStyle(fontSize = 32.sp, lineHeight = 48.sp)
        rule.setContent {
            Column {
                Text(
                    text = "own font",
                    style = anchorStyle,
                    modifier = Modifier.testTag(OWN).pinnedLine(anchorStyle),
                )
                Text(
                    text = "taller face",
                    style = tallStyle,
                    modifier = Modifier.testTag(BARE).pinnedLine(anchorStyle),
                )
                Box(modifier = Modifier.testTag(WRAPPED).pinnedLine(anchorStyle)) {
                    Text(text = "taller face in a box", style = tallStyle)
                }
                Row(modifier = Modifier.testTag(ROW).pinnedLine(anchorStyle)) {
                    Text(text = "taller", style = tallStyle, modifier = Modifier.alignByBaseline())
                    Text(text = "shorter", style = anchorStyle, modifier = Modifier.alignByBaseline())
                }
            }
        }

        val own = rule.onNodeWithTag(OWN)
        listOf(BARE, WRAPPED, ROW).forEach { tag ->
            val pinned = rule.onNodeWithTag(tag)
            assertEquals(tag, own.blockHeight(), pinned.blockHeight())
            assertEquals(tag, own.baseline(), pinned.baseline())
        }
    }

    private fun SemanticsNodeInteraction.blockHeight() = getUnclippedBoundsInRoot().height

    private fun SemanticsNodeInteraction.baseline() = getAlignmentLinePosition(FirstBaseline)

    private companion object {
        const val OWN = "own"
        const val BARE = "bare"
        const val WRAPPED = "wrapped"
        const val ROW = "row"
    }
}

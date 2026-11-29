package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.LocalBottomOverlayPadding
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.navigation.SettingsSearchRequest
import dev.loklifay.kitsu.ui.screens.settings.SettingsTarget
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A lazy list does not compose a tile far below, so the tile alone could never ask to be scrolled to. */
@RunWith(RobolectricTestRunner::class)
class SettingsSearchSeekTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @After
    fun tearDown() {
        SettingsSearchRequest.consume()
    }

    @Test
    fun aSearchHitFarDownTheListIsScrolledTo() {
        SettingsSearchRequest.request(SettingsTarget.ADVANCED, TARGET)

        rule.setContent { screen() }
        rule.waitForIdle()

        rule.onNodeWithText(TARGET).assertIsDisplayed()
    }

    @Test
    fun aHitNoTileTakesIsDroppedAtOnce() {
        SettingsSearchRequest.request(SettingsTarget.ADVANCED, "Nowhere on this screen")

        rule.setContent { screen() }
        rule.waitForIdle()

        assertNull(SettingsSearchRequest.pending.value)
    }

    @Test
    fun aHitInACardItOpensAtTheEndIsNotLeftUnderTheFloatingBar() {
        SettingsSearchRequest.request(SettingsTarget.ADVANCED, TARGET)

        rule.setContent {
            CompositionLocalProvider(LocalBottomOverlayPadding provides OVERLAY) {
                SettingsScaffold(title = "Advanced", onNavigateBack = {}, searchTarget = SettingsTarget.ADVANCED) {
                    items(ROWS) { Text("Row $it", Modifier.height(80.dp)) }
                    item {
                        ExpandableSettingsCard(
                            title = "Group",
                            summary = "",
                            icon = lucide(Lucide.drawable.lucide_ic_monitor),
                            innerTitles = listOf(TARGET),
                        ) {
                            repeat(CARD_ROWS) { Text("Inner $it", Modifier.height(80.dp)) }
                            Text(TARGET, Modifier.settingsSearchTarget(TARGET))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()

        val visibleBottom = rule.onRoot().getBoundsInRoot().bottom - OVERLAY
        val target = rule.onNodeWithText(TARGET).assertIsDisplayed().getBoundsInRoot()
        assertTrue("target ends at ${target.bottom}, bar starts at $visibleBottom", target.bottom <= visibleBottom)
    }

    @Composable
    private fun screen() = SettingsScaffold(
        title = "Advanced",
        onNavigateBack = {},
        searchTarget = SettingsTarget.ADVANCED,
    ) {
        items(ROWS) { Text("Row $it", Modifier.height(80.dp)) }
        item { Text(TARGET, Modifier.settingsSearchTarget(TARGET)) }
    }

    private companion object {
        const val ROWS = 60
        const val TARGET = "Last setting"
        const val CARD_ROWS = 20
        val OVERLAY = 200.dp
    }
}

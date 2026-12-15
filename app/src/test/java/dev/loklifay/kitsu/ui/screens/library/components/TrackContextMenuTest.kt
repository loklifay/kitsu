package dev.loklifay.kitsu.ui.screens.library.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.viewmodels.TrackActionsViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A menu left open over a track it has just hidden or removed offers actions on something gone. */
@RunWith(RobolectricTestRunner::class)
class TrackContextMenuTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val ran = mutableListOf<TrackAction>()
    private val opened = mutableListOf<String>()
    private var dismissed = 0
    private val row = MutableStateFlow<Track?>(null)

    @Test
    fun anActionRunsAndClosesTheMenu() {
        showMenu()

        rule.onNodeWithText(rule.activity.getString(R.string.action_hide)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(TrackAction.Hide), ran)
        assertEquals(1, dismissed)
    }

    @Test
    fun theFavouriteTogglesWithTheMenuStillOpen() {
        showMenu()

        rule.onNodeWithText(rule.activity.getString(R.string.player_add_favorite)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(TrackAction.ToggleFavorite), ran)
        assertEquals(0, dismissed)
    }

    @Test
    fun aSecondTapOnTheFavouriteTakesTheFirstBack() {
        val asked = mutableListOf<Boolean>()
        showMenu(onRun = { shown ->
            asked += !shown.isFavorite
            row.value = shown.copy(isFavorite = !shown.isFavorite)
        })

        rule.onNodeWithText(rule.activity.getString(R.string.player_add_favorite)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(rule.activity.getString(R.string.player_remove_favorite)).performClick()
        rule.waitForIdle()

        assertEquals(listOf(true, false), asked)
    }

    @Test
    fun aScreenThatCanNavigateLeadsToTheGenre() {
        showNavigatingMenu(track.copy(genre = "Рок"))

        rule.onNodeWithText(rule.activity.getString(R.string.action_go_to_genre)).performClick()
        rule.waitForIdle()

        assertEquals(listOf("Рок"), opened)
    }

    @Test
    fun aScreenThatCanNavigateLeadsToTheComposer() {
        showNavigatingMenu(track.copy(extended = ExtendedTags(composer = "Цой")))

        rule.onNodeWithText(rule.activity.getString(R.string.action_go_to_composer)).performClick()
        rule.waitForIdle()

        assertEquals(listOf("Цой"), opened)
    }

    @Test
    fun aTrackWithoutAGenreOrComposerOffersNeither() {
        showNavigatingMenu(track.copy(genre = " "))

        rule.onNodeWithText(rule.activity.getString(R.string.action_go_to_genre)).assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.action_go_to_composer)).assertDoesNotExist()
    }

    private fun showNavigatingMenu(shown: Track) {
        val viewModel = mockk<TrackActionsViewModel>(relaxed = true) {
            every { menuTiles } returns MutableStateFlow(emptyList())
            every { observeRow(any()) } returns row
        }
        rule.setContent {
            val handler = rememberTrackActionHandler(
                onPlayNow = {},
                onToggleFavorite = {},
                onShowFileInfo = {},
                navigation = TrackNavigation(toGenre = { opened += it }, toComposer = { opened += it }),
                playerViewModel = mockk(relaxed = true),
                trackActionsViewModel = viewModel,
            )
            TrackContextMenu(
                track = shown,
                handler = handler,
                onDismiss = { dismissed++ },
                trackActionsViewModel = viewModel,
            )
        }
        rule.waitForIdle()
    }

    private fun showMenu(onRun: (Track) -> Unit = {}) {
        val viewModel = mockk<TrackActionsViewModel> {
            every { menuTiles } returns MutableStateFlow(emptyList())
            every { observeRow(any()) } returns row
        }
        val handler = TrackActionHandler(setOf(TrackAction.Hide, TrackAction.ToggleFavorite)) { shown, action ->
            ran += action
            onRun(shown)
        }
        rule.setContent {
            TrackContextMenu(
                track = track,
                handler = handler,
                onDismiss = { dismissed++ },
                trackActionsViewModel = viewModel,
            )
        }
        rule.waitForIdle()
    }

    private val track = Track(
        id = 7,
        title = "Группа крови",
        artist = "Кино",
        duration = 60_000L,
        filePath = "/music/blood.flac",
        fileName = "blood.flac",
        fileSize = 1L,
    )
}
